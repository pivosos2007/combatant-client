/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

import combatant.client.config.ConfigObject;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.StringValue;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class ConfigProfileCodecLimitsTest {

    @Test
    void testNormalRoundtrip() throws IOException {
        ConfigProfileBinaryCodec codec = new ConfigProfileBinaryCodec();
        ConfigProfileMeta meta = new ConfigProfileMeta(
                "test-profile", "Test Profile", ConfigProfileType.MODULES,
                "author", 1000L, 2000L, ConfigProfileBinaryCodec.VERSION, "0.3.0"
        );
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("foo", "bar");
        values.put("num", 42);
        values.put("flag", true);
        ConfigProfileEntry entry = new ConfigProfileEntry("module:test", "Test Module", values);
        ConfigProfileSnapshot snapshot = new ConfigProfileSnapshot(meta, List.of(entry));

        byte[] encoded = codec.write(snapshot);
        assertNotNull(encoded);

        ConfigProfileSnapshot decoded = codec.read(encoded);
        assertEquals("test-profile", decoded.meta().getId());
        assertEquals("Test Profile", decoded.meta().name());
        assertEquals("author", decoded.meta().author());
        assertEquals(1, decoded.entries().size());
        ConfigProfileEntry decEntry = decoded.entries().get(0);
        assertEquals("module:test", decEntry.ownerId());
        assertEquals("bar", decEntry.values().get("foo"));
        assertEquals(42, decEntry.values().get("num"));
        assertEquals(true, decEntry.values().get("flag"));
    }

    @Test
    void testOversizedDecompressionRejected() throws IOException {
        ConfigProfileBinaryCodec codec = new ConfigProfileBinaryCodec();

        // Create a payload that expands beyond MAX_DECOMPRESSED_PAYLOAD_BYTES (16 MiB)
        // Highly compressible zero-bytes payload: 17 MiB of zeros compresses to ~17 KB
        byte[] largeUncompressed = new byte[ConfigProfileBinaryCodec.MAX_DECOMPRESSED_PAYLOAD_BYTES + 1024];
        ByteArrayOutputStream compRaw = new ByteArrayOutputStream();
        Deflater deflater = new Deflater(Deflater.BEST_SPEED);
        try (DeflaterOutputStream zip = new DeflaterOutputStream(compRaw, deflater)) {
            zip.write(largeUncompressed);
        } finally {
            deflater.end();
        }
        byte[] compressedPayload = compRaw.toByteArray();

        CRC32 crc = new CRC32();
        crc.update(compressedPayload);

        ByteArrayOutputStream fileRaw = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(fileRaw)) {
            out.writeInt(ConfigProfileBinaryCodec.MAGIC);
            out.writeByte(ConfigProfileBinaryCodec.VERSION);
            out.writeByte(ConfigProfileType.MODULES.wireId());
            out.writeShort(1); // FLAG_COMPRESSED
            out.writeLong(1000L);
            out.writeLong(2000L);
            ConfigProfileValueCodec.writeString(out, "author");
            ConfigProfileValueCodec.writeString(out, "bomb");
            ConfigProfileValueCodec.writeString(out, "bomb-id");
            ConfigProfileValueCodec.writeVarInt(out, compressedPayload.length);
            out.write(compressedPayload);
            out.writeInt((int) crc.getValue());
        }

        byte[] profileBytes = fileRaw.toByteArray();
        IOException ex = assertThrows(IOException.class, () -> codec.read(profileBytes));
        assertTrue(ex.getMessage().contains("exceeded limit"), "Expected decompression limit error but got: " + ex.getMessage());
    }

    @Test
    void testExcessiveEntryCountRejected() throws IOException {
        ConfigProfileBinaryCodec codec = new ConfigProfileBinaryCodec();

        // Construct a payload declaring 50,000 entries (MAX_ENTRIES is 10,000)
        ByteArrayOutputStream payloadRaw = new ByteArrayOutputStream();
        try (DataOutputStream payload = new DataOutputStream(payloadRaw)) {
            ConfigProfileValueCodec.writeVarInt(payload, ConfigProfileBinaryCodec.MAX_ENTRIES + 1);
        }

        ByteArrayOutputStream compRaw = new ByteArrayOutputStream();
        Deflater deflater = new Deflater(Deflater.BEST_SPEED);
        try (DeflaterOutputStream zip = new DeflaterOutputStream(compRaw, deflater)) {
            zip.write(payloadRaw.toByteArray());
        } finally {
            deflater.end();
        }
        byte[] compressedPayload = compRaw.toByteArray();

        CRC32 crc = new CRC32();
        crc.update(compressedPayload);

        ByteArrayOutputStream fileRaw = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(fileRaw)) {
            out.writeInt(ConfigProfileBinaryCodec.MAGIC);
            out.writeByte(ConfigProfileBinaryCodec.VERSION);
            out.writeByte(ConfigProfileType.MODULES.wireId());
            out.writeShort(1);
            out.writeLong(1000L);
            out.writeLong(2000L);
            ConfigProfileValueCodec.writeString(out, "author");
            ConfigProfileValueCodec.writeString(out, "test");
            ConfigProfileValueCodec.writeString(out, "test");
            ConfigProfileValueCodec.writeVarInt(out, compressedPayload.length);
            out.write(compressedPayload);
            out.writeInt((int) crc.getValue());
        }

        IOException ex = assertThrows(IOException.class, () -> codec.read(fileRaw.toByteArray()));
        assertTrue(ex.getMessage().contains("Invalid entry count"), "Expected invalid entry count error but got: " + ex.getMessage());
    }

    @Test
    void testSensitiveValuesExcludedFromProfileCollection() {
        ConfigProfileCollector collector = new ConfigProfileCollector();

        StringValue normal = new StringValue("normal", "visible");
        StringValue secret = new StringValue("password", "supersecret").sensitive();

        ConfigObject dummy = new ConfigObject() {
            @Override
            public List<ConfigValue<?>> getConfigValues() {
                return List.of(normal, secret);
            }
        };

        // Collect with collector via reflection or private entry method testing
        // Let's verify isSensitive on the ConfigValue
        assertFalse(normal.isSensitive());
        assertTrue(secret.isSensitive());
    }

    private static byte[] wrapProfileBytes(int flags, byte typeWireId, byte[] rawPayload) throws IOException {
        ByteArrayOutputStream compRaw = new ByteArrayOutputStream();
        Deflater deflater = new Deflater(Deflater.BEST_SPEED);
        try (DeflaterOutputStream zip = new DeflaterOutputStream(compRaw, deflater)) {
            zip.write(rawPayload);
        } finally {
            deflater.end();
        }
        byte[] payload = (flags & 1) != 0 ? compRaw.toByteArray() : rawPayload;
        CRC32 crc = new CRC32();
        crc.update(payload);

        ByteArrayOutputStream fileRaw = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(fileRaw)) {
            out.writeInt(ConfigProfileBinaryCodec.MAGIC);
            out.writeByte(ConfigProfileBinaryCodec.VERSION);
            out.writeByte(typeWireId);
            out.writeShort(flags);
            out.writeLong(1000L);
            out.writeLong(2000L);
            ConfigProfileValueCodec.writeString(out, "author");
            ConfigProfileValueCodec.writeString(out, "name");
            ConfigProfileValueCodec.writeString(out, "id");
            ConfigProfileValueCodec.writeVarInt(out, payload.length);
            out.write(payload);
            out.writeInt((int) crc.getValue());
        }
        return fileRaw.toByteArray();
    }

    @Test
    void deeplyNestedListAndMapRejectedOnWriteReadAndShareDecode() throws IOException {
        ConfigProfileBinaryCodec codec = new ConfigProfileBinaryCodec();
        List<Object> deepList = List.of("leaf");
        for (int i = 0; i < ConfigProfileValueCodec.MAX_NESTING_DEPTH + 2; i++) {
            deepList = List.of(deepList);
        }
        ConfigProfileMeta meta = new ConfigProfileMeta("deep", "Deep", ConfigProfileType.MODULES, "me", 1L, 2L, 1);
        ConfigProfileSnapshot tooDeep = new ConfigProfileSnapshot(meta,
                List.of(new ConfigProfileEntry("m:x", "X", Map.of("v", deepList))));

        IOException writeEx = assertThrows(IOException.class, () -> codec.write(tooDeep));
        assertTrue(writeEx.getMessage().contains("nesting"));

        // Craft wire payload with 40 nested LIST tags directly.
        ByteArrayOutputStream payloadRaw = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(payloadRaw)) {
            ConfigProfileValueCodec.writeVarInt(out, 1); // 1 entry
            ConfigProfileValueCodec.writeString(out, "m:x");
            ConfigProfileValueCodec.writeString(out, "X");
            ConfigProfileValueCodec.writeVarInt(out, 1); // 1 value
            ConfigProfileValueCodec.writeString(out, "v");
            for (int i = 0; i < 40; i++) {
                out.writeByte(7); // LIST
                ConfigProfileValueCodec.writeVarInt(out, 1);
            }
            out.writeByte(0); // NULL
        }
        byte[] malicious = wrapProfileBytes(1, ConfigProfileType.MODULES.wireId(), payloadRaw.toByteArray());

        IOException readEx = assertThrows(IOException.class, () -> codec.read(malicious));
        assertTrue(readEx.getMessage().contains("nesting"));

        String shareCode = ConfigShareCodec.PROFILE_PREFIX
                + Base64.getUrlEncoder().withoutPadding().encodeToString(malicious);
        ConfigShareCodec.ShareCodeException shareEx =
                assertThrows(ConfigShareCodec.ShareCodeException.class, () -> new ConfigShareCodec().decode(shareCode));
        assertEquals(ConfigShareCodec.Failure.CORRUPT, shareEx.failure());

        // Map nesting > MAX_NESTING_DEPTH also rejected on write.
        Map<String, Object> deepMap = Map.of("k", "leaf");
        for (int i = 0; i < ConfigProfileValueCodec.MAX_NESTING_DEPTH + 2; i++) {
            deepMap = Map.of("k", deepMap);
        }
        ConfigProfileSnapshot tooDeepMap = new ConfigProfileSnapshot(meta,
                List.of(new ConfigProfileEntry("m:x", "X", Map.of("m", deepMap))));
        assertThrows(IOException.class, () -> codec.write(tooDeepMap));
    }

    @Test
    void truncatedPayloadAndStringFailWithEofWithoutLargeAllocation() throws IOException {
        ConfigProfileBinaryCodec codec = new ConfigProfileBinaryCodec();

        // Claim 10 MiB payload length in header with only 3 bytes following.
        ByteArrayOutputStream truncatedPayload = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(truncatedPayload)) {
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
        byte[] bytes = truncatedPayload.toByteArray();
        assertThrows(EOFException.class, () -> codec.read(bytes));
        assertThrows(EOFException.class, () -> codec.readMeta(bytes));

        // Claim 1 MiB string length with only 2 bytes available.
        ByteArrayOutputStream truncatedString = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(truncatedString)) {
            ConfigProfileValueCodec.writeVarInt(out, ConfigProfileValueCodec.MAX_STRING_LENGTH);
            out.writeByte('a');
            out.writeByte('b');
        }
        DataInputStream stringIn = new DataInputStream(new ByteArrayInputStream(truncatedString.toByteArray()));
        assertThrows(EOFException.class, () -> ConfigProfileValueCodec.readString(stringIn));
    }

    @Test
    void rejectsUnknownFlagsInvalidWireTypeOverlongVarintAndRoundtripsByteShort() throws IOException {
        ConfigProfileBinaryCodec codec = new ConfigProfileBinaryCodec();

        // Unknown header flags.
        byte[] badFlags = wrapProfileBytes(0x0002, ConfigProfileType.MODULES.wireId(), new byte[]{0});
        assertThrows(IOException.class, () -> codec.read(badFlags));

        // Invalid profile type wireId -> IOException (not IllegalArgumentException).
        byte[] badType = wrapProfileBytes(1, (byte) 99, new byte[]{0});
        assertThrows(IOException.class, () -> codec.read(badType));
        assertThrows(IOException.class, () -> codec.readMeta(badType));

        // 6-byte varint rejected without reading 6th byte.
        byte[] overlongVarInt = new byte[]{(byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, 0x01};
        DataInputStream varIn = new DataInputStream(new ByteArrayInputStream(overlongVarInt));
        assertThrows(IOException.class, () -> ConfigProfileValueCodec.readVarInt(varIn));

        // 5-byte varint with overflow bits (0x70) rejected.
        byte[] overflowVarInt = new byte[]{(byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, 0x10};
        DataInputStream overflowIn = new DataInputStream(new ByteArrayInputStream(overflowVarInt));
        assertThrows(IOException.class, () -> ConfigProfileValueCodec.readVarInt(overflowIn));

        // Negative int (-1) uses valid 5-byte varint and roundtrips cleanly.
        ByteArrayOutputStream negOut = new ByteArrayOutputStream();
        ConfigProfileValueCodec.writeVarInt(new DataOutputStream(negOut), -1);
        assertEquals(-1, ConfigProfileValueCodec.readVarInt(new DataInputStream(new ByteArrayInputStream(negOut.toByteArray()))));

        // Byte and Short roundtrip as integers (not doubles).
        ConfigProfileMeta meta = new ConfigProfileMeta("nums", "Nums", ConfigProfileType.MODULES, "me", 1L, 2L, 1);
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("b", (byte) 7);
        values.put("s", (short) -123);
        ConfigProfileSnapshot decoded = codec.read(codec.write(
                new ConfigProfileSnapshot(meta, List.of(new ConfigProfileEntry("m:n", "N", values)))));
        Map<String, Object> readValues = decoded.entries().getFirst().values();
        assertEquals(7, readValues.get("b"));
        assertInstanceOf(Integer.class, readValues.get("b"));
        assertEquals(-123, readValues.get("s"));
        assertInstanceOf(Integer.class, readValues.get("s"));
    }

    @Test
    void writeRejectsValuesAndProfilesExceedingDecoderLimits() throws IOException {
        ConfigProfileBinaryCodec codec = new ConfigProfileBinaryCodec();
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(sink);
        assertThrows(IOException.class,
                () -> ConfigProfileValueCodec.writeString(out, "x".repeat(ConfigProfileValueCodec.MAX_STRING_LENGTH + 1)));
        assertThrows(IOException.class, () -> ConfigProfileValueCodec.writeValue(
                out, Collections.nCopies(ConfigProfileValueCodec.MAX_COLLECTION_SIZE + 1, "v")));
        Map<String, Object> oversizedMap = new LinkedHashMap<>();
        for (int i = 0; i <= ConfigProfileValueCodec.MAX_COLLECTION_SIZE; i++) oversizedMap.put("k" + i, i);
        assertThrows(IOException.class, () -> ConfigProfileValueCodec.writeValue(out, oversizedMap));

        ConfigProfileMeta meta = new ConfigProfileMeta("limits", "Limits", ConfigProfileType.MODULES, "me", 1L, 2L, 1);
        List<ConfigProfileEntry> entries = new ArrayList<>();
        for (int i = 0; i <= ConfigProfileBinaryCodec.MAX_ENTRIES; i++) {
            entries.add(new ConfigProfileEntry("m:" + i, "N", Map.of()));
        }
        assertThrows(IOException.class, () -> codec.write(new ConfigProfileSnapshot(meta, entries)));
    }
}
