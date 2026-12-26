/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

import combatant.client.config.persist.AtomicFileStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.*;

class ConfigProfileStorageMetadataValidationTest {
    private static final long REFRESH_INTERVAL_MS = 1600L;

    @TempDir
    Path dir;

    private final ConfigProfileBinaryCodec codec = new ConfigProfileBinaryCodec();

    private static ConfigProfileSnapshot snapshot(String id, String name, ConfigProfileType type,
                                                   long createdAt, long updatedAt, String combatantVersion,
                                                   int valueCount) {
        ConfigProfileMeta meta = new ConfigProfileMeta(id, name, type, "tester", createdAt, updatedAt,
                ConfigProfileBinaryCodec.VERSION, combatantVersion);
        Map<String, Object> values = new LinkedHashMap<>();
        for (int i = 0; i < valueCount; i++) {
            values.put("key" + i, "value-" + i);
        }
        List<ConfigProfileEntry> entries = valueCount == 0
                ? List.of()
                : List.of(new ConfigProfileEntry("module:test", "Test Module", values));
        return new ConfigProfileSnapshot(meta, entries);
    }

    private static byte[] container(ConfigProfileMeta meta, int flags, byte[] payload, int crcDelta) throws IOException {
        CRC32 crc = new CRC32();
        crc.update(payload);
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(raw)) {
            out.writeInt(ConfigProfileBinaryCodec.MAGIC);
            out.writeByte(ConfigProfileBinaryCodec.VERSION);
            out.writeByte(meta.type().wireId());
            out.writeShort(flags);
            out.writeLong(meta.createdAt());
            out.writeLong(meta.updatedAt());
            ConfigProfileValueCodec.writeString(out, meta.author());
            ConfigProfileValueCodec.writeString(out, meta.name());
            ConfigProfileValueCodec.writeString(out, meta.id());
            ConfigProfileValueCodec.writeVarInt(out, payload.length);
            out.write(payload);
            out.writeInt((int) crc.getValue() ^ crcDelta);
            if (!meta.combatantVersion().isEmpty()) {
                ConfigProfileValueCodec.writeString(out, meta.combatantVersion());
            }
        }
        return raw.toByteArray();
    }

    private static long quarantinedCount(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) return 0;
        try (var stream = Files.list(directory)) {
            return stream.filter(path -> path.getFileName().toString().contains(AtomicFileStore.CORRUPT_INFIX)).count();
        }
    }

    private static List<String> names(List<ConfigProfileMeta> profiles) {
        return profiles.stream().map(ConfigProfileMeta::name).toList();
    }

    @Test
    void listReturnsSameMetadataAsFullReadWithoutDecodingPayload() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        ConfigProfileSnapshot older = snapshot("older", "Older", ConfigProfileType.MODULES,
                100L, 200L, "1.2.3", 3);
        ConfigProfileSnapshot newer = snapshot("newer", "Newer", ConfigProfileType.MODULES,
                150L, 300L, "", 2);
        ConfigProfileSnapshot hud = snapshot("hud", "Hud", ConfigProfileType.HUD,
                120L, 250L, "0.3.0", 1);
        for (ConfigProfileSnapshot snapshot : List.of(older, newer, hud)) {
            Path path = storage.file(snapshot.meta().type(), snapshot.meta().getId());
            Files.createDirectories(path.getParent());
            Files.write(path, codec.write(snapshot));
        }

        List<ConfigProfileMeta> listed = storage.list(ConfigProfileType.MODULES);
        assertEquals(List.of("Newer", "Older"), names(listed));
        for (ConfigProfileMeta meta : listed) {
            Path path = storage.file(meta.type(), meta.getId());
            ConfigProfileMeta full = codec.read(Files.readAllBytes(path)).meta();
            ConfigProfileSnapshot loaded = storage.read(meta.type(), meta.getId());
            assertEquals(full, meta);
            assertEquals(meta, loaded.meta());
        }
        assertEquals(newer.meta(), listed.get(0));
        assertEquals(older.meta(), listed.get(1));
        assertEquals(List.of(hud.meta()), storage.list(ConfigProfileType.HUD));
        assertEquals(3, storage.read(ConfigProfileType.MODULES, "older").entries().getFirst().values().size());
        assertEquals(2, storage.read(ConfigProfileType.MODULES, "newer").entries().getFirst().values().size());
    }

    @Test
    void metadataChecksumCoversExactlyThePayloadIncludingEmptyAndLargeSlices() throws IOException {
        var meta = snapshot("test", "Test", ConfigProfileType.HUD, 1L, 2L, "1.2", 0).meta();
        for (int length : new int[]{0, 1, 8192, 8193, 65537}) {
            byte[] payload = new byte[length];
            Arrays.fill(payload, (byte) 0xA5);
            byte[] bytes = container(meta, 0, payload, 0);
            assertEquals(meta, codec.readMeta(bytes));
            // The version trailer is a one-byte length followed by the three ASCII bytes.
            int crcStart = bytes.length - 4 - Integer.BYTES;
            assertThrows(EOFException.class, () -> codec.readMeta(Arrays.copyOf(bytes, crcStart + 3)));
            if (length > 0) {
                bytes[crcStart - 1] ^= 1;
                assertThrows(IOException.class, () -> codec.readMeta(bytes));
            }
        }
    }

    @Test
    void eachReadUsesTheValidatedSnapshotForThatFileAndThatReadOnly() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        var first = snapshot("a", "First", ConfigProfileType.MODULES, 1L, 2L, "v1", 4);
        var second = snapshot("a", "Second", ConfigProfileType.MODULES, 1L, 3L, "v2", 2);
        Path file = storage.file(ConfigProfileType.MODULES, "a");
        Files.createDirectories(file.getParent());
        Files.write(file, codec.write(first));
        assertEquals(first, storage.read(first.meta()));
        Files.write(file, codec.write(second));
        assertEquals(second, storage.read(first.meta()));
        Files.write(AtomicFileStore.backupOf(file), codec.write(first));
        Files.write(file, new byte[]{0});
        assertEquals(first, storage.read(second.meta()));
        assertEquals(List.of(first.meta()), storage.list(ConfigProfileType.MODULES));
    }

    @Test
    void codecMetadataValidationChecksBoundsAndCrcWithoutInflatingMalformedPayload() throws IOException {
        ConfigProfileMeta meta = new ConfigProfileMeta("malformed", "Malformed", ConfigProfileType.MODULES,
                "tester", 10L, 20L, ConfigProfileBinaryCodec.VERSION, "9.9.9");
        byte[] malformedPayload = new byte[]{0x01, 0x02, 0x03, 0x04};
        byte[] validContainer = container(meta, 1, malformedPayload, 0);

        assertEquals(meta, codec.readMeta(validContainer));
        IOException loadFailure = assertThrows(IOException.class, () -> codec.read(validContainer));
        assertNotNull(loadFailure.getMessage());

        byte[] badCrc = container(meta, 1, malformedPayload, 1);
        IOException metaFailure = assertThrows(IOException.class, () -> codec.readMeta(badCrc));
        assertEquals("Config profile checksum mismatch: Malformed", metaFailure.getMessage());
        IOException readFailure = assertThrows(IOException.class, () -> codec.read(badCrc));
        assertEquals(metaFailure.getMessage(), readFailure.getMessage());

        byte[] truncated = Arrays.copyOf(validContainer, validContainer.length - 8);
        assertThrows(EOFException.class, () -> codec.readMeta(truncated));
        assertThrows(EOFException.class, () -> codec.read(truncated));

        byte[] shortHeader = new byte[]{0x43, 0x42, 0x43};
        assertThrows(EOFException.class, () -> codec.readMeta(shortHeader));
        assertThrows(EOFException.class, () -> codec.read(shortHeader));

        ByteArrayOutputStream truncatedHeader = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(truncatedHeader)) {
            out.writeInt(ConfigProfileBinaryCodec.MAGIC);
            out.writeByte(ConfigProfileBinaryCodec.VERSION);
            out.writeByte(ConfigProfileType.MODULES.wireId());
            out.writeShort(1);
            out.writeLong(1L);
            out.writeLong(2L);
            ConfigProfileValueCodec.writeString(out, "a");
            ConfigProfileValueCodec.writeString(out, "n");
            ConfigProfileValueCodec.writeString(out, "id");
            ConfigProfileValueCodec.writeVarInt(out, 10 * 1024 * 1024);
            out.write(new byte[]{1, 2, 3});
        }
        byte[] truncatedHeaderBytes = truncatedHeader.toByteArray();
        EOFException metaEof = assertThrows(EOFException.class, () -> codec.readMeta(truncatedHeaderBytes));
        EOFException readEof = assertThrows(EOFException.class, () -> codec.read(truncatedHeaderBytes));
        assertEquals("Truncated profile payload", metaEof.getMessage());
        assertEquals(readEof.getMessage(), metaEof.getMessage());

        ByteArrayOutputStream invalidEntries = new ByteArrayOutputStream();
        try (DataOutputStream payload = new DataOutputStream(invalidEntries)) {
            ConfigProfileValueCodec.writeVarInt(payload, ConfigProfileBinaryCodec.MAX_ENTRIES + 1);
        }
        ConfigProfileMeta invalidMeta = new ConfigProfileMeta("invalid", "Invalid Entries", ConfigProfileType.MODULES,
                "tester", 10L, 20L, ConfigProfileBinaryCodec.VERSION);
        byte[] invalidContainer = container(invalidMeta, 0, invalidEntries.toByteArray(), 0);
        assertEquals(invalidMeta, codec.readMeta(invalidContainer));
        IOException parseFailure = assertThrows(IOException.class, () -> codec.read(invalidContainer));
        assertTrue(parseFailure.getMessage().contains("Invalid entry count"));
    }

    @Test
    void listAcceptsContainerValidMalformedPayloadButLoadRejectsAndRecoversBackup() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        storage.save(snapshot("fallback", "Backup Good", ConfigProfileType.MODULES, 1L, 10L, "", 1));
        storage.save(snapshot("fallback", "Primary Good", ConfigProfileType.MODULES, 1L, 20L, "", 1));
        Path primary = storage.file(ConfigProfileType.MODULES, "fallback");
        byte[] goodBackup = Files.readAllBytes(AtomicFileStore.backupOf(primary));

        ConfigProfileMeta malformedMeta = new ConfigProfileMeta("fallback", "Malformed Primary",
                ConfigProfileType.MODULES, "tester", 1L, 30L, ConfigProfileBinaryCodec.VERSION, "9.9.9");
        Files.write(primary, container(malformedMeta, 1, new byte[]{0x01, 0x02, 0x03, 0x04}, 0));
        storage.invalidate();

        // Listing verifies only header, payload bounds and CRC; it never inflates the malformed payload.
        assertEquals(List.of("Malformed Primary"), names(storage.list(ConfigProfileType.MODULES)));
        assertTrue(Files.isRegularFile(primary));
        assertEquals(0, quarantinedCount(primary.getParent()));

        // Loading still decodes fully, rejects the malformed primary and recovers the valid backup.
        ConfigProfileSnapshot loaded = storage.read(ConfigProfileType.MODULES, "fallback");
        assertEquals("Backup Good", loaded.meta().name());
        assertArrayEquals(goodBackup, Files.readAllBytes(AtomicFileStore.backupOf(primary)));
        assertArrayEquals(goodBackup, Files.readAllBytes(primary));
        assertEquals(1, quarantinedCount(primary.getParent()));
    }

    @Test
    void readRejectsMalformedPayloadWithoutBackup() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        Path primary = storage.file(ConfigProfileType.MODULES, "lost");
        Files.createDirectories(primary.getParent());
        ConfigProfileMeta meta = new ConfigProfileMeta("lost", "Lost", ConfigProfileType.MODULES,
                "tester", 1L, 2L, ConfigProfileBinaryCodec.VERSION);
        Files.write(primary, container(meta, 1, new byte[]{0x01, 0x02, 0x03, 0x04}, 0));

        assertEquals(List.of("Lost"), names(storage.list(ConfigProfileType.MODULES)));
        assertThrows(IOException.class, () -> storage.read(ConfigProfileType.MODULES, "lost"));
        assertFalse(Files.exists(primary));
        assertEquals(1, quarantinedCount(primary.getParent()));
    }

    @Test
    void listRejectsCorruptChecksumTruncatedAndShortHeaderFilesAndRecoversBackups() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        storage.save(snapshot("badcrc", "Bad Crc Backup", ConfigProfileType.MODULES, 1L, 10L, "", 1));
        storage.save(snapshot("badcrc", "Bad Crc Primary", ConfigProfileType.MODULES, 1L, 20L, "", 1));
        storage.save(snapshot("truncated", "Truncated Backup", ConfigProfileType.MODULES, 1L, 30L, "", 1));
        storage.save(snapshot("truncated", "Truncated Primary", ConfigProfileType.MODULES, 1L, 40L, "", 1));
        storage.save(snapshot("short", "Short Header Backup", ConfigProfileType.MODULES, 1L, 50L, "", 1));
        storage.save(snapshot("short", "Short Header Primary", ConfigProfileType.MODULES, 1L, 60L, "", 1));

        Path badCrcPath = storage.file(ConfigProfileType.MODULES, "badcrc");
        ConfigProfileMeta badCrcMeta = new ConfigProfileMeta("badcrc", "Bad Crc Corrupt", ConfigProfileType.MODULES,
                "tester", 1L, 25L, ConfigProfileBinaryCodec.VERSION);
        Files.write(badCrcPath, container(badCrcMeta, 0, new byte[]{0}, 1));

        Path truncatedPath = storage.file(ConfigProfileType.MODULES, "truncated");
        byte[] truncatedSource = codec.write(snapshot("truncated", "Truncated Corrupt", ConfigProfileType.MODULES,
                1L, 45L, "", 1));
        Files.write(truncatedPath, Arrays.copyOf(truncatedSource, truncatedSource.length - 8));

        Path shortPath = storage.file(ConfigProfileType.MODULES, "short");
        Files.write(shortPath, new byte[]{0x43, 0x42, 0x43});

        List<ConfigProfileMeta> listed = storage.list(ConfigProfileType.MODULES);
        assertEquals(List.of("Short Header Backup", "Truncated Backup", "Bad Crc Backup"), names(listed));
        assertEquals(3, quarantinedCount(storage.directory(ConfigProfileType.MODULES)));
        for (Path primary : List.of(badCrcPath, truncatedPath, shortPath)) {
            assertTrue(Files.isRegularFile(primary));
            assertArrayEquals(Files.readAllBytes(AtomicFileStore.backupOf(primary)), Files.readAllBytes(primary));
        }
        assertEquals("Bad Crc Backup", storage.read(ConfigProfileType.MODULES, "badcrc").meta().name());
        assertEquals("Truncated Backup", storage.read(ConfigProfileType.MODULES, "truncated").meta().name());
        assertEquals("Short Header Backup", storage.read(ConfigProfileType.MODULES, "short").meta().name());
    }

    @Test
    void listQuarantinesCorruptProfileWithoutBackupAndOmitsIt() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        Path directory = storage.directory(ConfigProfileType.MODULES);
        Files.createDirectories(directory);
        Path orphan = storage.file(ConfigProfileType.MODULES, "orphan");
        ConfigProfileMeta meta = new ConfigProfileMeta("orphan", "Orphan Corrupt", ConfigProfileType.MODULES,
                "tester", 1L, 2L, ConfigProfileBinaryCodec.VERSION);
        Files.write(orphan, container(meta, 0, new byte[]{0}, 1));

        assertTrue(storage.list(ConfigProfileType.MODULES).isEmpty());
        assertFalse(Files.exists(orphan));
        assertEquals(1, quarantinedCount(directory));
    }

    @Test
    void listIgnoresCorruptBackupWhenPrimaryIsAlsoUnusable() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        Path directory = storage.directory(ConfigProfileType.MODULES);
        Files.createDirectories(directory);
        Path primary = storage.file(ConfigProfileType.MODULES, "both");
        Path backup = AtomicFileStore.backupOf(primary);
        ConfigProfileMeta meta = new ConfigProfileMeta("both", "Both Corrupt", ConfigProfileType.MODULES,
                "tester", 1L, 2L, ConfigProfileBinaryCodec.VERSION);
        Files.write(primary, container(meta, 0, new byte[]{0}, 1));
        Files.write(backup, container(meta, 0, new byte[]{0}, 2));

        assertTrue(storage.list(ConfigProfileType.MODULES).isEmpty());
        assertFalse(Files.exists(primary));
        assertTrue(Files.isRegularFile(backup));
        assertEquals(1, quarantinedCount(directory));

        storage.invalidate();
        assertTrue(storage.list(ConfigProfileType.MODULES).isEmpty());
        assertTrue(Files.isRegularFile(backup));
    }

    @Test
    void saveOverMalformedPayloadWithValidCrcKeepsGoodBackup() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        storage.save(snapshot("keep", "One", ConfigProfileType.MODULES, 1L, 10L, "", 1));
        storage.save(snapshot("keep", "Two", ConfigProfileType.MODULES, 1L, 20L, "", 1));
        Path primary = storage.file(ConfigProfileType.MODULES, "keep");
        Path backup = AtomicFileStore.backupOf(primary);
        byte[] goodBackup = Files.readAllBytes(backup);

        ConfigProfileMeta malformedMeta = new ConfigProfileMeta("keep", "Malformed", ConfigProfileType.MODULES,
                "tester", 1L, 30L, ConfigProfileBinaryCodec.VERSION);
        Files.write(primary, container(malformedMeta, 1, new byte[]{0x01, 0x02, 0x03, 0x04}, 0));

        storage.save(snapshot("keep", "Three", ConfigProfileType.MODULES, 1L, 40L, "", 1));

        assertArrayEquals(goodBackup, Files.readAllBytes(backup));
        assertEquals("Three", storage.read(ConfigProfileType.MODULES, "keep").meta().name());
    }

    @Test
    void modifiedProfileIsReReadAfterCacheExpiryAndInvalidate() throws IOException {
        long[] now = {10_000L};
        ConfigProfileStorage storage = new ConfigProfileStorage(dir, () -> now[0]);
        Path alpha = storage.file(ConfigProfileType.MODULES, "alpha");
        Files.createDirectories(alpha.getParent());
        Files.write(alpha, codec.write(snapshot("alpha", "Alpha One", ConfigProfileType.MODULES, 1L, 100L, "", 1)));
        FileTime originalModified = Files.getLastModifiedTime(alpha);

        assertEquals(List.of("Alpha One"), names(storage.list(ConfigProfileType.MODULES)));

        Files.write(alpha, codec.write(snapshot("alpha", "Alpha Two", ConfigProfileType.MODULES, 1L, 100L, "", 1)));
        Files.setLastModifiedTime(alpha, originalModified);

        now[0] += REFRESH_INTERVAL_MS - 1L;
        assertEquals(List.of("Alpha One"), names(storage.list(ConfigProfileType.MODULES)));

        now[0] += 1L;
        assertEquals(List.of("Alpha Two"), names(storage.list(ConfigProfileType.MODULES)));
        assertEquals("Alpha Two", storage.read(ConfigProfileType.MODULES, "alpha").meta().name());

        Path beta = storage.file(ConfigProfileType.MODULES, "beta");
        Files.write(beta, codec.write(snapshot("beta", "Beta", ConfigProfileType.MODULES, 1L, 200L, "", 0)));
        now[0] += 1L;
        assertEquals(List.of("Alpha Two"), names(storage.list(ConfigProfileType.MODULES)));

        storage.invalidate();
        assertEquals(List.of("Beta", "Alpha Two"), names(storage.list(ConfigProfileType.MODULES)));
    }
}
