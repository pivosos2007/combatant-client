/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

import combatant.client.util.logging.DebugLog;
import net.fabricmc.loader.api.FabricLoader;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

/**
 * Bounded, checksummed, content-addressed store for compiled backend shader artifacts.
 * Entries are only trusted after magic, schema, key digest, length and payload digest checks.
 * Corrupt or stale entries are deleted by readers and fall back to normal compilation.
 */
public final class PersistentShaderCache {
    private static final int MAGIC = 0x43435331;
    private static final int SCHEMA_VERSION = 1;
    private static final int DIGEST_BYTES = 32;
    private static final int HEADER_BYTES = 4 + 4 + DIGEST_BYTES + 4 + DIGEST_BYTES;
    private static final int MAX_PAYLOAD_BYTES = 256 * 1024 * 1024;
    private static final Object IO_LOCK = new Object();
    private static final HexFormat HEX = HexFormat.of();
    private static final AtomicLong HITS = new AtomicLong();
    private static final AtomicLong MISSES = new AtomicLong();
    private static final AtomicLong WRITES = new AtomicLong();
    private static final AtomicLong REJECTS = new AtomicLong();
    private static final AtomicLong BYTES_READ = new AtomicLong();
    private static final AtomicLong BYTES_WRITTEN = new AtomicLong();
    private static volatile Path configuredRoot;

    private PersistentShaderCache() {
    }

    public record Stats(long hits, long misses, long writes, long rejects, long bytesRead, long bytesWritten) {
        public long accesses() {
            return hits + misses;
        }
    }

    /**
     * Returns the configured cache directory. Tests and tooling may set the
     * {@code combatant.shaderCacheDir} system property or call {@link #setRootForTests(Path)}.
     */
    public static @Nullable Path root() {
        Path configured = configuredRoot;
        if (configured != null) return configured;
        String override = System.getProperty("combatant.shaderCacheDir");
        if (override != null && !override.isBlank()) {
            try {
                return Path.of(override).toAbsolutePath().normalize();
            } catch (RuntimeException failure) {
                return null;
            }
        }
        try {
            return FabricLoader.getInstance().getConfigDir().resolve("combatant").resolve("shader-cache");
        } catch (Throwable unavailable) {
            return null;
        }
    }

    /** Test isolation hook; pass null to restore the platform cache directory. */
    public static void setRootForTests(@Nullable Path root) {
        configuredRoot = root == null ? null : root.toAbsolutePath().normalize();
    }

    public static Stats stats() {
        return new Stats(HITS.get(), MISSES.get(), WRITES.get(), REJECTS.get(),
                BYTES_READ.get(), BYTES_WRITTEN.get());
    }

    public static void resetStats() {
        HITS.set(0L);
        MISSES.set(0L);
        WRITES.set(0L);
        REJECTS.set(0L);
        BYTES_READ.set(0L);
        BYTES_WRITTEN.set(0L);
    }

    /** Reads and validates an entry; missing or corrupt entries return null. */
    public static byte @Nullable [] read(String namespace, String key) {
        Path base = root();
        if (base == null) {
            MISSES.incrementAndGet();
            return null;
        }
        byte[] keyDigest = sha256Bytes((key == null ? "" : key).getBytes(StandardCharsets.UTF_8));
        String keyHex = HEX.formatHex(keyDigest);
        Path file = entryPath(base, namespace, keyHex);
        if (file == null) {
            MISSES.incrementAndGet();
            return null;
        }
        try {
            byte[] data;
            synchronized (IO_LOCK) {
                if (!Files.isRegularFile(file)) {
                    MISSES.incrementAndGet();
                    return null;
                }
                long fileSize = Files.size(file);
                if (fileSize < HEADER_BYTES || fileSize > HEADER_BYTES + MAX_PAYLOAD_BYTES) {
                    reject(base, file, namespace, "invalid size " + fileSize);
                    MISSES.incrementAndGet();
                    return null;
                }
                data = Files.readAllBytes(file);
            }
            ByteBuffer buffer = ByteBuffer.wrap(data);
            int magic = buffer.getInt();
            int version = buffer.getInt();
            byte[] storedKey = new byte[DIGEST_BYTES];
            buffer.get(storedKey);
            int length = buffer.getInt();
            byte[] storedPayloadDigest = new byte[DIGEST_BYTES];
            buffer.get(storedPayloadDigest);
            if (magic != MAGIC || version != SCHEMA_VERSION || length <= 0
                    || length != data.length - HEADER_BYTES
                    || !MessageDigest.isEqual(storedKey, keyDigest)) {
                reject(base, file, namespace, "header mismatch");
                MISSES.incrementAndGet();
                return null;
            }
            byte[] payload = Arrays.copyOfRange(data, HEADER_BYTES, data.length);
            if (!MessageDigest.isEqual(storedPayloadDigest, sha256Bytes(payload))) {
                reject(base, file, namespace, "payload checksum mismatch");
                MISSES.incrementAndGet();
                return null;
            }
            HITS.incrementAndGet();
            BYTES_READ.addAndGet(payload.length);
            return payload;
        } catch (IOException | RuntimeException failure) {
            reject(base, file, namespace, failure.getClass().getSimpleName());
            MISSES.incrementAndGet();
            return null;
        }
    }

