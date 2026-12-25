/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

final class PersistentShaderCacheTest {
    @TempDir
    Path directory;

    @BeforeEach
    void configure() {
        PersistentShaderCache.setRootForTests(directory);
        PersistentShaderCache.resetStats();
    }

    @AfterEach
    void restore() {
        PersistentShaderCache.setRootForTests(null);
        PersistentShaderCache.resetStats();
    }

    @Test
    void roundTripsPayloadAndTracksStatsWithoutTouchingCallerArrays() {
        byte[] payload = "compiled-pipeline-binary".getBytes(StandardCharsets.UTF_8);
        assertTrue(PersistentShaderCache.write("gl-program", "shader-key", payload));
        payload[0] = 'X';

        byte[] read = PersistentShaderCache.read("gl-program", "shader-key");
        assertNotNull(read);
        assertEquals("compiled-pipeline-binary", new String(read, StandardCharsets.UTF_8));
        assertNull(PersistentShaderCache.read("gl-program", "missing"));

        var stats = PersistentShaderCache.stats();
        assertEquals(1, stats.hits());
        assertEquals(1, stats.misses());
        assertEquals(1, stats.writes());
        assertEquals(read.length, stats.bytesRead());
    }

    @Test
    void rejectsCorruptTruncatedAndWrongKeyEntriesAndDeletesThem() throws IOException {
        byte[] payload = "valid-shader-artifact".getBytes(StandardCharsets.UTF_8);
        assertTrue(PersistentShaderCache.write("gl-program", "first", payload));
        Path firstFile = onlyBinaryFile(directory.resolve("gl-program"));
        byte[] valid = Files.readAllBytes(firstFile);

        byte[] corrupted = valid.clone();
        corrupted[corrupted.length - 1] ^= 0x55;
        Files.write(firstFile, corrupted);
        assertNull(PersistentShaderCache.read("gl-program", "first"));
        assertFalse(Files.exists(firstFile), "corrupt payload must be deleted");

        assertTrue(PersistentShaderCache.write("gl-program", "second", payload));
        Path secondFile = onlyBinaryFile(directory.resolve("gl-program"));
        Files.write(secondFile, Arrays.copyOf(valid, 12));
        assertNull(PersistentShaderCache.read("gl-program", "second"));
        assertFalse(Files.exists(secondFile), "truncated header must be deleted");

        assertTrue(PersistentShaderCache.write("gl-program", "third", payload));
        assertNull(PersistentShaderCache.read("gl-program", "different-key"));
        assertTrue(Files.exists(onlyBinaryFile(directory.resolve("gl-program"))),
                "reading a missing key must not delete another entry");
        var stats = PersistentShaderCache.stats();
        assertTrue(stats.rejects() >= 2);
    }

    @Test
    void rejectsOversizedAndInvalidNamespaceEntries() {
        assertFalse(PersistentShaderCache.write("Bad Name", "key", new byte[4]));
        assertFalse(PersistentShaderCache.write("gl-program", "key", new byte[0]));
        assertFalse(PersistentShaderCache.write("gl-program", "key", null));
        assertNull(PersistentShaderCache.read("Bad Name", "key"));
        assertFalse(Files.exists(directory.resolve("Bad Name")));
    }

    @Test
    void overwritesAtomicallyAndPrunesTheOldestEntriesToTheQuota() {
        for (int i = 0; i < 5; i++) {
            byte[] payload = new byte[1024];
            Arrays.fill(payload, (byte) i);
            assertTrue(PersistentShaderCache.write("gl-program", "key-" + i, payload, 2500));
        }
        Path namespace = directory.resolve("gl-program");
        List<Path> files = binaryFiles(namespace);
        long total = files.stream().mapToLong(path -> {
            try {
                return Files.size(path);
            } catch (IOException failure) {
                throw new IllegalStateException(failure);
            }
        }).sum();
        assertTrue(total <= 2500, "namespace exceeded quota: " + total);
        assertTrue(files.size() <= 2, "old entries were not pruned");
        byte[] latest = PersistentShaderCache.read("gl-program", "key-4");
        assertNotNull(latest);
        assertEquals((byte) 4, latest[0]);
        assertNull(PersistentShaderCache.read("gl-program", "key-0"), "oldest entry should be evicted");
    }

    @Test
    void keyBuilderIsUnambiguousDeterministicAndSensitiveToEveryInput() {
        String first = new PersistentShaderCache.KeyBuilder()
                .add("a", "bc").addInt("b", 7).addBoolean("c", true).build();
        String same = new PersistentShaderCache.KeyBuilder()
                .add("a", "bc").addInt("b", 7).addBoolean("c", true).build();
        String boundary = new PersistentShaderCache.KeyBuilder()
                .add("a", "b").add("c", "7").addBoolean("d", true).build();
        String numeric = new PersistentShaderCache.KeyBuilder()
                .add("a", "bc").addInt("b", 8).addBoolean("c", true).build();
        assertEquals(first, same);
        assertNotEquals(first, boundary);
        assertNotEquals(first, numeric);
        assertEquals(64, first.length());
    }

    @Test
    void concurrentWritersAndReadersNeverObservePartialEntries() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        CountDownLatch start = new CountDownLatch(1);
        List<java.util.concurrent.Future<?>> futures = new ArrayList<>();
        for (int thread = 0; thread < 4; thread++) {
            int id = thread;
            futures.add(pool.submit(() -> {
                start.await();
                for (int i = 0; i < 20; i++) {
                    String key = "shared-" + (i % 3);
                    byte[] payload = ("thread-" + id + "-iteration-" + i).getBytes(StandardCharsets.UTF_8);
                    assertTrue(PersistentShaderCache.write("spirv", key, payload));
                    byte[] read = PersistentShaderCache.read("spirv", key);
                    if (read != null) {
                        String value = new String(read, StandardCharsets.UTF_8);
                        assertTrue(value.startsWith("thread-"), "partial or corrupt payload: " + value);
                    }
                }
                return null;
            }));
        }
        start.countDown();
        for (var future : futures) future.get(15, TimeUnit.SECONDS);
        pool.shutdownNow();
        long leftovers;
        try (Stream<Path> list = Files.list(directory.resolve("spirv"))) {
            leftovers = list.filter(path -> path.getFileName().toString().endsWith(".tmp")).count();
        }
        assertEquals(0, leftovers, "temporary files must not remain after atomic writes");
    }

    private static Path onlyBinaryFile(Path namespace) throws IOException {
        List<Path> files = binaryFiles(namespace);
        assertEquals(1, files.size());
        return files.getFirst();
    }

    private static List<Path> binaryFiles(Path namespace) {
        if (!Files.isDirectory(namespace)) return List.of();
        try (Stream<Path> stream = Files.list(namespace)) {
            return stream.filter(path -> path.getFileName().toString().endsWith(".bin")).toList();
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
