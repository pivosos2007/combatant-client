package combatant.build;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarInputStream;
import java.util.jar.Manifest;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FastJarPackerTest {

    private static final String MANIFEST_NAME = "META-INF/MANIFEST.MF";
    private static final String MANIFEST_TEXT = "Manifest-Version: 1.0\r\nMulti-Release: true\r\n\r\n";
    private static final long FIXED_TIME = 1_700_000_000_000L;
    private static final String NON_ASCII_NAME = "utf8/caf\u00e9-\u65e5\u672c\u8a9e.txt";
    private static final byte[] NON_ASCII_CONTENT = "caf\u00e9 \u65e5\u672c\u8a9e \u03b1\u03b2\u03b3\n".getBytes(StandardCharsets.UTF_8);
    private static final byte[] DUMMY_LFH_EXTRA = new byte[]{(byte) 0xFE, (byte) 0xCA, 0x03, 0x00, 0x11, 0x22, 0x33};
    private static final byte[] DUMMY_CEN_EXTRA = new byte[]{0x34, 0x12, 0x01, 0x00, 0x7F};

    // ------------------------------------------------------------------
    // Tests
    // ------------------------------------------------------------------

    @Test
    void recompressJarParallelProducesValidDeterministicJarAndUsesCache(@TempDir Path tempDir) throws Exception {
        Path jar = tempDir.resolve("input.jar");
        Path cache = tempDir.resolve("cache/deflate-l9-v1");
        Fixture fixture = buildRecompressFixture(jar);
        byte[] originalJarBytes = Files.readAllBytes(jar);
        List<RawZipEntry> inputRaw = parseRawZip(jar);
        Map<String, RawZipEntry> inputRawByName = new LinkedHashMap<>();
        for (RawZipEntry entry : inputRaw) {
            inputRawByName.put(entry.name(), entry);
        }

        FastJarPacker.RecompressStats first = FastJarPacker.recompressJarParallel(jar.toFile(), cache.toFile(), 9);
        byte[] firstOutput = Files.readAllBytes(jar);
        assertFalse(Arrays.equals(originalJarBytes, firstOutput), "JAR should have been rewritten");
        assertEquals(10, first.totalEntries());
        assertEquals(8, first.fileEntries());
        assertEquals(4, first.smallEntries());
        assertEquals(3, first.largeEntries());
        assertEquals(0, first.largeCacheHits());
        assertEquals(3, first.largeCacheMisses());
        assertTrue(first.uncompressedBytes() > 1_500_000L, "uncompressed stat");
        assertTrue(first.compressedBytes() > 0L, "compressed stat");

        assertNoFastPackTempArtifacts(tempDir);
        List<Path> cacheFiles = cacheRawFiles(cache);
        assertEquals(3, cacheFiles.size());
        for (Path cacheFile : cacheFiles) {
            String name = cacheFile.getFileName().toString();
            assertTrue(name.matches("v1-L9-\\d+-[0-9a-f]{64}\\.raw"), "Unexpected cache filename: " + name);
            assertTrue(Files.size(cacheFile) > 0L, "Cache file must not be empty: " + name);
        }

        verifyPackagedJar(jar, fixture.files(), fixture.expectedOrder(), fixture.directories(), true);
        verifyRecompressRawLayout(jar, fixture, inputRawByName);

        Map<String, byte[]> cacheSnapshot = snapshotCache(cache);
        Map<String, Long> cacheMtimes = snapshotCacheMtimes(cache);

        // Second run: input is now the compressed output. Every large entry must hit the cache,
        // no cache file may be rewritten, and the output must be byte-identical.
        FastJarPacker.RecompressStats second = FastJarPacker.recompressJarParallel(jar.toFile(), cache.toFile(), 9);
        assertEquals(3, second.largeCacheHits());
        assertEquals(0, second.largeCacheMisses());
        assertArrayEquals(firstOutput, Files.readAllBytes(jar), "Cache-hit output must be deterministic");
        assertEquals(cacheSnapshot.keySet(), snapshotCache(cache).keySet());
        Map<String, byte[]> cacheAfterHit = snapshotCache(cache);
        for (Map.Entry<String, byte[]> entry : cacheSnapshot.entrySet()) {
            assertArrayEquals(entry.getValue(), cacheAfterHit.get(entry.getKey()), "Cache file rewritten on hit: " + entry.getKey());
        }
        assertEquals(cacheMtimes, snapshotCacheMtimes(cache), "Cache timestamps changed on cache hit");
        assertNoFastPackTempArtifacts(tempDir);

        // Third run: truncating one cache payload to zero bytes must be detected as an anomaly,
        // recomputed transparently, and still produce byte-identical output.
        Path truncated = cacheFiles.get(0);
        String truncatedName = truncated.getFileName().toString();
        Files.write(truncated, new byte[0], StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
        FastJarPacker.RecompressStats third = FastJarPacker.recompressJarParallel(jar.toFile(), cache.toFile(), 9);
        assertEquals(2, third.largeCacheHits());
        assertEquals(1, third.largeCacheMisses());
        assertArrayEquals(firstOutput, Files.readAllBytes(jar), "Anomaly recovery output must stay deterministic");
        assertArrayEquals(cacheSnapshot.get(truncatedName), Files.readAllBytes(truncated), "Zero-byte cache entry must be repaired");
        assertNoFastPackTempArtifacts(tempDir);
    }

    @Test
    void recompressJarParallelRepairsNonEmptyCorruptedCacheEntry(@TempDir Path tempDir) throws Exception {
        Path jar = tempDir.resolve("corrupt-cache.jar");
        Path cache = tempDir.resolve("cache/deflate-l9-v1");
        Fixture fixture = buildRecompressFixture(jar);

        FastJarPacker.RecompressStats first = FastJarPacker.recompressJarParallel(jar.toFile(), cache.toFile(), 9);
        byte[] firstOutput = Files.readAllBytes(jar);
        assertEquals(3, first.largeEntries());
        assertEquals(0, first.largeCacheHits());
        assertEquals(3, first.largeCacheMisses());

        List<Path> cacheFiles = cacheRawFiles(cache);
        assertEquals(3, cacheFiles.size());
        Map<String, byte[]> cacheSnapshot = snapshotCache(cache);

        // Corrupt one cache file with flipped bytes and another with a valid deflate stream for the wrong payload.
        Path flipped = cacheFiles.get(0);
        String flippedName = flipped.getFileName().toString();
        byte[] badBytes = cacheSnapshot.get(flippedName).clone();
        assertTrue(badBytes.length > 0, "Cache entry must be non-empty before corruption");
        badBytes[badBytes.length / 2] ^= (byte) 0xFF;
        Files.write(flipped, badBytes, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);

        Path wrongPayload = cacheFiles.get(1);
        String wrongName = wrongPayload.getFileName().toString();
        Files.write(wrongPayload, rawDeflate("wrong-cached-payload".getBytes(StandardCharsets.UTF_8), 9),
                StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);

        FastJarPacker.RecompressStats second = FastJarPacker.recompressJarParallel(jar.toFile(), cache.toFile(), 9);
        assertEquals(1, second.largeCacheHits());
        assertEquals(2, second.largeCacheMisses());
        assertArrayEquals(firstOutput, Files.readAllBytes(jar), "Corrupted cache recovery output must stay deterministic");
        assertArrayEquals(cacheSnapshot.get(flippedName), Files.readAllBytes(flipped), "Bit-flipped cache entry must be repaired");
        assertArrayEquals(cacheSnapshot.get(wrongName), Files.readAllBytes(wrongPayload), "Wrong-payload cache entry must be repaired");
        verifyPackagedJar(jar, fixture.files(), fixture.expectedOrder(), fixture.directories(), true);
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            for (ZipEntry entry : listZipEntries(zip)) {
                if (!entry.isDirectory()) {
                    byte[] actual = readAllBytes(zip.getInputStream(entry));
                    assertEquals(crc32(actual), entry.getCrc(), "CRC-32 mismatch for " + entry.getName());
                }
            }
        }
        assertNoFastPackTempArtifacts(tempDir);
    }

    @Test
    void recompressJarParallelRejectsMissingManifestAndCleansUp(@TempDir Path tempDir) throws Exception {
        Path jar = tempDir.resolve("no-manifest.jar");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(jar))) {
            writeStored(zos, "assets/combatant/a.txt", "hello".getBytes(StandardCharsets.UTF_8), FIXED_TIME);
        }
        byte[] original = Files.readAllBytes(jar);
        Path cache = tempDir.resolve("cache");
        assertThrows(IOException.class, () -> FastJarPacker.recompressJarParallel(jar.toFile(), cache.toFile(), 9));
        assertArrayEquals(original, Files.readAllBytes(jar), "Original archive must remain untouched on failure");
        assertFalse(Files.exists(tempDir.resolve("no-manifest.jar.fastpack.tmp")));
        assertNoFastPackTempArtifacts(tempDir);
    }

    @Test
    void repackReleaseJarRawCopiesRawEntriesReplacesAndAppends(@TempDir Path tempDir) throws Exception {
        Path input = tempDir.resolve("release-input.jar");
        byte[] manifest = MANIFEST_TEXT.getBytes(StandardCharsets.UTF_8);
        byte[] fallbackOld = "{\"providers\":[{\"file\":\"combatant:unicode/old.ttf\"}]}\n".getBytes(StandardCharsets.UTF_8);
        byte[] fallbackNew = "{\"providers\":[{\"file\":\"combatant:unicode/new.ttf\"},{\"file\":\"combatant:unicode/new2.ttf\"}]}\n"
                .getBytes(StandardCharsets.UTF_8);
        byte[] keepStored = pseudoRandomBytes(96 * 1024 + 13, 0x123456789ABCDEF0L);
        byte[] keepDeflated = repeatPattern("assets/combatant/data/compressed.dat payload line\n", 80_000);
        byte[] zeta = repeatPattern("zeta entry data ", 9_000);
        byte[] droppedDead = "dead entry".getBytes(StandardCharsets.UTF_8);
        byte[] droppedMaven = "<project/>".getBytes(StandardCharsets.UTF_8);
        byte[] oldProperties = "release=false\n".getBytes(StandardCharsets.UTF_8);
        byte[] newProperties = "profile=base\nrelease=true\ntarget=universal\n".getBytes(StandardCharsets.ISO_8859_1);
        byte[] releaseManifest = "{\"profile\":\"base\",\"target\":\"universal\"}\n".getBytes(StandardCharsets.UTF_8);

        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(input))) {
            writeDirectory(zos, "dir/", FIXED_TIME);
            writeDeflated(zos, "assets/combatant/font/unicode_fallback.json", fallbackOld, FIXED_TIME, 6);
            writeStored(zos, "assets/combatant/font/keep.ttf", keepStored, FIXED_TIME);
            writeDeflated(zos, "assets/combatant/data/compressed.dat", keepDeflated, FIXED_TIME, 6);
            writeDeflated(zos, "META-INF/maven/foo/bar/pom.xml", droppedMaven, FIXED_TIME, 6);
            writeDeflated(zos, "assets/combatant/dead.txt", droppedDead, FIXED_TIME, 6);
            writeDeflated(zos, "assets/combatant/zeta.txt", zeta, FIXED_TIME, 6);
            writeDeflated(zos, NON_ASCII_NAME, NON_ASCII_CONTENT, FIXED_TIME, 6);
            writeDeflated(zos, "META-INF/combatant/distribution.properties", oldProperties, FIXED_TIME, 6);
            writeDeflated(zos, MANIFEST_NAME, manifest, FIXED_TIME, 6);
        }
        List<RawZipEntry> inputRaw = parseRawZip(input);
        Map<String, RawZipEntry> inputRawByName = new LinkedHashMap<>();
        for (RawZipEntry entry : inputRaw) {
            inputRawByName.put(entry.name(), entry);
        }

        Set<String> drops = new LinkedHashSet<>(Arrays.asList(
                "META-INF/maven/foo/bar/pom.xml",
                "assets/combatant/dead.txt",
                "META-INF/combatant/distribution.properties"));
        Map<String, byte[]> replacements = new LinkedHashMap<>();
        replacements.put("assets/combatant/font/unicode_fallback.json", fallbackNew);
        Map<String, byte[]> extras = new LinkedHashMap<>();
        // Intentionally inserted out of lexicographic order to verify deterministic sorting.
        extras.put("META-INF/combatant/release-manifest.json", releaseManifest);
        extras.put("META-INF/combatant/distribution.properties", newProperties);

        Path outputTemp = tempDir.resolve("release-output.jar.tmp");
        int included = FastJarPacker.repackReleaseJarRaw(input.toFile(), outputTemp.toFile(), drops, replacements, extras, 9);
        assertEquals(8, included);

        List<String> expectedOrder = new ArrayList<>(Arrays.asList(
                MANIFEST_NAME,
                "assets/combatant/data/compressed.dat",
                "assets/combatant/font/keep.ttf",
                "assets/combatant/font/unicode_fallback.json",
                "assets/combatant/zeta.txt",
                NON_ASCII_NAME,
                "META-INF/combatant/distribution.properties",
                "META-INF/combatant/release-manifest.json"));
        Map<String, byte[]> expectedFiles = new LinkedHashMap<>();
        expectedFiles.put(MANIFEST_NAME, manifest);
        expectedFiles.put("assets/combatant/data/compressed.dat", keepDeflated);
        expectedFiles.put("assets/combatant/font/keep.ttf", keepStored);
        expectedFiles.put("assets/combatant/font/unicode_fallback.json", fallbackNew);
        expectedFiles.put("assets/combatant/zeta.txt", zeta);
        expectedFiles.put(NON_ASCII_NAME, NON_ASCII_CONTENT);
        expectedFiles.put("META-INF/combatant/distribution.properties", newProperties);
        expectedFiles.put("META-INF/combatant/release-manifest.json", releaseManifest);

        verifyPackagedJar(outputTemp, expectedFiles, expectedOrder, Collections.emptySet(), false);
        assertNoFastPackTempArtifacts(tempDir);

        Set<String> rawCopied = new LinkedHashSet<>(Arrays.asList(
                MANIFEST_NAME,
                "assets/combatant/data/compressed.dat",
                "assets/combatant/font/keep.ttf",
                "assets/combatant/zeta.txt",
                NON_ASCII_NAME));
        List<RawZipEntry> outputRaw = parseRawZip(outputTemp);
        assertEquals(expectedOrder, outputRaw.stream().map(RawZipEntry::name).collect(Collectors.toList()));
        for (RawZipEntry out : outputRaw) {
            assertEquals(20, out.locVersionNeeded(), "local version needed for " + out.name());
            assertEquals(0x0800, out.locFlags(), "local flags for " + out.name());
            assertEquals(0, out.locDosTime(), "DOS time must normalize to 0L for " + out.name());
            assertEquals(0x0021, out.locDosDate(), "DOS date must normalize to 1980-01-01 for " + out.name());
            assertEquals(0, out.locExtraLength(), "local extra length for " + out.name());
            assertEquals(0, out.cenExtraLength(), "central extra length for " + out.name());
            assertEquals(0, out.cenDosTime(), "central DOS time for " + out.name());
            assertEquals(0x0021, out.cenDosDate(), "central DOS date for " + out.name());
            if (rawCopied.contains(out.name())) {
                RawZipEntry in = inputRawByName.get(out.name());
                assertNotNull(in, "missing input raw entry " + out.name());
                assertEquals(in.method(), out.method(), "raw copy must preserve method for " + out.name());
                assertEquals(in.crc(), out.crc(), "raw copy CRC for " + out.name());
                assertEquals(in.compressedSize(), out.compressedSize(), "raw copy compressed size for " + out.name());
                assertEquals(in.uncompressedSize(), out.uncompressedSize(), "raw copy uncompressed size for " + out.name());
                assertArrayEquals(in.payload(), out.payload(), "raw payload must be copied verbatim for " + out.name());
            }
        }
        RawZipEntry replacedOut = findRaw(outputRaw, "assets/combatant/font/unicode_fallback.json");
        RawZipEntry replacedIn = inputRawByName.get("assets/combatant/font/unicode_fallback.json");
        assertNotEquals(replacedIn.crc(), replacedOut.crc(), "replacement entry must carry new content");
        assertFalse(Arrays.equals(replacedIn.payload(), replacedOut.payload()), "replacement payload must be re-deflated");
        RawZipEntry propsOut = findRaw(outputRaw, "META-INF/combatant/distribution.properties");
        assertEquals(8, propsOut.method());
        assertArrayEquals(newProperties, inflateRaw(propsOut.payload()), "distribution.properties content");
        RawZipEntry manifestOut = findRaw(outputRaw, "META-INF/combatant/release-manifest.json");
        assertEquals(8, manifestOut.method());
        assertArrayEquals(releaseManifest, inflateRaw(manifestOut.payload()), "release-manifest.json content");

        // Moving/deleting the output on Windows succeeds only if no file handle was leaked.
        Path moved = tempDir.resolve("release-output-moved.jar");
        Files.move(outputTemp, moved);
        assertTrue(Files.isRegularFile(moved));
        assertFalse(Files.exists(outputTemp));
    }

    @Test
    void repackReleaseJarRawHandlesLocalHeaderExtraFieldMismatchAndDataDescriptors(@TempDir Path tempDir) throws Exception {
        Path input = tempDir.resolve("manual.jar");
        byte[] manifest = MANIFEST_TEXT.getBytes(StandardCharsets.UTF_8);
        byte[] storedData = pseudoRandomBytes(2048, 0xABCDEF0123456789L);
        byte[] deflatedData = repeatPattern("deflated manual entry line\n", 5000);
        byte[] descriptorData = repeatPattern("descriptor entry data ", 4000);
        byte[] droppedData = "descriptor entry is dropped".getBytes(StandardCharsets.UTF_8);
        // Extra block bytes are deliberately different lengths in the local header vs central directory:
        // 7 bytes locally and 5 bytes centrally for stored/manifest, and 0/7 for deflated.bin.
        byte[] noExtra = new byte[0];
        List<ManualEntry> entries = new ArrayList<>();
        entries.add(new ManualEntry(MANIFEST_NAME, manifest, 8, DUMMY_LFH_EXTRA, DUMMY_CEN_EXTRA, false, 0x5A21, 0x576F, false));
        entries.add(new ManualEntry("stored.bin", storedData, 0, DUMMY_LFH_EXTRA, DUMMY_CEN_EXTRA, false, 0x5A21, 0x576F, false));
        entries.add(new ManualEntry("deflated.bin", deflatedData, 8, noExtra, DUMMY_LFH_EXTRA, false, 0x5A21, 0x576F, false));
        entries.add(new ManualEntry("descriptor.txt", droppedData, 8, DUMMY_CEN_EXTRA, noExtra, true, 0x5A21, 0x576F, false));
        Files.write(input, buildManualZip(entries, false));

        // Sanity-check that the crafted input is a real readable ZIP/JAR.
        try (ZipFile zip = new ZipFile(input.toFile())) {
            assertEquals(4, listZipEntries(zip).size());
            assertEquals(2048L, zip.getEntry("stored.bin").getSize());
        }
        List<RawZipEntry> inputRaw = parseRawZip(input);
        Map<String, RawZipEntry> inputRawByName = new LinkedHashMap<>();
        for (RawZipEntry entry : inputRaw) {
            inputRawByName.put(entry.name(), entry);
        }
        assertEquals(7, inputRawByName.get("stored.bin").locExtraLength());
        assertEquals(5, inputRawByName.get("stored.bin").cenExtraLength());
        assertEquals(0, inputRawByName.get("deflated.bin").locExtraLength());
        assertEquals(7, inputRawByName.get("deflated.bin").cenExtraLength());

        Map<String, byte[]> extras = new LinkedHashMap<>();
        extras.put("META-INF/combatant/release-manifest.json", "{\"ok\":true}\n".getBytes(StandardCharsets.UTF_8));
        extras.put("META-INF/combatant/distribution.properties", "release=true\n".getBytes(StandardCharsets.ISO_8859_1));
        Path outputTemp = tempDir.resolve("manual-output.jar.tmp");
        int included = FastJarPacker.repackReleaseJarRaw(input.toFile(), outputTemp.toFile(),
                Collections.singleton("descriptor.txt"), Collections.emptyMap(), extras, 9);
        assertEquals(5, included);

        List<String> expectedOrder = Arrays.asList(
                MANIFEST_NAME,
                "deflated.bin",
                "stored.bin",
                "META-INF/combatant/distribution.properties",
                "META-INF/combatant/release-manifest.json");
        Map<String, byte[]> expectedFiles = new LinkedHashMap<>();
        expectedFiles.put(MANIFEST_NAME, manifest);
        expectedFiles.put("deflated.bin", deflatedData);
        expectedFiles.put("stored.bin", storedData);
        expectedFiles.put("META-INF/combatant/distribution.properties", "release=true\n".getBytes(StandardCharsets.ISO_8859_1));
        expectedFiles.put("META-INF/combatant/release-manifest.json", "{\"ok\":true}\n".getBytes(StandardCharsets.UTF_8));
        verifyPackagedJar(outputTemp, expectedFiles, expectedOrder, Collections.emptySet(), false);

        List<RawZipEntry> outputRaw = parseRawZip(outputTemp);
        for (String name : Arrays.asList(MANIFEST_NAME, "deflated.bin", "stored.bin")) {
            RawZipEntry in = inputRawByName.get(name);
            RawZipEntry out = findRaw(outputRaw, name);
            assertEquals(in.method(), out.method(), "method for " + name);
            assertEquals(in.crc(), out.crc(), "crc for " + name);
            assertEquals(in.compressedSize(), out.compressedSize(), "compressed size for " + name);
            assertEquals(in.uncompressedSize(), out.uncompressedSize(), "uncompressed size for " + name);
            assertArrayEquals(in.payload(), out.payload(), "raw payload must skip the local extra field for " + name);
            assertEquals(0, out.locDosTime(), "DOS time for " + name);
            assertEquals(0x0021, out.locDosDate(), "DOS date for " + name);
            assertEquals(0, out.locExtraLength(), "local extra length for " + name);
            assertEquals(0, out.cenExtraLength(), "central extra length for " + name);
            assertEquals(0x0800, out.locFlags(), "flags for " + name);
        }
        assertNoFastPackTempArtifacts(tempDir);
    }

    @Test
    void repackReleaseJarRawReadsZip64CentralDirectory(@TempDir Path tempDir) throws Exception {
        Path input = tempDir.resolve("zip64-input.jar");
        byte[] manifest = MANIFEST_TEXT.getBytes(StandardCharsets.UTF_8);
        byte[] aData = repeatPattern("zip64 entry a ", 3000);
        byte[] bData = pseudoRandomBytes(1500, 0x0F1E2D3C4B5A6978L);
        List<ManualEntry> entries = new ArrayList<>();
        entries.add(new ManualEntry(MANIFEST_NAME, manifest, 8, new byte[0], new byte[0], false, 0x5A21, 0x576F, false));
        entries.add(new ManualEntry("assets/combatant/a.txt", aData, 8, DUMMY_LFH_EXTRA, new byte[0], false, 0x5A21, 0x576F, true));
        entries.add(new ManualEntry("assets/combatant/b.bin", bData, 0, new byte[0], DUMMY_CEN_EXTRA, false, 0x5A21, 0x576F, false));
        Files.write(input, buildManualZip(entries, true));

        try (ZipFile zip = new ZipFile(input.toFile())) {
            assertEquals(3, listZipEntries(zip).size());
            assertEquals(aData.length, zip.getEntry("assets/combatant/a.txt").getSize());
            assertEquals(bData.length, zip.getEntry("assets/combatant/b.bin").getCompressedSize());
        }
        Map<String, byte[]> inputRawPayloads = new LinkedHashMap<>();
        inputRawPayloads.put(MANIFEST_NAME, rawDeflate(manifest, 6));
        inputRawPayloads.put("assets/combatant/a.txt", rawDeflate(aData, 6));
        inputRawPayloads.put("assets/combatant/b.bin", bData);

        Path outputTemp = tempDir.resolve("zip64-output.jar.tmp");
        int included = FastJarPacker.repackReleaseJarRaw(input.toFile(), outputTemp.toFile(),
                Collections.emptySet(), Collections.emptyMap(), Collections.emptyMap(), 9);
        assertEquals(3, included);
        List<String> expectedOrder = Arrays.asList(MANIFEST_NAME, "assets/combatant/a.txt", "assets/combatant/b.bin");
        Map<String, byte[]> expectedFiles = new LinkedHashMap<>();
        expectedFiles.put(MANIFEST_NAME, manifest);
        expectedFiles.put("assets/combatant/a.txt", aData);
        expectedFiles.put("assets/combatant/b.bin", bData);
        verifyPackagedJar(outputTemp, expectedFiles, expectedOrder, Collections.emptySet(), false);
        List<RawZipEntry> outputRaw = parseRawZip(outputTemp);
        for (String name : expectedOrder) {
            RawZipEntry out = findRaw(outputRaw, name);
            int expectedMethod = "assets/combatant/b.bin".equals(name) ? 0 : 8;
            assertEquals(expectedMethod, out.method(), "method for " + name);
            assertArrayEquals(inputRawPayloads.get(name), out.payload(), "zip64 raw payload for " + name);
        }
        assertNoFastPackTempArtifacts(tempDir);
    }

    @Test
    void stressParallelDeflateAndRawCopySpeedAndNoLeakedHandles(@TempDir Path tempDir) throws Exception {
        Path jar = tempDir.resolve("stress.jar");
        Path cache = tempDir.resolve("cache/stress-l9");
        Path releaseTemp = tempDir.resolve("stress-release.jar.tmp");

        Map<String, byte[]> expectedFiles = new LinkedHashMap<>();
        List<String> inputOrder = new ArrayList<>();
        byte[] manifest = MANIFEST_TEXT.getBytes(StandardCharsets.UTF_8);
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(jar))) {
            // ~1 MiB of small entries.
            for (int i = 0; i < 120; i++) {
                String name = String.format(Locale.ROOT, "assets/combatant/small/entry-%03d.txt", i);
                byte[] data = repeatPattern("small stress entry " + i + " - abcdefghijklmnopqrstuvwxyz 0123456789\n", 8 * 1024);
                writeStored(zos, name, data, FIXED_TIME);
                expectedFiles.put(name, data);
                inputOrder.add(name);
            }
            // 10 MiB total of large entries: compressible plus incompressible.
            addStressLarge(zos, "large/compressible-a.bin", repeatPattern("compressible-large-payload-0123456789-ABCDEFGHIJKLMNOPQRSTUVWXYZ\n", 3 * 1024 * 1024), expectedFiles, inputOrder);
            addStressLarge(zos, "large/compressible-b.bin", repeatPattern("second-compressible-payload-\n", 2 * 1024 * 1024), expectedFiles, inputOrder);
            addStressLarge(zos, "large/random-a.bin", pseudoRandomBytes(3 * 1024 * 1024 / 2, 0xDEADBEEFCAFEBABEL), expectedFiles, inputOrder);
            addStressLarge(zos, "large/random-b.bin", pseudoRandomBytes(3 * 1024 * 1024 / 2, 0x0123456789ABCDEFL), expectedFiles, inputOrder);
            addStressLarge(zos, "large/compressible-c.bin", repeatPattern("third-compressible-large-payload-\n", 1024 * 1024), expectedFiles, inputOrder);
            writeStored(zos, MANIFEST_NAME, manifest, FIXED_TIME);
            expectedFiles.put(MANIFEST_NAME, manifest);
            inputOrder.add(MANIFEST_NAME);
        }
        List<String> expectedOrder = new ArrayList<>();
        expectedOrder.add(MANIFEST_NAME);
        for (String name : inputOrder) {
            if (!name.equals(MANIFEST_NAME)) {
                expectedOrder.add(name);
            }
        }

        long missStart = System.nanoTime();
        FastJarPacker.RecompressStats miss = FastJarPacker.recompressJarParallel(jar.toFile(), cache.toFile(), 9);
        long missMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - missStart);
        assertEquals(5, miss.largeEntries());
        assertEquals(0, miss.largeCacheHits());
        assertEquals(5, miss.largeCacheMisses());

        long hitStart = System.nanoTime();
        FastJarPacker.RecompressStats hit = FastJarPacker.recompressJarParallel(jar.toFile(), cache.toFile(), 9);
        long hitMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - hitStart);
        assertEquals(5, hit.largeCacheHits());
        assertEquals(0, hit.largeCacheMisses());
        assertTrue(missMillis < 30_000L, "Cold parallel deflate took too long: " + missMillis + " ms");
        assertTrue(hitMillis < 10_000L, "Cache-hit recompress took too long: " + hitMillis + " ms");
        assertTrue(hitMillis <= missMillis, "Cache-hit run (" + hitMillis + " ms) should not be slower than cold run (" + missMillis + " ms)");
        verifyPackagedJar(jar, expectedFiles, expectedOrder, Collections.emptySet(), true);

        long rawStart = System.nanoTime();
        int included = FastJarPacker.repackReleaseJarRaw(jar.toFile(), releaseTemp.toFile(),
                Collections.emptySet(), Collections.emptyMap(), Collections.emptyMap(), 9);
        long rawMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - rawStart);
        assertEquals(expectedFiles.size(), included);
        assertTrue(rawMillis < 10_000L, "Raw release copy took too long: " + rawMillis + " ms");
        assertTrue(rawMillis <= missMillis, "Raw copy (" + rawMillis + " ms) should not exceed cold deflate (" + missMillis + " ms)");

        // Light content verification of the raw-copied release JAR: retained entries are sorted
        // lexicographically with META-INF/MANIFEST.MF forced first.
        List<String> expectedReleaseOrder = new ArrayList<>();
        expectedReleaseOrder.add(MANIFEST_NAME);
        expectedOrder.stream().filter(name -> !MANIFEST_NAME.equals(name)).sorted().forEach(expectedReleaseOrder::add);
        try (ZipFile zip = new ZipFile(releaseTemp.toFile())) {
            List<ZipEntry> entries = listZipEntries(zip);
            assertEquals(expectedReleaseOrder, entries.stream().map(ZipEntry::getName).collect(Collectors.toList()));
            for (ZipEntry entry : entries) {
                byte[] actual = readAllBytes(zip.getInputStream(entry));
                assertArrayEquals(expectedFiles.get(entry.getName()), actual, "Raw copy content mismatch for " + entry.getName());
            }
        }
        System.out.printf(Locale.ROOT,
                "stress benchmark: cold=%d ms, cache-hit=%d ms, raw-release-copy=%d ms (payload=%d bytes, files=%d)%n",
                missMillis, hitMillis, rawMillis, miss.uncompressedBytes(), expectedFiles.size());

        assertNoFastPackTempArtifacts(tempDir);

        // Moving files that were recently read/written proves no handles remain open on Windows.
        List<Path> cacheFiles = cacheRawFiles(cache);
        assertFalse(cacheFiles.isEmpty());
        Path firstCache = cacheFiles.get(0);
        Path cacheMoved = firstCache.resolveSibling(firstCache.getFileName().toString() + ".moved");
        Files.move(firstCache, cacheMoved);
        Files.move(cacheMoved, firstCache);
        Path releaseMoved = tempDir.resolve("stress-release-moved.jar");
        Files.move(releaseTemp, releaseMoved);
        Path jarMoved = tempDir.resolve("stress-moved.jar");
        Files.move(jar, jarMoved);
        assertTrue(Files.isRegularFile(jarMoved));
        assertTrue(Files.isRegularFile(releaseMoved));

        // Worker threads must be gone once the calls return.
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        boolean workersAlive = true;
        while (System.nanoTime() < deadline) {
            workersAlive = Thread.getAllStackTraces().keySet().stream()
                    .anyMatch(thread -> thread.isAlive() && thread.getName().startsWith("fast-jar-packer-"));
            if (!workersAlive) {
                break;
            }
            Thread.sleep(20L);
        }
        assertFalse(workersAlive, "FastJarPacker worker threads were not shut down");
    }

    @Test
    void recompressJarParallelCacheKeyIncludesCompressionLevel(@TempDir Path tempDir) throws Exception {
        Path jar = tempDir.resolve("level.jar");
        Path cache = tempDir.resolve("cache");
        byte[] manifest = MANIFEST_TEXT.getBytes(StandardCharsets.UTF_8);
        byte[] payload = repeatPattern("compression level cache key payload 0123456789\n", 220 * 1024);
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(jar))) {
            writeStored(zos, "large/payload.bin", payload, FIXED_TIME);
            writeStored(zos, MANIFEST_NAME, manifest, FIXED_TIME);
        }

        FastJarPacker.RecompressStats level1 = FastJarPacker.recompressJarParallel(jar.toFile(), cache.toFile(), 1);
        assertEquals(1, level1.largeEntries());
        assertEquals(0, level1.largeCacheHits());
        assertEquals(1, level1.largeCacheMisses());
        List<String> level1Names = cacheRawFiles(cache).stream()
                .map(path -> path.getFileName().toString())
                .collect(Collectors.toList());
        assertEquals(1, level1Names.size());
        assertTrue(level1Names.get(0).startsWith("v1-L1-" + payload.length + "-"), level1Names.toString());
        RawZipEntry level1Out = findRaw(parseRawZip(jar), "large/payload.bin");
        assertEquals(8, level1Out.method());
        assertArrayEquals(payload, inflateRaw(level1Out.payload()));

        FastJarPacker.RecompressStats level9 = FastJarPacker.recompressJarParallel(jar.toFile(), cache.toFile(), 9);
        assertEquals(1, level9.largeEntries());
        assertEquals(0, level9.largeCacheHits());
        assertEquals(1, level9.largeCacheMisses());
        List<String> level9Names = cacheRawFiles(cache).stream()
                .map(path -> path.getFileName().toString())
                .collect(Collectors.toList());
        assertEquals(2, level9Names.size());
        assertTrue(level9Names.stream().anyMatch(name -> name.startsWith("v1-L9-" + payload.length + "-")), level9Names.toString());
        RawZipEntry level9Out = findRaw(parseRawZip(jar), "large/payload.bin");
        assertEquals(8, level9Out.method());
        assertArrayEquals(payload, inflateRaw(level9Out.payload()));
        try (ZipFile zip = new ZipFile(jar.toFile());
             JarFile jarFile = new JarFile(jar.toFile())) {
            assertArrayEquals(payload, readAllBytes(zip.getInputStream(zip.getEntry("large/payload.bin"))));
            assertNotNull(jarFile.getManifest());
        }
        assertNoFastPackTempArtifacts(tempDir);
    }

    @Test
    void repackReleaseJarRawWritesZip64EndOfCentralDirectoryForManyEntries(@TempDir Path tempDir) throws Exception {
        final int dataEntries = 65_535; // plus manifest = 65,536 entries, forcing ZIP64 EOCD fields.
        Path input = tempDir.resolve("many-input.jar");
        Path outputTemp = tempDir.resolve("many-output.jar.tmp");
        byte[] manifest = MANIFEST_TEXT.getBytes(StandardCharsets.UTF_8);
        byte[] empty = new byte[0];
        String prefix = "assets/combatant/many/entry-";
        List<ManualEntry> entries = new ArrayList<>(dataEntries + 1);
        entries.add(new ManualEntry(MANIFEST_NAME, manifest, 8, new byte[0], new byte[0], false, 0x5A21, 0x576F, false));
        for (int i = 0; i < dataEntries; i++) {
            String name = prefix + String.format(Locale.ROOT, "%05d", i) + ".txt";
            entries.add(new ManualEntry(name, empty, 0, i % 2 == 0 ? DUMMY_LFH_EXTRA : new byte[0], new byte[0], false, 0x5A21, 0x576F, false));
        }
        Files.write(input, buildManualZip(entries, true));

        int included = FastJarPacker.repackReleaseJarRaw(input.toFile(), outputTemp.toFile(),
                Collections.emptySet(), Collections.emptyMap(), Collections.emptyMap(), 9);
        assertEquals(dataEntries + 1, included);

        byte[] output = Files.readAllBytes(outputTemp);
        assertTrue(output.length > 22 + 20 + 56, "output too small for ZIP64 EOCD");
        int eocd = output.length - 22;
        assertEquals(0x06054b50L, le32(output, eocd), "EOCD signature");
        assertEquals(0xFFFF, le16(output, eocd + 8), "EOCD entries on disk sentinel");
        assertEquals(0xFFFF, le16(output, eocd + 10), "EOCD total entries sentinel");
        assertEquals(0xFFFFFFFFL, le32(output, eocd + 12), "EOCD central size sentinel");
        assertEquals(0xFFFFFFFFL, le32(output, eocd + 16), "EOCD central offset sentinel");
        int locator = eocd - 20;
        assertEquals(0x07064b50L, le32(output, locator), "ZIP64 locator signature");
        long zip64EocdOffset = le64(output, locator + 8);
        int zip64Eocd = (int) zip64EocdOffset;
        assertEquals(0x06064b50L, le32(output, zip64Eocd), "ZIP64 EOCD signature");
        assertEquals(44L, le64(output, zip64Eocd + 4), "ZIP64 EOCD record size");
        assertEquals((long) (dataEntries + 1), le64(output, zip64Eocd + 32), "ZIP64 EOCD total entries");

        try (ZipFile zip = new ZipFile(outputTemp.toFile())) {
            List<ZipEntry> zipEntries = listZipEntries(zip);
            assertEquals(dataEntries + 1, zipEntries.size());
            assertEquals(MANIFEST_NAME, zipEntries.get(0).getName());
            assertEquals(prefix + "00000.txt", zipEntries.get(1).getName());
            assertEquals(prefix + String.format(Locale.ROOT, "%05d", dataEntries - 1) + ".txt",
                    zipEntries.get(zipEntries.size() - 1).getName());
            assertEquals(ZipEntry.STORED, zipEntries.get(1).getMethod());
            assertEquals(0L, zipEntries.get(1).getSize());
            assertEquals(MANIFEST_TEXT, new String(readAllBytes(zip.getInputStream(zipEntries.get(0))), StandardCharsets.UTF_8));
        }
        try (JarInputStream jis = new JarInputStream(Files.newInputStream(outputTemp))) {
            assertNotNull(jis.getManifest(), "JarInputStream manifest for ZIP64 output");
        }
        assertNoFastPackTempArtifacts(tempDir);
    }

    // ------------------------------------------------------------------
    // Fixture builders and verification helpers
    // ------------------------------------------------------------------

    private record Fixture(Map<String, byte[]> files, List<String> expectedOrder, Set<String> directories) {
    }

    private static Fixture buildRecompressFixture(Path jarPath) throws IOException {
        Map<String, byte[]> files = new LinkedHashMap<>();
        Set<String> directories = new LinkedHashSet<>();
        List<String> inputOrder = new ArrayList<>();

        byte[] smallCompressible = repeatPattern("combatant-small-entry-data-", 24_000);
        byte[] smallDeflated = repeatPattern("{\"key\":\"value\",\"number\":12345}\n", 12_000);
        byte[] largeCompressible = repeatPattern("combatant-large-compressible-block-0123456789\n", 600_000);
        byte[] largeRandom = pseudoRandomBytes(600_000, 0x9E3779B97F4A7C15L);
        byte[] largeDeflatedInput = repeatPattern("already-deflated-large-input-payload ", 320_000);
        byte[] empty = new byte[0];
        byte[] manifest = MANIFEST_TEXT.getBytes(StandardCharsets.UTF_8);

        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(jarPath))) {
            writeDirectory(zos, "a/", FIXED_TIME);
            directories.add("a/");
            inputOrder.add("a/");
            // 0L timestamp exercises the DOS 1980-01-01 epoch conversion path.
            writeDirectory(zos, "a/b/", 0L);
            directories.add("a/b/");
            inputOrder.add("a/b/");

            writeStored(zos, "a/empty.bin", empty, FIXED_TIME);
            files.put("a/empty.bin", empty);
            inputOrder.add("a/empty.bin");

            writeStored(zos, "small/compressible.txt", smallCompressible, FIXED_TIME);
            files.put("small/compressible.txt", smallCompressible);
            inputOrder.add("small/compressible.txt");

            writeDeflated(zos, "small/already-deflated.txt", smallDeflated, FIXED_TIME, 6);
            files.put("small/already-deflated.txt", smallDeflated);
            inputOrder.add("small/already-deflated.txt");

            writeStored(zos, "large/compressible.bin", largeCompressible, FIXED_TIME);
            files.put("large/compressible.bin", largeCompressible);
            inputOrder.add("large/compressible.bin");

            writeStored(zos, "large/random.bin", largeRandom, FIXED_TIME);
            files.put("large/random.bin", largeRandom);
            inputOrder.add("large/random.bin");

            writeDeflated(zos, "large/deflated-input.bin", largeDeflatedInput, FIXED_TIME, 6);
            files.put("large/deflated-input.bin", largeDeflatedInput);
            inputOrder.add("large/deflated-input.bin");

            writeDeflated(zos, NON_ASCII_NAME, NON_ASCII_CONTENT, FIXED_TIME, 6);
            files.put(NON_ASCII_NAME, NON_ASCII_CONTENT);
            inputOrder.add(NON_ASCII_NAME);

            // Manifest is intentionally written last.
            writeStored(zos, MANIFEST_NAME, manifest, FIXED_TIME);
            files.put(MANIFEST_NAME, manifest);
            inputOrder.add(MANIFEST_NAME);
        }

        List<String> expectedOrder = new ArrayList<>();
        expectedOrder.add(MANIFEST_NAME);
        for (String name : inputOrder) {
            if (!MANIFEST_NAME.equals(name)) {
                expectedOrder.add(name);
            }
        }
        return new Fixture(files, expectedOrder, directories);
    }

    private static void verifyRecompressRawLayout(Path jar, Fixture fixture, Map<String, RawZipEntry> inputRawByName) throws IOException {
        List<RawZipEntry> outputRaw = parseRawZip(jar);
        assertEquals(fixture.expectedOrder(), outputRaw.stream().map(RawZipEntry::name).collect(Collectors.toList()));
        assertEquals(MANIFEST_NAME, outputRaw.get(0).name());
        for (RawZipEntry out : outputRaw) {
            RawZipEntry in = inputRawByName.get(out.name());
            assertNotNull(in, "missing input raw entry " + out.name());
            assertEquals(20, out.locVersionNeeded(), "local version needed for " + out.name());
            assertEquals(20, out.cenVersionNeeded(), "central version needed for " + out.name());
            assertEquals(0x0800, out.locFlags(), "local flags for " + out.name());
            assertEquals(0x0800, out.cenFlags(), "central flags for " + out.name());
            assertEquals(0, out.locExtraLength(), "local extra length for " + out.name());
            assertEquals(0, out.cenExtraLength(), "central extra length for " + out.name());
            assertEquals(in.locDosTime(), out.locDosTime(), "DOS time not preserved for " + out.name());
            assertEquals(in.locDosDate(), out.locDosDate(), "DOS date not preserved for " + out.name());
            boolean directory = fixture.directories().contains(out.name());
            boolean emptyFile = !directory && fixture.files().get(out.name()).length == 0;
            if (directory || emptyFile) {
                assertEquals(0, out.method(), "stored method for " + out.name());
                assertEquals(0L, out.uncompressedSize(), "uncompressed size for " + out.name());
                assertEquals(0L, out.compressedSize(), "compressed size for " + out.name());
                assertEquals(0L, out.crc(), "crc for " + out.name());
                assertEquals(0, out.payload().length, "payload length for " + out.name());
            } else {
                byte[] content = fixture.files().get(out.name());
                assertEquals(8, out.method(), "deflated method for " + out.name());
                assertEquals(content.length, out.uncompressedSize(), "uncompressed size for " + out.name());
                assertEquals(out.payload().length, out.compressedSize(), "compressed size for " + out.name());
                assertTrue(out.compressedSize() > 0L, "compressed payload for " + out.name());
                assertEquals(crc32(content), out.crc(), "crc for " + out.name());
                assertArrayEquals(content, inflateRaw(out.payload()), "raw deflate payload mismatch for " + out.name());
            }
        }
    }

    private static void verifyPackagedJar(
            Path jarPath,
            Map<String, byte[]> expectedFiles,
            List<String> expectedOrder,
            Set<String> expectedDirectories,
            boolean allNonEmptyDeflated) throws IOException {
        // 1) java.util.zip.ZipFile
        try (ZipFile zip = new ZipFile(jarPath.toFile())) {
            List<ZipEntry> entries = listZipEntries(zip);
            assertEquals(expectedOrder, entries.stream().map(ZipEntry::getName).collect(Collectors.toList()), "ZipFile entry order");
            assertEquals(expectedFiles.size() + expectedDirectories.size(), entries.size(), "ZipFile entry count");
            Set<String> seenFiles = new LinkedHashSet<>();
            Set<String> seenDirs = new LinkedHashSet<>();
            for (ZipEntry entry : entries) {
                if (entry.isDirectory()) {
                    assertTrue(expectedDirectories.contains(entry.getName()), "Unexpected directory " + entry.getName());
                    assertEquals(0L, entry.getSize(), "directory size " + entry.getName());
                    assertEquals(0L, entry.getCompressedSize(), "directory compressed size " + entry.getName());
                    assertEquals(0L, entry.getCrc(), "directory crc " + entry.getName());
                    assertEquals(ZipEntry.STORED, entry.getMethod(), "directory method " + entry.getName());
                    seenDirs.add(entry.getName());
                } else {
                    assertTrue(expectedFiles.containsKey(entry.getName()), "Unexpected file " + entry.getName());
                    byte[] expected = expectedFiles.get(entry.getName());
                    byte[] actual = readAllBytes(zip.getInputStream(entry));
                    assertArrayEquals(expected, actual, "ZipFile content mismatch for " + entry.getName());
                    if (expected.length == 0) {
                        assertEquals(ZipEntry.STORED, entry.getMethod(), "zero-byte file must be stored: " + entry.getName());
                        assertEquals(0L, entry.getSize());
                        assertEquals(0L, entry.getCompressedSize());
                    } else if (allNonEmptyDeflated) {
                        assertEquals(ZipEntry.DEFLATED, entry.getMethod(), "non-empty file must be deflated: " + entry.getName());
                    } else {
                        assertTrue(entry.getMethod() == ZipEntry.STORED || entry.getMethod() == ZipEntry.DEFLATED,
                                "unexpected compression method for " + entry.getName());
                        if (entry.getMethod() == ZipEntry.STORED) {
                            assertEquals(entry.getSize(), entry.getCompressedSize(), "stored entry size mismatch for " + entry.getName());
                        }
                    }
                    seenFiles.add(entry.getName());
                }
            }
            assertEquals(expectedFiles.keySet(), seenFiles, "ZipFile files");
            assertEquals(expectedDirectories, seenDirs, "ZipFile directories");
        }

        // 2) java.util.jar.JarFile
        try (JarFile jarFile = new JarFile(jarPath.toFile())) {
            Manifest manifest = jarFile.getManifest();
            assertNotNull(manifest, "JarFile.getManifest()");
            assertEquals("true", manifest.getMainAttributes().getValue("Multi-Release"), "JarFile Multi-Release");
            assertNotNull(jarFile.getEntry(MANIFEST_NAME), "JarFile manifest entry");
            List<JarEntry> entries = listJarEntries(jarFile);
            assertEquals(expectedOrder, entries.stream().map(JarEntry::getName).collect(Collectors.toList()), "JarFile entry order");
            for (JarEntry entry : entries) {
                if (!entry.isDirectory()) {
                    assertTrue(expectedFiles.containsKey(entry.getName()), "Unexpected JarFile entry " + entry.getName());
                    byte[] actual = readAllBytes(jarFile.getInputStream(entry));
                    assertArrayEquals(expectedFiles.get(entry.getName()), actual, "JarFile content mismatch for " + entry.getName());
                }
            }
        }

        // 3) java.util.jar.JarInputStream
        try (InputStream rawIn = Files.newInputStream(jarPath);
             JarInputStream jis = new JarInputStream(rawIn)) {
            Manifest manifest = jis.getManifest();
            assertNotNull(manifest, "JarInputStream.getManifest()");
            assertEquals("true", manifest.getMainAttributes().getValue("Multi-Release"), "JarInputStream Multi-Release");
            Set<String> seen = new LinkedHashSet<>();
            JarEntry entry;
            while ((entry = jis.getNextJarEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                assertTrue(expectedFiles.containsKey(entry.getName()), "Unexpected JarInputStream entry " + entry.getName());
                byte[] actual = readFully(jis);
                assertArrayEquals(expectedFiles.get(entry.getName()), actual, "JarInputStream content mismatch for " + entry.getName());
                seen.add(entry.getName());
            }
            Set<String> expectedStreamFiles = new LinkedHashSet<>(expectedFiles.keySet());
            expectedStreamFiles.remove(MANIFEST_NAME);
            assertEquals(expectedStreamFiles, seen, "JarInputStream file entries");
        }
    }

    private static List<ZipEntry> listZipEntries(ZipFile zip) {
        List<ZipEntry> entries = new ArrayList<>();
        Enumeration<? extends ZipEntry> enumeration = zip.entries();
        while (enumeration.hasMoreElements()) {
            entries.add(enumeration.nextElement());
        }
        return entries;
    }

    private static List<JarEntry> listJarEntries(JarFile jarFile) {
        List<JarEntry> entries = new ArrayList<>();
        Enumeration<JarEntry> enumeration = jarFile.entries();
        while (enumeration.hasMoreElements()) {
            entries.add(enumeration.nextElement());
        }
        return entries;
    }

    private static void writeDirectory(ZipOutputStream zos, String name, long timeMillis) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(timeMillis);
        entry.setMethod(ZipEntry.STORED);
        entry.setSize(0L);
        entry.setCompressedSize(0L);
        entry.setCrc(0L);
        zos.putNextEntry(entry);
        zos.closeEntry();
    }

    private static void writeStored(ZipOutputStream zos, String name, byte[] data, long timeMillis) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(timeMillis);
        entry.setMethod(ZipEntry.STORED);
        entry.setSize(data.length);
        entry.setCompressedSize(data.length);
        entry.setCrc(crc32(data));
        zos.putNextEntry(entry);
        if (data.length > 0) {
            zos.write(data);
        }
        zos.closeEntry();
    }

    private static void writeDeflated(ZipOutputStream zos, String name, byte[] data, long timeMillis, int level) throws IOException {
        zos.setLevel(level);
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(timeMillis);
        entry.setMethod(ZipEntry.DEFLATED);
        zos.putNextEntry(entry);
        if (data.length > 0) {
            zos.write(data);
        }
        zos.closeEntry();
    }

    private static void addStressLarge(
            ZipOutputStream zos,
            String name,
            byte[] data,
            Map<String, byte[]> expectedFiles,
            List<String> inputOrder) throws IOException {
        writeStored(zos, name, data, FIXED_TIME);
        expectedFiles.put(name, data);
        inputOrder.add(name);
    }

    private static byte[] readAllBytes(InputStream in) throws IOException {
        try (InputStream stream = in) {
            return stream.readAllBytes();
        }
    }

    private static byte[] readFully(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) >= 0) {
            if (read > 0) {
                out.write(buffer, 0, read);
            }
        }
        return out.toByteArray();
    }

    private static byte[] repeatPattern(String pattern, int targetSize) {
        byte[] unit = pattern.getBytes(StandardCharsets.UTF_8);
        byte[] result = new byte[targetSize];
        for (int i = 0; i < targetSize; i++) {
            result[i] = unit[i % unit.length];
        }
        return result;
    }

    private static byte[] pseudoRandomBytes(int size, long seed) {
        byte[] data = new byte[size];
        long state = seed == 0L ? 0x9E3779B97F4A7C15L : seed;
        for (int i = 0; i < size; i++) {
            state ^= state << 13;
            state ^= state >>> 7;
            state ^= state << 17;
            data[i] = (byte) (state >>> 24);
        }
        return data;
    }

    private static long crc32(byte[] data) {
        CRC32 crc32 = new CRC32();
        crc32.update(data);
        return crc32.getValue();
    }

    private static byte[] rawDeflate(byte[] data, int level) {
        Deflater deflater = new Deflater(level, true);
        try {
            deflater.setInput(data);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            while (!deflater.finished()) {
                int produced = deflater.deflate(buffer, 0, buffer.length);
                if (produced > 0) {
                    out.write(buffer, 0, produced);
                }
            }
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    private static byte[] inflateRaw(byte[] compressed) throws IOException {
        Inflater inflater = new Inflater(true);
        try {
            inflater.setInput(compressed);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            while (!inflater.finished()) {
                int produced = inflater.inflate(buffer);
                if (produced > 0) {
                    out.write(buffer, 0, produced);
                } else if (inflater.needsInput() || inflater.needsDictionary()) {
                    throw new IOException("Truncated raw deflate stream");
                }
            }
            return out.toByteArray();
        } catch (java.util.zip.DataFormatException e) {
            throw new IOException("Invalid raw deflate stream", e);
        } finally {
            inflater.end();
        }
    }

    private static List<Path> cacheRawFiles(Path cacheDir) throws IOException {
        if (!Files.isDirectory(cacheDir)) {
            return Collections.emptyList();
        }
        try (Stream<Path> stream = Files.list(cacheDir)) {
            return stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".raw"))
                    .sorted()
                    .collect(Collectors.toList());
        }
    }

    private static Map<String, byte[]> snapshotCache(Path cacheDir) throws IOException {
        Map<String, byte[]> snapshot = new TreeMap<>();
        for (Path file : cacheRawFiles(cacheDir)) {
            snapshot.put(file.getFileName().toString(), Files.readAllBytes(file));
        }
        return snapshot;
    }

    private static Map<String, Long> snapshotCacheMtimes(Path cacheDir) throws IOException {
        Map<String, Long> snapshot = new TreeMap<>();
        for (Path file : cacheRawFiles(cacheDir)) {
            snapshot.put(file.getFileName().toString(), Files.getLastModifiedTime(file).toMillis());
        }
        return snapshot;
    }

    private static void assertNoFastPackTempArtifacts(Path dir) throws IOException {
        try (Stream<Path> stream = Files.walk(dir)) {
            List<Path> leftovers = stream.filter(Files::isRegularFile)
                    .filter(path -> {
                        String name = path.getFileName().toString();
                        return name.contains(".fastpack.tmp") || name.contains(".tmp.");
                    })
                    .collect(Collectors.toList());
            assertTrue(leftovers.isEmpty(), "Unexpected temporary artifacts: " + leftovers);
        }
    }

    // ------------------------------------------------------------------
    // Independent raw ZIP parsing and ZIP64/manual ZIP construction helpers
    // ------------------------------------------------------------------

    private record RawZipEntry(
            String name,
            int cenVersionNeeded,
            int cenFlags,
            int cenDosTime,
            int cenDosDate,
            int cenExtraLength,
            int locVersionNeeded,
            int locFlags,
            int locDosTime,
            int locDosDate,
            int locExtraLength,
            int method,
            long crc,
            long compressedSize,
            long uncompressedSize,
            long localHeaderOffset,
            byte[] payload) {
    }

    private static RawZipEntry findRaw(List<RawZipEntry> entries, String name) {
        for (RawZipEntry entry : entries) {
            if (entry.name().equals(name)) {
                return entry;
            }
        }
        throw new AssertionError("Raw entry not found: " + name);
    }

    private static List<RawZipEntry> parseRawZip(Path path) throws IOException {
        byte[] bytes = Files.readAllBytes(path);
        int eocd = -1;
        for (int i = bytes.length - 22; i >= 0; i--) {
            if (le32(bytes, i) == 0x06054b50L && i + 22 + le16(bytes, i + 20) == bytes.length) {
                eocd = i;
                break;
            }
        }
        assertTrue(eocd >= 0, "EOCD not found in " + path);
        int totalEntries = le16(bytes, eocd + 10);
        int centralOffset = (int) le32(bytes, eocd + 16);
        List<RawZipEntry> entries = new ArrayList<>();
        int p = centralOffset;
        for (int i = 0; i < totalEntries; i++) {
            assertEquals(0x02014b50L, le32(bytes, p), "central directory signature");
            int cenVersionNeeded = le16(bytes, p + 6);
            int cenFlags = le16(bytes, p + 8);
            int method = le16(bytes, p + 10);
            int cenDosTime = le16(bytes, p + 12);
            int cenDosDate = le16(bytes, p + 14);
            long crc = le32(bytes, p + 16);
            long compressedSize = le32(bytes, p + 20);
            long uncompressedSize = le32(bytes, p + 24);
            int nameLength = le16(bytes, p + 28);
            int cenExtraLength = le16(bytes, p + 30);
            int commentLength = le16(bytes, p + 32);
            long localOffset = le32(bytes, p + 42);
            String name = new String(bytes, p + 46, nameLength, StandardCharsets.UTF_8);

            int loc = (int) localOffset;
            assertEquals(0x04034b50L, le32(bytes, loc), "local header signature for " + name);
            int locVersionNeeded = le16(bytes, loc + 4);
            int locFlags = le16(bytes, loc + 6);
            int locDosTime = le16(bytes, loc + 10);
            int locDosDate = le16(bytes, loc + 12);
            int locNameLength = le16(bytes, loc + 26);
            int locExtraLength = le16(bytes, loc + 28);
            int dataStart = loc + 30 + locNameLength + locExtraLength;
            assertTrue(dataStart + compressedSize <= bytes.length, "payload out of bounds for " + name);
            byte[] payload = Arrays.copyOfRange(bytes, dataStart, dataStart + (int) compressedSize);
            entries.add(new RawZipEntry(name, cenVersionNeeded, cenFlags, cenDosTime, cenDosDate, cenExtraLength,
                    locVersionNeeded, locFlags, locDosTime, locDosDate, locExtraLength, method, crc,
                    compressedSize, uncompressedSize, localOffset, payload));
            p += 46 + nameLength + cenExtraLength + commentLength;
        }
        return entries;
    }

    private static int le16(byte[] bytes, int offset) {
        return (bytes[offset] & 0xff) | ((bytes[offset + 1] & 0xff) << 8);
    }

    private static long le32(byte[] bytes, int offset) {
        return (le16(bytes, offset) & 0xffffL) | ((le16(bytes, offset + 2) & 0xffffL) << 16);
    }

    private static long le64(byte[] bytes, int offset) {
        return le32(bytes, offset) | (le32(bytes, offset + 4) << 32);
    }

    private static final class ManualEntry {
        final String name;
        final byte[] data;
        final int method;
        final byte[] lfhExtra;
        final byte[] cenExtra;
        final boolean dataDescriptor;
        final int dosTime;
        final int dosDate;
        final boolean zip64Central;

        ManualEntry(String name, byte[] data, int method, byte[] lfhExtra, byte[] cenExtra,
                    boolean dataDescriptor, int dosTime, int dosDate, boolean zip64Central) {
            this.name = name;
            this.data = data;
            this.method = method;
            this.lfhExtra = lfhExtra;
            this.cenExtra = cenExtra;
            this.dataDescriptor = dataDescriptor;
            this.dosTime = dosTime;
            this.dosDate = dosDate;
            this.zip64Central = zip64Central;
        }
    }

    private static final class ManualCentralPlan {
        final byte[] nameBytes;
        final int flags;
        final int method;
        final int dosTime;
        final int dosDate;
        final long crc;
        final long compressedSize;
        final long uncompressedSize;
        final long localOffset;
        final byte[] centralExtra;
        final boolean zip64Central;

        ManualCentralPlan(byte[] nameBytes, int flags, int method, int dosTime, int dosDate,
                          long crc, long compressedSize, long uncompressedSize, long localOffset,
                          byte[] centralExtra, boolean zip64Central) {
            this.nameBytes = nameBytes;
            this.flags = flags;
            this.method = method;
            this.dosTime = dosTime;
            this.dosDate = dosDate;
            this.crc = crc;
            this.compressedSize = compressedSize;
            this.uncompressedSize = uncompressedSize;
            this.localOffset = localOffset;
            this.centralExtra = centralExtra;
            this.zip64Central = zip64Central;
        }
    }

    private static byte[] buildManualZip(List<ManualEntry> entries, boolean zip64Eocd) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<ManualCentralPlan> central = new ArrayList<>();
        for (ManualEntry entry : entries) {
            byte[] nameBytes = entry.name.getBytes(StandardCharsets.UTF_8);
            byte[] raw = entry.method == 0 ? entry.data : rawDeflate(entry.data, 6);
            long crc = crc32(entry.data);
            long compressedSize = raw.length;
            long uncompressedSize = entry.data.length;
            long localOffset = out.size();
            int flags = 0x0800 | (entry.dataDescriptor ? 0x0008 : 0x0000);
            writeU32(out, 0x04034b50L);
            writeU16(out, 20);
            writeU16(out, flags);
            writeU16(out, entry.method);
            writeU16(out, entry.dosTime);
            writeU16(out, entry.dosDate);
            writeU32(out, entry.dataDescriptor ? 0L : crc);
            writeU32(out, entry.dataDescriptor ? 0L : compressedSize);
            writeU32(out, entry.dataDescriptor ? 0L : uncompressedSize);
            writeU16(out, nameBytes.length);
            writeU16(out, entry.lfhExtra.length);
            out.write(nameBytes);
            out.write(entry.lfhExtra);
            out.write(raw);
            if (entry.dataDescriptor) {
                writeU32(out, 0x08074b50L);
                writeU32(out, crc);
                writeU32(out, compressedSize);
                writeU32(out, uncompressedSize);
            }
            central.add(new ManualCentralPlan(nameBytes, flags, entry.method, entry.dosTime, entry.dosDate,
                    crc, compressedSize, uncompressedSize, localOffset, entry.cenExtra, entry.zip64Central));
        }

        long centralOffset = out.size();
        for (ManualCentralPlan plan : central) {
            byte[] centralExtra = plan.zip64Central
                    ? buildTestZip64Extra(plan.uncompressedSize, plan.compressedSize, plan.localOffset)
                    : plan.centralExtra;
            boolean sentinel = plan.zip64Central;
            writeU32(out, 0x02014b50L);
            writeU16(out, 20);
            writeU16(out, sentinel ? 45 : 20);
            writeU16(out, plan.flags);
            writeU16(out, plan.method);
            writeU16(out, plan.dosTime);
            writeU16(out, plan.dosDate);
            writeU32(out, plan.crc);
            writeU32(out, sentinel ? 0xFFFFFFFFL : plan.compressedSize);
            writeU32(out, sentinel ? 0xFFFFFFFFL : plan.uncompressedSize);
            writeU16(out, plan.nameBytes.length);
            writeU16(out, centralExtra.length);
            writeU16(out, 0);
            writeU16(out, 0);
            writeU16(out, 0);
            writeU32(out, 0L);
            writeU32(out, sentinel ? 0xFFFFFFFFL : plan.localOffset);
            out.write(plan.nameBytes);
            out.write(centralExtra);
        }
        long centralSize = out.size() - centralOffset;

        if (zip64Eocd) {
            long zip64EocdOffset = out.size();
            writeU32(out, 0x06064b50L);
            writeU64(out, 44L);
            writeU16(out, 45);
            writeU16(out, 45);
            writeU32(out, 0L);
            writeU32(out, 0L);
            writeU64(out, central.size());
            writeU64(out, central.size());
            writeU64(out, centralSize);
            writeU64(out, centralOffset);

            writeU32(out, 0x07064b50L);
            writeU32(out, 0L);
            writeU64(out, zip64EocdOffset);
            writeU32(out, 1L);

            writeU32(out, 0x06054b50L);
            writeU16(out, 0);
            writeU16(out, 0);
            writeU16(out, 0xFFFF);
            writeU16(out, 0xFFFF);
            writeU32(out, 0xFFFFFFFFL);
            writeU32(out, 0xFFFFFFFFL);
            writeU16(out, 0);
        } else {
            writeU32(out, 0x06054b50L);
            writeU16(out, 0);
            writeU16(out, 0);
            writeU16(out, central.size());
            writeU16(out, central.size());
            writeU32(out, centralSize);
            writeU32(out, centralOffset);
            writeU16(out, 0);
        }
        return out.toByteArray();
    }

    private static byte[] buildTestZip64Extra(long uncompressedSize, long compressedSize, long localOffset) {
        ByteArrayOutputStream extra = new ByteArrayOutputStream();
        writeU16(extra, 0x0001);
        writeU16(extra, 24);
        writeU64(extra, uncompressedSize);
        writeU64(extra, compressedSize);
        writeU64(extra, localOffset);
        return extra.toByteArray();
    }

    private static void writeU16(ByteArrayOutputStream out, int value) {
        out.write(value & 0xFF);
        out.write((value >>> 8) & 0xFF);
    }

    private static void writeU32(ByteArrayOutputStream out, long value) {
        writeU16(out, (int) (value & 0xFFFFL));
        writeU16(out, (int) ((value >>> 16) & 0xFFFFL));
    }

    private static void writeU64(ByteArrayOutputStream out, long value) {
        writeU32(out, value);
        writeU32(out, value >>> 32);
    }
}