    /**
     * Writes an entry atomically and keeps the namespace under {@code maxNamespaceBytes}
     * when positive. A failed write is non-fatal for rendering.
     */
    public static boolean write(String namespace, String key, byte[] payload, long maxNamespaceBytes) {
        if (payload == null || payload.length == 0 || payload.length > MAX_PAYLOAD_BYTES) return false;
        Path base = root();
        if (base == null) return false;
        byte[] keyDigest = sha256Bytes((key == null ? "" : key).getBytes(StandardCharsets.UTF_8));
        String keyHex = HEX.formatHex(keyDigest);
        Path target = entryPath(base, namespace, keyHex);
        if (target == null) return false;
        byte[] digest = sha256Bytes(payload);
        ByteBuffer entry = ByteBuffer.allocate(HEADER_BYTES + payload.length);
        entry.putInt(MAGIC).putInt(SCHEMA_VERSION).put(keyDigest)
                .putInt(payload.length).put(digest).put(payload);
        synchronized (IO_LOCK) {
            Path temporary = null;
            try {
                Files.createDirectories(target.getParent());
                temporary = Files.createTempFile(target.getParent(), keyHex + "-", ".tmp");
                Files.write(temporary, entry.array());
                try {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING,
                            StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
                }
                temporary = null;
                WRITES.incrementAndGet();
                BYTES_WRITTEN.addAndGet(payload.length);
                if (maxNamespaceBytes > 0L) pruneNamespace(target.getParent(), maxNamespaceBytes);
                return true;
            } catch (IOException | RuntimeException failure) {
                DebugLog.warnOnce("shader-cache.write." + namespace,
                        "[ShaderCache] Could not store %s entry: %s", namespace, failure.getMessage());
                return false;
            } finally {
                if (temporary != null) {
                    try {
                        Files.deleteIfExists(temporary);
                    } catch (IOException ignored) {
                    }
                }
            }
        }
    }

    public static boolean write(String namespace, String key, byte[] payload) {
        return write(namespace, key, payload, 0L);
    }

