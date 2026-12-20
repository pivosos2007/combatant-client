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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ConfigProfileStorageBackupTest {
    @TempDir
    Path dir;

    private static byte[] profile(String name) throws IOException {
        ConfigProfileMeta meta = new ConfigProfileMeta("p", name, ConfigProfileType.MODULES, "me", 1L, 2L, 1);
        return new ConfigProfileBinaryCodec().write(new ConfigProfileSnapshot(meta, List.of()));
    }

    private static ConfigProfileSnapshot snapshot(String id, String name, long updatedAt) {
        ConfigProfileMeta meta = new ConfigProfileMeta(id, name, ConfigProfileType.MODULES, "me", 1L, updatedAt, 1);
        return new ConfigProfileSnapshot(meta, List.of());
    }

    @Test
    void writeOverCorruptDestinationKeepsValidBackup() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage();
        Path dest = dir.resolve("p.cbcfg");
        byte[] v1 = profile("one");
        storage.writeValidated(dest, v1);
        storage.writeValidated(dest, profile("two")); // .bak = v1
        Files.write(dest, new byte[]{1, 2, 3, 4}); // corrupt destination
        storage.writeValidated(dest, profile("three"));
        assertArrayEquals(v1, Files.readAllBytes(dest.resolveSibling("p.cbcfg.bak")));
    }

    @Test
    void sanitizeFileNameBlocksTraversalDotsAndWindowsReservedDevices() {
        assertEquals("config", ConfigProfileStorage.sanitizeFileName("."));
        assertEquals("config", ConfigProfileStorage.sanitizeFileName(".."));
        assertEquals("a.b", ConfigProfileStorage.sanitizeFileName("a..b"));
        assertEquals("foo", ConfigProfileStorage.sanitizeFileName("foo."));
        assertEquals("hidden", ConfigProfileStorage.sanitizeFileName(".hidden"));
        assertEquals("_con", ConfigProfileStorage.sanitizeFileName("CON"));
        assertEquals("_nul", ConfigProfileStorage.sanitizeFileName("nul.cbcfg"));
        assertEquals("_com1", ConfigProfileStorage.sanitizeFileName("COM1"));
        assertEquals("my.profile", ConfigProfileStorage.sanitizeFileName("my.profile"));
        assertEquals("test_profile", ConfigProfileStorage.sanitizeFileName("Test Profile"));
        assertEquals("test-profile", ConfigProfileStorage.sanitizeFileName("test-profile"));
    }

    @Test
    void deleteRemovesOrphanedBackupSoReadCannotResurrectProfile() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        storage.save(snapshot("orphan", "Orphan", 10L));
        storage.save(snapshot("orphan", "Orphan", 20L));
        Path primary = storage.file(ConfigProfileType.MODULES, "orphan");
        Path backup = AtomicFileStore.backupOf(primary);
        assertTrue(Files.isRegularFile(backup));

        // Simulate missing primary with only .bak remaining.
        Files.delete(primary);
        assertTrue(storage.delete(ConfigProfileType.MODULES, "orphan"));
        assertFalse(Files.exists(backup));
        assertThrows(IOException.class, () -> storage.read(ConfigProfileType.MODULES, "orphan"));
        assertTrue(storage.list(ConfigProfileType.MODULES).isEmpty());
    }

    @Test
    void listRecoversBackupOnlyProfileWithoutListingDuplicates() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        storage.save(snapshot("recover", "Backup", 10L));
        storage.save(snapshot("recover", "Primary", 20L));
        Path primary = storage.file(ConfigProfileType.MODULES, "recover");

        assertEquals(List.of("Primary"), storage.list(ConfigProfileType.MODULES).stream()
                .map(ConfigProfileMeta::name).toList());
        Files.delete(primary);

        storage = new ConfigProfileStorage(dir);
        assertTrue(storage.exists(ConfigProfileType.MODULES, "recover"));
        assertEquals(List.of("Backup"), storage.list(ConfigProfileType.MODULES).stream()
                .map(ConfigProfileMeta::name).toList());
        assertTrue(Files.isRegularFile(primary));
    }

    @Test
    void normalizeLooseProfilesPreservesRecoverableDestination() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        storage.save(snapshot("collision", "Backup", 10L));
        storage.save(snapshot("collision", "Primary", 20L));
        Files.delete(storage.file(ConfigProfileType.MODULES, "collision"));

        Path loose = dir.resolve("loose.cbcfg");
        Files.write(loose, new ConfigProfileBinaryCodec().write(snapshot("collision", "Loose", 30L)));

        assertEquals(List.of("Backup"), storage.list(ConfigProfileType.MODULES).stream()
                .map(ConfigProfileMeta::name).toList());
        assertTrue(Files.isRegularFile(loose));
    }

    @Test
    void renameCannotReplaceRecoverableDestination() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        storage.save(snapshot("source", "Source", 10L));
        storage.save(snapshot("target", "Backup Name", 10L));
        storage.save(snapshot("target", "Primary Name", 20L));
        Files.delete(storage.file(ConfigProfileType.MODULES, "target"));

        assertThrows(IOException.class, () -> storage.rename(ConfigProfileType.MODULES, "source", "Target"));
        assertEquals("Source", storage.read(ConfigProfileType.MODULES, "source").meta().name());
        assertEquals("Backup Name", storage.read(ConfigProfileType.MODULES, "target").meta().name());
    }

    @Test
    void normalizeLooseProfilesMovesNewProfileAndDoesNotOverwriteExistingLiveProfile() throws IOException {
        ConfigProfileBinaryCodec codec = new ConfigProfileBinaryCodec();

        // Case 1: loose profile at root moved when destination does not exist.
        Path looseNew = dir.resolve("loose-new.cbcfg");
        Files.write(looseNew, codec.write(snapshot("fresh", "Fresh", 100L)));

        // Case 2: loose stale profile collides with existing live profile at destination.
        ConfigProfileStorage prep = new ConfigProfileStorage(dir);
        prep.save(snapshot("existing", "Live Name", 500L));
        Path looseStale = dir.resolve("loose-stale.cbcfg");
        Files.write(looseStale, codec.write(snapshot("existing", "Stale Name", 50L)));

        // Fresh storage triggers loose-scan on first list().
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        List<ConfigProfileMeta> listed = storage.list(ConfigProfileType.MODULES);
        assertEquals(2, listed.size());
        assertFalse(Files.exists(looseNew), "Non-colliding loose profile should be moved");
        assertTrue(Files.exists(storage.file(ConfigProfileType.MODULES, "fresh")));
        assertEquals("Live Name", storage.read(ConfigProfileType.MODULES, "existing").meta().name());
        assertTrue(Files.exists(looseStale), "Colliding loose profile must not overwrite live destination");
    }

    @Test
    void saveRenameDeleteAndRestoreBackupInvalidateCacheImmediately() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        assertTrue(storage.list(ConfigProfileType.MODULES).isEmpty());

        storage.save(snapshot("alpha", "Alpha", 10L));
        assertEquals(List.of("Alpha"), storage.list(ConfigProfileType.MODULES).stream().map(ConfigProfileMeta::name).toList());

        storage.save(snapshot("alpha", "Alpha v2", 20L));
        assertEquals(List.of("Alpha v2"), storage.list(ConfigProfileType.MODULES).stream().map(ConfigProfileMeta::name).toList());

        storage.restoreBackup(ConfigProfileType.MODULES, "alpha");
        assertEquals(List.of("Alpha"), storage.list(ConfigProfileType.MODULES).stream().map(ConfigProfileMeta::name).toList());

        ConfigProfileSnapshot renamed = storage.rename(ConfigProfileType.MODULES, "alpha", "Beta");
        assertEquals(List.of("Beta"), storage.list(ConfigProfileType.MODULES).stream().map(ConfigProfileMeta::name).toList());

        assertTrue(storage.delete(ConfigProfileType.MODULES, renamed.meta().getId()));
        assertTrue(storage.list(ConfigProfileType.MODULES).isEmpty());
    }

    @Test
    void deleteKeepsPrimaryWhenBackupCannotBeRemoved() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        storage.save(snapshot("keep", "Keep", 10L));
        Path primary = storage.file(ConfigProfileType.MODULES, "keep");
        Path backup = AtomicFileStore.backupOf(primary);
        Files.deleteIfExists(backup);
        Path blocked = Files.createDirectory(backup);
        Files.writeString(blocked.resolve("hold"), "x");

        assertThrows(IOException.class, () -> storage.delete(ConfigProfileType.MODULES, "keep"));
        assertTrue(Files.isRegularFile(primary));
        assertEquals("Keep", storage.read(ConfigProfileType.MODULES, "keep").meta().name());
    }

    @Test
    void failedRenameCleanupPreservesOldProfileAndRemovesNewFile() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        storage.save(snapshot("old", "Old", 10L));
        Path oldPrimary = storage.file(ConfigProfileType.MODULES, "old");
        Path oldBackup = AtomicFileStore.backupOf(oldPrimary);
        Files.deleteIfExists(oldBackup);
        Path blocked = Files.createDirectory(oldBackup);
        Files.writeString(blocked.resolve("hold"), "x");

        assertThrows(IOException.class, () -> storage.rename(ConfigProfileType.MODULES, "old", "New Name"));
        assertTrue(Files.isRegularFile(oldPrimary));
        assertEquals("Old", storage.read(ConfigProfileType.MODULES, "old").meta().name());
        assertFalse(Files.exists(storage.file(ConfigProfileType.MODULES, "new_name")));
    }

    @Test
    void storedProfileMetadataIdMatchesSanitizedFileName() throws IOException {
        ConfigProfileBinaryCodec codec = new ConfigProfileBinaryCodec();
        ConfigProfileMeta importedMeta = new ConfigProfileMeta(
                "Mixed Case", "Mixed Name", ConfigProfileType.MODULES, "me", 1L, 2L, 1);
        Path source = dir.resolve("source.cbcfg");
        Files.write(source, codec.write(new ConfigProfileSnapshot(importedMeta, List.of())));
        ConfigProfileStorage storage = new ConfigProfileStorage(dir.resolve("root"));

        ConfigProfileStorage.ImportResult imported = storage.importProfileFile(source, false);

        assertNotEquals(importedMeta.getId(), imported.meta().getId());
        assertEquals("mixed_case", imported.meta().getId());
        assertEquals("mixed_case", storage.read(ConfigProfileType.MODULES, "mixed_case").meta().getId());

        storage.save(new ConfigProfileSnapshot(
                new ConfigProfileMeta("Upper Case", "Upper", ConfigProfileType.MODULES, "me", 1L, 2L, 1),
                List.of()));
        assertEquals("upper_case", storage.read(ConfigProfileType.MODULES, "upper_case").meta().getId());
    }
}