    public static void delete(String namespace, String key) {
        Path base = root();
        if (base == null) return;
        String keyHex = sha256Hex((key == null ? "" : key).getBytes(StandardCharsets.UTF_8));
        Path file = entryPath(base, namespace, keyHex);
        if (file == null) return;
        synchronized (IO_LOCK) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
            }
        }
    }

    public static void deleteNamespace(String namespace) {
        Path base = root();
        Path dir = namespaceDir(base, namespace);
        if (dir == null || !Files.isDirectory(dir)) return;
        synchronized (IO_LOCK) {
            try (Stream<Path> files = Files.list(dir)) {
                files.filter(Files::isRegularFile).forEach(file -> {
                    try {
                        Files.deleteIfExists(file);
                    } catch (IOException ignored) {
                    }
                });
            } catch (IOException ignored) {
            }
        }
    }

    public static String sha256Hex(String value) {
        return sha256Hex(sha256Bytes(value.getBytes(StandardCharsets.UTF_8)));
    }

    public static String sha256Hex(byte[] bytes) {
        return HEX.formatHex(sha256Bytes(bytes));
    }

    public static byte[] sha256Bytes(byte[] bytes) {
        MessageDigest digest = newSha256();
        return digest.digest(bytes);
    }

    public static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    private static void pruneNamespace(Path directory, long maxBytes) {
        List<Path> entries = new ArrayList<>();
        long total = 0L;
        try (Stream<Path> files = Files.list(directory)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                String name = file.getFileName().toString();
                if (!name.endsWith(".bin")) continue;
                entries.add(file);
                total += Math.max(0L, Files.size(file));
            }
            if (total <= maxBytes) return;
            entries.sort(Comparator.comparing((Path path) -> {
                try {
                    return Files.getLastModifiedTime(path);
                } catch (IOException failure) {
                    return FileTime.fromMillis(0L);
                }
            }).thenComparing(path -> path.getFileName().toString()));
            for (int i = 0; i < entries.size(); i++) {
                if (total <= maxBytes * 3L / 4L || entries.size() - i <= 1) break;
                Path file = entries.get(i);
                long size = Math.max(0L, Files.size(file));
                if (Files.deleteIfExists(file)) {
                    total -= size;
                }
            }
        } catch (IOException | RuntimeException failure) {
            DebugLog.warnOnce("shader-cache.prune." + directory.getFileName(),
                    "[ShaderCache] Could not prune cache directory: %s", failure.getMessage());
        }
    }

    private static void reject(Path base, Path file, String namespace, String reason) {
        REJECTS.incrementAndGet();
        synchronized (IO_LOCK) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
            }
        }
        DebugLog.warnOnce("shader-cache.reject." + namespace + "." + file.getFileName(),
                "[ShaderCache] Rejected %s entry (%s)", namespace, reason);
    }

    private static @Nullable Path namespaceDir(@Nullable Path base, String namespace) {
        if (base == null || namespace == null || namespace.isBlank()
                || !namespace.matches("[a-z0-9-]+")) {
            return null;
        }
        return base.resolve(namespace);
    }

    private static @Nullable Path entryPath(Path base, String namespace, String keyHex) {
        Path directory = namespaceDir(base, namespace);
        if (directory == null || keyHex == null || !keyHex.matches("[0-9a-f]{64}")) return null;
        return directory.resolve(keyHex + ".bin");
    }

    /** Deterministic, delimiter-safe SHA-256 key builder for heterogeneous cache inputs. */
    public static final class KeyBuilder {
        private final MessageDigest digest = newSha256();

        public KeyBuilder add(String tag, String value) {
            tag(tag);
            bytes(value == null ? new byte[0] : value.getBytes(StandardCharsets.UTF_8));
            return this;
        }

        public KeyBuilder addInt(String tag, int value) {
            tag(tag);
            digest.update(ByteBuffer.allocate(4).putInt(value).array());
            return this;
        }

        public KeyBuilder addLong(String tag, long value) {
            tag(tag);
            digest.update(ByteBuffer.allocate(8).putLong(value).array());
            return this;
        }

        public KeyBuilder addBoolean(String tag, boolean value) {
            return addInt(tag, value ? 1 : 0);
        }

        public KeyBuilder addBytes(String tag, byte[] value) {
            tag(tag);
            byte[] bytes = value == null ? new byte[0] : value;
            digest.update(ByteBuffer.allocate(4).putInt(bytes.length).array());
            digest.update(bytes);
            return this;
        }

        public KeyBuilder addBuffer(String tag, ByteBuffer value) {
            if (value == null) return addBytes(tag, null);
            ByteBuffer copy = value.duplicate();
            byte[] bytes = new byte[copy.remaining()];
            copy.get(bytes);
            return addBytes(tag, bytes);
        }

        public String build() {
            return HEX.formatHex(digest.digest());
        }

        private void tag(String tag) {
            byte[] bytes = (tag == null ? "" : tag).getBytes(StandardCharsets.UTF_8);
            digest.update(ByteBuffer.allocate(4).putInt(bytes.length).array());
            digest.update(bytes);
        }

        private void bytes(byte[] value) {
            digest.update(ByteBuffer.allocate(4).putInt(value.length).array());
            digest.update(value);
        }
    }

}
