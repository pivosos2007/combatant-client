package combatant.build;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.jar.JarInputStream;
import java.util.jar.Manifest;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Zero-dependency pure-Java JAR packer used by the Combatant build logic.
 *
 * <p>The class provides two operations:
 * <ul>
 *   <li>{@link #recompressJarParallel(File, File, int)} rewrites a finished JAR so that
 *       non-empty file entries are raw-deflated at the requested level using parallel workers,
 *       a persistent content-addressed on-disk cache for large entries, and a streaming raw
 *       PKZIP writer that keeps heap usage bounded.</li>
 *   <li>{@link #repackReleaseJarRaw(File, File, Set, Map, Map, int)} builds a release JAR by
 *       raw-copying retained entries straight from the input central directory/local headers
 *       without decompressing or re-compressing them.</li>
 * </ul>
 */
public final class FastJarPacker {

    /** Entries smaller than this many uncompressed bytes are compressed in parallel memory batches. */
    public static final int LARGE_ENTRY_THRESHOLD = 64 * 1024;

    private static final String MANIFEST_NAME = "META-INF/MANIFEST.MF";
    private static final int MAX_SMALL_BATCH_ENTRIES = 256;
    private static final int MAX_SMALL_BATCH_BYTES = 4 * 1024 * 1024;
    private static final int STREAM_BUFFER_SIZE = 256 * 1024;
    private static final AtomicLong TEMP_SEQUENCE = new AtomicLong();
    private static final int COPY_BUFFER_SIZE = 256 * 1024;

    private static final int LOCAL_HEADER_SIGNATURE = 0x04034b50;
    private static final int CENTRAL_HEADER_SIGNATURE = 0x02014b50;
    private static final int EOCD_SIGNATURE = 0x06054b50;
    private static final int ZIP64_EOCD_SIGNATURE = 0x06064b50;
    private static final int ZIP64_LOCATOR_SIGNATURE = 0x07064b50;
    private static final int ZIP64_EXTRA_ID = 0x0001;
    private static final int FLAG_UTF8 = 0x0800;
    private static final int UTF8_FLAG_MASK = 0x0800;
    private static final long U32_MAX = 0xFFFFFFFFL;
    private static final int U16_MAX = 0xFFFF;
    private static final byte[] EMPTY_BYTES = new byte[0];

    private FastJarPacker() {
    }

    /**
     * Summary of a {@link #recompressJarParallel(File, File, int)} run.
     */
    public record RecompressStats(
            int totalEntries,
            int fileEntries,
            int smallEntries,
            int largeEntries,
            int largeCacheHits,
            int largeCacheMisses,
            long uncompressedBytes,
            long compressedBytes,
            long elapsedMillis) {
    }

    /**
     * Recompresses a JAR archive in place using raw level-{@code compressionLevel} deflate.
     *
     * <p>Entries keep their original order except that {@code META-INF/MANIFEST.MF}, when present,
     * is forced to be the first entry. Directory entries and zero-byte files are stored uncompressed.
     * Non-empty entries smaller than {@link #LARGE_ENTRY_THRESHOLD} are compressed in parallel
     * batches in memory. Large entries are streamed in fixed 256 KiB buffers, hashed with SHA-256
     * plus CRC-32, and cached as {@code v1-L<level>-<size>-<sha256>.raw} raw deflate streams under
     * {@code cacheDir}. Cache hits stream the cached raw deflate payload directly into the output.
     *
     * <p>The finished archive is written to {@code <jar>.fastpack.tmp}, verified with
     * {@link ZipFile} and {@link JarInputStream}, and then atomically moved over {@code jarFile}.
     */
    public static RecompressStats recompressJarParallel(File jarFile, File cacheDir, int compressionLevel) throws IOException {
        Objects.requireNonNull(jarFile, "jarFile");
        Objects.requireNonNull(cacheDir, "cacheDir");
        requireValidCompressionLevel(compressionLevel);

        long startNanos = System.nanoTime();
        Path target = jarFile.toPath().toAbsolutePath().normalize();
        if (!Files.isRegularFile(target)) {
            throw new IOException("JAR archive does not exist: " + target);
        }
        Path cacheRoot = cacheDir.toPath().toAbsolutePath().normalize();
        Files.createDirectories(cacheRoot);
        Path tempJar = target.resolveSibling(target.getFileName().toString() + ".fastpack.tmp");
        Files.deleteIfExists(tempJar);

        int cores = Math.max(1, Runtime.getRuntime().availableProcessors());
        int workerThreads = Math.max(2, cores);
        int largeDeflateConcurrency = Math.max(1, Math.min(4, cores));
        ExecutorService pool = Executors.newFixedThreadPool(workerThreads, new PackerThreadFactory());
        ConcurrentLinkedQueue<Deflater> smallDeflaters = new ConcurrentLinkedQueue<>();
        ThreadLocal<Deflater> smallDeflaterLocal = ThreadLocal.withInitial(() -> {
            Deflater deflater = new Deflater(compressionLevel, true);
            smallDeflaters.add(deflater);
            return deflater;
        });
        Semaphore largeDeflatePermits = new Semaphore(largeDeflateConcurrency);

        int totalEntries = 0;
        int fileEntries = 0;
        int smallEntries = 0;
        int largeEntries = 0;
        int cacheHits = 0;
        int cacheMisses = 0;
        long uncompressedBytes = 0L;
        long compressedBytes = 0L;
        List<RawZipWriter.CentralRecord> expectedRecords = List.of();
        boolean moved = false;
        try {
            try (ZipFile zip = new ZipFile(target.toFile())) {
                List<ZipEntry> ordered = orderEntriesWithManifestFirst(zip);
                totalEntries = ordered.size();

                List<LargeEntryState> largeStates = new ArrayList<>();
                IdentityHashMap<ZipEntry, LargeEntryState> largeByEntry = new IdentityHashMap<>();
                for (ZipEntry entry : ordered) {
                    if (entry.isDirectory()) {
                        continue;
                    }
                    fileEntries++;
                    long size = entry.getSize();
                    if (size == 0L) {
                        continue;
                    }
                    if (size > 0L && size < LARGE_ENTRY_THRESHOLD) {
                        smallEntries++;
                    } else {
                        LargeEntryState state = new LargeEntryState(entry);
                        largeStates.add(state);
                        largeByEntry.put(entry, state);
                    }
                }
                largeEntries = largeStates.size();

                // Hash and CRC all large entries in parallel. Every entry is streamed once in
                // 256 KiB chunks so even 100+ MiB native libraries never enter the heap whole.
                if (!largeStates.isEmpty()) {
                    List<Callable<LargeHashed>> hashTasks = new ArrayList<>(largeStates.size());
                    for (LargeEntryState state : largeStates) {
                        hashTasks.add(() -> hashLargeEntry(zip, state.entry, compressionLevel, cacheRoot));
                    }
                    List<Future<LargeHashed>> hashFutures = invokeAll(pool, hashTasks);
                    for (int i = 0; i < largeStates.size(); i++) {
                        LargeHashed hashed = await(hashFutures.get(i));
                        LargeEntryState state = largeStates.get(i);
                        state.crc = hashed.crc();
                        state.uncompressedSize = hashed.uncompressedSize();
                        state.cachePath = hashed.cachePath();
                        state.cacheHit = hashed.cacheHit();
                        if (state.cacheHit) {
                            cacheHits++;
                        } else {
                            cacheMisses++;
                        }
                    }

                    // Deflate cache misses with bounded concurrency, deduplicated by cache path
                    // and ordered largest-first to minimize tail latency.
                    Map<Path, LargeEntryState> uniqueMisses = new LinkedHashMap<>();
                    for (LargeEntryState state : largeStates) {
                        if (!state.cacheHit) {
                            uniqueMisses.putIfAbsent(state.cachePath, state);
                        }
                    }
                    if (!uniqueMisses.isEmpty()) {
                        List<LargeEntryState> missOrder = new ArrayList<>(uniqueMisses.values());
                        missOrder.sort((a, b) -> Long.compare(b.uncompressedSize, a.uncompressedSize));
                        List<Callable<Long>> deflateTasks = new ArrayList<>(missOrder.size());
                        for (LargeEntryState state : missOrder) {
                            deflateTasks.add(() -> compressLargeEntryToCache(zip, state, compressionLevel, cacheRoot, largeDeflatePermits));
                        }
                        List<Future<Long>> deflateFutures = invokeAll(pool, deflateTasks);
                        for (Future<Long> future : deflateFutures) {
                            await(future);
                        }
                    }
                }

                RawZipWriter writer = new RawZipWriter(tempJar);
                try {
                    List<ZipEntry> pendingSmall = new ArrayList<>();
                    long pendingSmallBytes = 0L;
                    for (ZipEntry entry : ordered) {
                        if (!entry.isDirectory()) {
                            long size = entry.getSize();
                            if (size > 0L && size < LARGE_ENTRY_THRESHOLD) {
                                pendingSmall.add(entry);
                                pendingSmallBytes += size;
                                if (pendingSmall.size() >= MAX_SMALL_BATCH_ENTRIES || pendingSmallBytes >= MAX_SMALL_BATCH_BYTES) {
                                    SmallBatchTotals batch = writeSmallBatch(writer, pendingSmall, zip, pool, smallDeflaterLocal);
                                    uncompressedBytes += batch.uncompressedBytes();
                                    compressedBytes += batch.compressedBytes();
                                    pendingSmall = new ArrayList<>();
                                    pendingSmallBytes = 0L;
                                }
                                continue;
                            }
                        }
                        if (!pendingSmall.isEmpty()) {
                            SmallBatchTotals batch = writeSmallBatch(writer, pendingSmall, zip, pool, smallDeflaterLocal);
                            uncompressedBytes += batch.uncompressedBytes();
                            compressedBytes += batch.compressedBytes();
                            pendingSmall = new ArrayList<>();
                            pendingSmallBytes = 0L;
                        }
                        if (entry.isDirectory()) {
                            writer.putStoredDirectory(entry.getName(), entry.getTime());
                        } else if (entry.getSize() == 0L) {
                            writer.putStoredEmptyFile(entry.getName(), entry.getTime());
                        } else {
                            LargeEntryState state = largeByEntry.get(entry);
                            long compressedSize = resolveCachedPayloadForWrite(state, zip, compressionLevel, cacheRoot);
                            writer.putDeflatedFromPath(entry.getName(), entry.getTime(), state.crc, state.uncompressedSize, compressedSize, state.cachePath);
                            uncompressedBytes += state.uncompressedSize;
                            compressedBytes += compressedSize;
                        }
                    }
                    if (!pendingSmall.isEmpty()) {
                        SmallBatchTotals batch = writeSmallBatch(writer, pendingSmall, zip, pool, smallDeflaterLocal);
                        uncompressedBytes += batch.uncompressedBytes();
                        compressedBytes += batch.compressedBytes();
                    }
                    writer.finish();
                } finally {
                    writer.close();
                }
                expectedRecords = writer.records();
            }

            // The input ZipFile is now closed; validate the temp archive before replacing the target.
            validateWrittenJar(tempJar, expectedRecords, fileEntries);
            moveReplace(tempJar, target);
            moved = true;
        } finally {
            pool.shutdownNow();
            for (Deflater deflater : smallDeflaters) {
                try {
                    deflater.end();
                } catch (Throwable ignored) {
                    // Best-effort native memory cleanup.
                }
            }
            if (!moved) {
                try {
                    Files.deleteIfExists(tempJar);
                } catch (IOException ignored) {
                    // Preserve the original failure.
                }
            }
        }

        long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000L;
        return new RecompressStats(totalEntries, fileEntries, smallEntries, largeEntries,
                cacheHits, cacheMisses, uncompressedBytes, compressedBytes, elapsedMillis);
    }

    /**
     * Builds a release JAR by copying retained entries raw (without inflating or re-deflating)
     * from {@code inputJar} into {@code outputTempJar}.
     *
     * <p>Input directories are skipped. Retained entries are written in deterministic order:
     * {@code META-INF/MANIFEST.MF} first (when present), then lexicographical
     * {@link String#compareTo(String)} order. Entries named in {@code dropEntries} are excluded.
     * Entries whose names appear in {@code replaceEntries} are deflated from the supplied bytes
     * in their sorted position; entries in {@code extraEntries} are deflated from the supplied
     * bytes and appended after the retained entries in lexicographical order. Replacements whose
     * names do not exist in {@code inputJar} are appended in the same deterministic section.
     * All output entry timestamps are normalized to {@code 0L} (the DOS 1980-01-01 epoch), matching
     * the release distribution script.
     *
     * @return the number of file entries written to {@code outputTempJar}
     */
    public static int repackReleaseJarRaw(
            File inputJar,
            File outputTempJar,
            Set<String> dropEntries,
            Map<String, byte[]> replaceEntries,
            Map<String, byte[]> extraEntries,
            int compressionLevel) throws IOException {
        Objects.requireNonNull(inputJar, "inputJar");
        Objects.requireNonNull(outputTempJar, "outputTempJar");
        requireValidCompressionLevel(compressionLevel);

        Set<String> drops = dropEntries == null ? Collections.emptySet() : dropEntries;
        Map<String, byte[]> replacements = replaceEntries == null ? Collections.emptyMap() : replaceEntries;
        Map<String, byte[]> extras = extraEntries == null ? Collections.emptyMap() : extraEntries;

        Path inputPath = inputJar.toPath().toAbsolutePath().normalize();
        Path outputPath = outputTempJar.toPath().toAbsolutePath().normalize();
        if (!Files.isRegularFile(inputPath)) {
            throw new IOException("Input JAR does not exist: " + inputPath);
        }
        if (inputPath.equals(outputPath)) {
            throw new IllegalArgumentException("Output temp JAR must differ from input JAR: " + outputPath);
        }
        Path outputParent = outputPath.getParent();
        if (outputParent != null) {
            Files.createDirectories(outputParent);
        }
        Files.deleteIfExists(outputPath);

        int includedFiles;
        boolean success = false;
        try {
            try (ZipFile zip = new ZipFile(inputPath.toFile());
                 FileChannel channel = FileChannel.open(inputPath, StandardOpenOption.READ)) {
                long inputSize = channel.size();
                List<RawCentralEntry> rawEntries = readCentralDirectory(channel, inputSize, inputPath);
                crossCheckWithZipFile(rawEntries, zip, inputPath);
                List<OutputPlan> plans = buildReleasePlan(rawEntries, drops, replacements, extras);

                byte[] localHeader = new byte[30];
                RawZipWriter writer = new RawZipWriter(outputPath);
                int count = 0;
                try {
                    for (OutputPlan plan : plans) {
                        if (plan.raw() != null) {
                            RawCentralEntry raw = plan.raw();
                            if (raw.method() == 0 && raw.compressedSize() != raw.uncompressedSize()) {
                                throw new IOException("Stored entry size mismatch for " + raw.name() + " in " + inputPath);
                            }
                            long localHeaderOffset = raw.localHeaderOffset();
                            if (localHeaderOffset < 0L || localHeaderOffset > inputSize - localHeader.length) {
                                throw new IOException("Local file header offset out of bounds for " + raw.name() + " in " + inputPath);
                            }
                            readFullyAt(channel, localHeader, 0, localHeader.length, localHeaderOffset);
                            if (u32(localHeader, 0) != LOCAL_HEADER_SIGNATURE) {
                                throw new IOException("Invalid local file header signature for " + raw.name()
                                        + " at offset " + localHeaderOffset + " in " + inputPath);
                            }
                            int localNameLength = u16(localHeader, 26);
                            int localExtraLength = u16(localHeader, 28);
                            long dataStart = localHeaderOffset + 30L + localNameLength + localExtraLength;
                            if (dataStart < localHeaderOffset || dataStart > inputSize
                                    || raw.compressedSize() > inputSize - dataStart) {
                                throw new IOException("Local entry payload out of bounds for " + raw.name() + " in " + inputPath);
                            }
                            writer.putRawFromChannel(raw.name(), 0L, raw.method(), raw.crc(),
                                    raw.compressedSize(), raw.uncompressedSize(), channel, dataStart);
                        } else {
                            byte[] bytes = plan.bytes();
                            if (bytes.length == 0) {
                                writer.putStoredEmptyFile(plan.name(), 0L);
                            } else {
                                SmallResult compressed = deflateBytes(bytes, compressionLevel, plan.name());
                                writer.putDeflatedBytes(plan.name(), 0L, compressed.crc(),
                                        compressed.uncompressedSize(), compressed.compressedBytes());
                            }
                        }
                        count++;
                    }
                    writer.finish();
                } finally {
                    writer.close();
                }
                includedFiles = count;
            }
            success = true;
        } finally {
            if (!success) {
                try {
                    Files.deleteIfExists(outputPath);
                } catch (IOException ignored) {
                    // Preserve the original failure.
                }
            }
        }
        return includedFiles;
    }

    // ---------------------------------------------------------------------
    // Recompress helpers
    // ---------------------------------------------------------------------

    private static final class LargeEntryState {
        final ZipEntry entry;
        long crc;
        long uncompressedSize;
        Path cachePath;
        boolean cacheHit;

        LargeEntryState(ZipEntry entry) {
            this.entry = entry;
        }
    }

    private record LargeHashed(long crc, long uncompressedSize, Path cachePath, boolean cacheHit) {
    }

    private record SmallResult(long crc, int uncompressedSize, byte[] compressedBytes) {
    }

    private record SmallBatchTotals(long uncompressedBytes, long compressedBytes) {
    }

    private static List<ZipEntry> listZipEntries(ZipFile zip) {
        List<ZipEntry> entries = new ArrayList<>();
        Enumeration<? extends ZipEntry> enumeration = zip.entries();
        while (enumeration.hasMoreElements()) {
            entries.add(enumeration.nextElement());
        }
        return entries;
    }

    private static List<ZipEntry> orderEntriesWithManifestFirst(ZipFile zip) throws IOException {
        List<ZipEntry> entries = listZipEntries(zip);
        int manifestIndex = -1;
        for (int i = 0; i < entries.size(); i++) {
            ZipEntry entry = entries.get(i);
            if (!entry.isDirectory() && MANIFEST_NAME.equals(entry.getName())) {
                manifestIndex = i;
                break;
            }
        }
        if (manifestIndex < 0) {
            throw new IOException("JAR archive is missing " + MANIFEST_NAME + ": " + zip.getName());
        }
        if (manifestIndex != 0) {
            ZipEntry manifest = entries.remove(manifestIndex);
            entries.add(0, manifest);
        }
        return entries;
    }

    private static LargeHashed hashLargeEntry(ZipFile zip, ZipEntry entry, int compressionLevel, Path cacheRoot) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
        CRC32 crc32 = new CRC32();
        byte[] buffer = new byte[STREAM_BUFFER_SIZE];
        long total = 0L;
        try (InputStream in = zip.getInputStream(entry)) {
            int read;
            while ((read = in.read(buffer)) >= 0) {
                if (read == 0) {
                    continue;
                }
                digest.update(buffer, 0, read);
                crc32.update(buffer, 0, read);
                total += read;
            }
        }
        long declaredSize = entry.getSize();
        if (declaredSize >= 0L && total != declaredSize) {
            throw new IOException("Size mismatch while reading entry " + entry.getName()
                    + ": header=" + declaredSize + ", actual=" + total);
        }
        long crc = crc32.getValue();
        long declaredCrc = entry.getCrc();
        if (declaredCrc >= 0L && declaredCrc != crc) {
            throw new IOException("CRC mismatch while reading entry " + entry.getName()
                    + ": header=" + declaredCrc + ", actual=" + crc);
        }
        String sha256Hex = HexFormat.of().formatHex(digest.digest());
        String cacheName = "v1-L" + compressionLevel + "-" + total + "-" + sha256Hex + ".raw";
        Path cachePath = cacheRoot.resolve(cacheName);
        boolean cacheHit = false;
        try {
            if (Files.isRegularFile(cachePath)) {
                long cachedSize = Files.size(cachePath);
                if (cachedSize > 0L) {
                    cacheHit = verifyCachedDeflatePayload(cachePath, total, crc);
                }
                if (!cacheHit) {
                    Files.deleteIfExists(cachePath);
                }
            }
        } catch (IOException ignored) {
            cacheHit = false;
            try {
                Files.deleteIfExists(cachePath);
            } catch (IOException ignoredDelete) {
                // Will be replaced on cache miss.
            }
        }
        return new LargeHashed(crc, total, cachePath, cacheHit);
    }

    private static long compressLargeEntryToCache(
            ZipFile zip, LargeEntryState state, int level, Path cacheRoot, Semaphore permits) throws IOException {
        acquirePermit(permits);
        try {
            return deflateEntryToCache(zip, state, level, cacheRoot);
        } finally {
            permits.release();
        }
    }

    private static long deflateEntryToCache(ZipFile zip, LargeEntryState state, int level, Path cacheRoot) throws IOException {
        String tempName = state.cachePath.getFileName().toString() + ".tmp."
                + ProcessHandle.current().pid() + "." + TEMP_SEQUENCE.incrementAndGet();
        Path tempPath = state.cachePath.resolveSibling(tempName);
        Files.createDirectories(cacheRoot);
        Files.deleteIfExists(tempPath);

        Deflater deflater = new Deflater(level, true);
        CRC32 crc32 = new CRC32();
        long totalIn = 0L;
        long totalOut = 0L;
        try {
            byte[] inBuffer = new byte[STREAM_BUFFER_SIZE];
            byte[] outBuffer = new byte[STREAM_BUFFER_SIZE];
            try (InputStream in = zip.getInputStream(state.entry);
                 OutputStream out = new BufferedOutputStream(Files.newOutputStream(tempPath,
                         StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE), STREAM_BUFFER_SIZE)) {
                int read;
                while ((read = in.read(inBuffer)) >= 0) {
                    if (read == 0) {
                        continue;
                    }
                    crc32.update(inBuffer, 0, read);
                    totalIn += read;
                    deflater.setInput(inBuffer, 0, read);
                    while (!deflater.needsInput()) {
                        int produced = deflater.deflate(outBuffer, 0, outBuffer.length, Deflater.NO_FLUSH);
                        if (produced > 0) {
                            out.write(outBuffer, 0, produced);
                            totalOut += produced;
                        } else if (deflater.needsInput()) {
                            break;
                        } else {
                            throw new IOException("Deflater failed to make progress for entry " + state.entry.getName());
                        }
                    }
                }
                deflater.finish();
                while (!deflater.finished()) {
                    int produced = deflater.deflate(outBuffer, 0, outBuffer.length, Deflater.NO_FLUSH);
                    if (produced > 0) {
                        out.write(outBuffer, 0, produced);
                        totalOut += produced;
                    } else if (!deflater.finished()) {
                        throw new IOException("Deflater failed to finish entry " + state.entry.getName());
                    }
                }
                out.flush();
            }
            if (totalIn != state.uncompressedSize) {
                throw new IOException("Size mismatch while recompressing entry " + state.entry.getName()
                        + ": expected=" + state.uncompressedSize + ", actual=" + totalIn);
            }
            if (crc32.getValue() != state.crc) {
                throw new IOException("CRC mismatch while recompressing entry " + state.entry.getName()
                        + ": expected=" + state.crc + ", actual=" + crc32.getValue());
            }
            if (totalOut <= 0L) {
                throw new IOException("Deflater produced an empty payload for entry " + state.entry.getName());
            }
            moveReplace(tempPath, state.cachePath);
            return totalOut;
        } finally {
            deflater.end();
            try {
                Files.deleteIfExists(tempPath);
            } catch (IOException ignored) {
                // Already moved on success, or best-effort cleanup on failure.
            }
        }
    }

    private static long resolveCachedPayloadForWrite(
            LargeEntryState state, ZipFile zip, int level, Path cacheRoot) throws IOException {
        try {
            if (Files.isRegularFile(state.cachePath)) {
                long size = Files.size(state.cachePath);
                if (size > 0L && verifyCachedDeflatePayload(state.cachePath, state.uncompressedSize, state.crc)) {
                    return size;
                }
            }
        } catch (IOException ignored) {
            // Fall through and recompute the cache entry.
        }
        try {
            Files.deleteIfExists(state.cachePath);
        } catch (IOException ignored) {
            // A subsequent atomic replace will report a persistent problem.
        }
        long compressedSize = deflateEntryToCache(zip, state, level, cacheRoot);
        if (compressedSize <= 0L) {
            throw new IOException("Cached compressed payload is empty for entry " + state.entry.getName());
        }
        return compressedSize;
    }

    private static boolean verifyCachedDeflatePayload(Path cachePath, long expectedSize, long expectedCrc) {
        Inflater inflater = new Inflater(true);
        CRC32 crc32 = new CRC32();
        byte[] inBuffer = new byte[STREAM_BUFFER_SIZE];
        byte[] outBuffer = new byte[STREAM_BUFFER_SIZE];
        long totalOut = 0L;
        try (InputStream in = new BufferedInputStream(Files.newInputStream(cachePath), STREAM_BUFFER_SIZE)) {
            int read;
            while ((read = in.read(inBuffer)) >= 0) {
                if (read == 0) {
                    continue;
                }
                if (inflater.finished()) {
                    return false;
                }
                inflater.setInput(inBuffer, 0, read);
                while (!inflater.needsInput() && !inflater.finished()) {
                    int produced = inflater.inflate(outBuffer);
                    if (produced > 0) {
                        totalOut += produced;
                        if (totalOut > expectedSize) {
                            return false;
                        }
                        crc32.update(outBuffer, 0, produced);
                    } else if (inflater.needsDictionary() || (!inflater.finished() && !inflater.needsInput())) {
                        return false;
                    }
                }
                if (inflater.finished() && inflater.getRemaining() > 0) {
                    return false;
                }
            }
            while (!inflater.finished()) {
                int produced = inflater.inflate(outBuffer);
                if (produced > 0) {
                    totalOut += produced;
                    if (totalOut > expectedSize) {
                        return false;
                    }
                    crc32.update(outBuffer, 0, produced);
                } else {
                    return false;
                }
            }
            return inflater.getRemaining() == 0
                    && totalOut == expectedSize
                    && crc32.getValue() == expectedCrc;
        } catch (IOException | DataFormatException e) {
            return false;
        } finally {
            inflater.end();
        }
    }

    private static SmallBatchTotals writeSmallBatch(
            RawZipWriter writer,
            List<ZipEntry> batch,
            ZipFile zip,
            ExecutorService pool,
            ThreadLocal<Deflater> deflaterLocal) throws IOException {
        List<ZipEntry> snapshot = new ArrayList<>(batch);
        List<Callable<SmallResult>> tasks = new ArrayList<>(snapshot.size());
        for (ZipEntry entry : snapshot) {
            tasks.add(() -> compressSmallEntry(zip, entry, deflaterLocal));
        }
        List<Future<SmallResult>> futures = invokeAll(pool, tasks);
        long uncompressed = 0L;
        long compressed = 0L;
        for (int i = 0; i < snapshot.size(); i++) {
            SmallResult result = await(futures.get(i));
            ZipEntry entry = snapshot.get(i);
            writer.putDeflatedBytes(entry.getName(), entry.getTime(), result.crc(),
                    result.uncompressedSize(), result.compressedBytes());
            uncompressed += result.uncompressedSize();
            compressed += result.compressedBytes().length;
        }
        return new SmallBatchTotals(uncompressed, compressed);
    }

    private static SmallResult compressSmallEntry(ZipFile zip, ZipEntry entry, ThreadLocal<Deflater> deflaterLocal) throws IOException {
        long declaredSizeLong = entry.getSize();
        if (declaredSizeLong < 0L || declaredSizeLong > Integer.MAX_VALUE - 16) {
            throw new IOException("Unexpected small entry size for " + entry.getName() + ": " + declaredSizeLong);
        }
        int declaredSize = (int) declaredSizeLong;
        byte[] data = readEntryBytes(zip, entry, declaredSize);
        CRC32 crc32 = new CRC32();
        crc32.update(data);
        long crc = crc32.getValue();
        long declaredCrc = entry.getCrc();
        if (declaredCrc >= 0L && declaredCrc != crc) {
            throw new IOException("CRC mismatch while reading entry " + entry.getName()
                    + ": header=" + declaredCrc + ", actual=" + crc);
        }
        Deflater deflater = deflaterLocal.get();
        deflater.reset();
        deflater.setInput(data);
        deflater.finish();
        ByteArrayOutputStream compressed = new ByteArrayOutputStream(Math.min(declaredSize, 8192) + 32);
        byte[] outBuffer = new byte[8192];
        while (!deflater.finished()) {
            int produced = deflater.deflate(outBuffer, 0, outBuffer.length);
            if (produced > 0) {
                compressed.write(outBuffer, 0, produced);
            } else if (!deflater.finished()) {
                throw new IOException("Deflater failed to make progress for entry " + entry.getName());
            }
        }
        return new SmallResult(crc, declaredSize, compressed.toByteArray());
    }

    private static byte[] readEntryBytes(ZipFile zip, ZipEntry entry, int expectedSize) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(expectedSize + 16);
        byte[] buffer = new byte[8192];
        long total = 0L;
        try (InputStream in = zip.getInputStream(entry)) {
            int read;
            while ((read = in.read(buffer)) >= 0) {
                if (read == 0) {
                    continue;
                }
                total += read;
                if (total > expectedSize) {
                    throw new IOException("Entry " + entry.getName() + " is larger than its declared size " + expectedSize);
                }
                out.write(buffer, 0, read);
            }
        }
        if (total != expectedSize) {
            throw new IOException("Entry " + entry.getName() + " size mismatch: expected=" + expectedSize + ", actual=" + total);
        }
        return out.toByteArray();
    }

    private static SmallResult deflateBytes(byte[] data, int level, String name) throws IOException {
        CRC32 crc32 = new CRC32();
        crc32.update(data);
        Deflater deflater = new Deflater(level, true);
        try {
            deflater.setInput(data);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(data.length, 8192) + 32);
            byte[] buffer = new byte[16 * 1024];
            while (!deflater.finished()) {
                int produced = deflater.deflate(buffer, 0, buffer.length);
                if (produced > 0) {
                    out.write(buffer, 0, produced);
                } else if (!deflater.finished()) {
                    throw new IOException("Deflater failed to make progress for entry " + name);
                }
            }
            return new SmallResult(crc32.getValue(), data.length, out.toByteArray());
        } finally {
            deflater.end();
        }
    }

    private static void validateWrittenJar(
            Path jarPath, List<RawZipWriter.CentralRecord> expected, int expectedFileCount) throws IOException {
        if (Files.size(jarPath) <= 0L) {
            throw new IOException("Packed JAR is empty: " + jarPath);
        }
        if (expected.isEmpty()) {
            throw new IOException("Packed JAR has no entries: " + jarPath);
        }
        if (!MANIFEST_NAME.equals(expected.get(0).name())) {
            throw new IOException("Packed JAR does not start with " + MANIFEST_NAME + ": " + jarPath);
        }
        try (ZipFile zip = new ZipFile(jarPath.toFile())) {
            List<ZipEntry> actual = listZipEntries(zip);
            if (actual.size() != expected.size()) {
                throw new IOException("Packed JAR entry count mismatch: expected=" + expected.size() + ", actual=" + actual.size());
            }
            if (actual.isEmpty() || !MANIFEST_NAME.equals(actual.get(0).getName())) {
                throw new IOException("Packed JAR first entry is not " + MANIFEST_NAME + ": " + jarPath);
            }
            int fileCount = 0;
            for (int i = 0; i < expected.size(); i++) {
                RawZipWriter.CentralRecord exp = expected.get(i);
                ZipEntry act = actual.get(i);
                if (!exp.name().equals(act.getName())) {
                    throw new IOException("Packed JAR entry order mismatch at index " + i
                            + ": expected=" + exp.name() + ", actual=" + act.getName());
                }
                if (exp.directory() != act.isDirectory()) {
                    throw new IOException("Packed JAR directory flag mismatch for " + exp.name());
                }
                if (exp.method() != act.getMethod()) {
                    throw new IOException("Packed JAR method mismatch for " + exp.name());
                }
                if (exp.crc() != act.getCrc()) {
                    throw new IOException("Packed JAR CRC mismatch for " + exp.name());
                }
                if (exp.compressedSize() != act.getCompressedSize()) {
                    throw new IOException("Packed JAR compressed size mismatch for " + exp.name());
                }
                if (exp.uncompressedSize() != act.getSize()) {
                    throw new IOException("Packed JAR uncompressed size mismatch for " + exp.name());
                }
                if (!exp.directory()) {
                    fileCount++;
                    if (i == 0 && exp.uncompressedSize() <= 0L) {
                        throw new IOException("Packed JAR manifest is empty: " + jarPath);
                    }
                }
            }
            if (fileCount != expectedFileCount) {
                throw new IOException("Packed JAR file entry count mismatch: expected=" + expectedFileCount + ", actual=" + fileCount);
            }
        }
        try (JarInputStream jis = new JarInputStream(new BufferedInputStream(Files.newInputStream(jarPath), 64 * 1024))) {
            Manifest manifest = jis.getManifest();
            if (manifest == null) {
                throw new IOException("Packed JAR manifest is not readable via JarInputStream: " + jarPath);
            }
        }
    }

    // ---------------------------------------------------------------------
    // Release repack helpers
    // ---------------------------------------------------------------------

    private record RawCentralEntry(
            String name,
            int flags,
            int method,
            int dosTime,
            int dosDate,
            long crc,
            long compressedSize,
            long uncompressedSize,
            long localHeaderOffset) {
    }

    private record OutputPlan(String name, RawCentralEntry raw, byte[] bytes) {
    }

    private static List<RawCentralEntry> readCentralDirectory(FileChannel channel, long fileSize, Path path) throws IOException {
        if (fileSize < 22L) {
            throw new IOException("Not a ZIP archive (file too small): " + path);
        }
        int tailLength = (int) Math.min(fileSize, 22L + 0xFFFFL);
        byte[] tail = new byte[tailLength];
        long tailStart = fileSize - tailLength;
        readFullyAt(channel, tail, 0, tailLength, tailStart);
        int eocdRelative = -1;
        for (int i = tailLength - 22; i >= 0; i--) {
            if (u32(tail, i) == EOCD_SIGNATURE) {
                int commentLength = u16(tail, i + 20);
                if (i + 22 + commentLength == tailLength) {
                    eocdRelative = i;
                    break;
                }
            }
        }
        if (eocdRelative < 0) {
            throw new IOException("ZIP end of central directory record not found: " + path);
        }
        long eocdPosition = tailStart + eocdRelative;
        int diskNumber = u16(tail, eocdRelative + 4);
        int centralDirectoryDisk = u16(tail, eocdRelative + 6);
        int entriesOnDisk16 = u16(tail, eocdRelative + 8);
        int totalEntries16 = u16(tail, eocdRelative + 10);
        long centralDirectorySize = u32(tail, eocdRelative + 12);
        long centralDirectoryOffset = u32(tail, eocdRelative + 16);

        boolean zip64Sentinels = entriesOnDisk16 == U16_MAX || totalEntries16 == U16_MAX
                || centralDirectorySize == U32_MAX || centralDirectoryOffset == U32_MAX;
        boolean zip64Parsed = false;
        long zip64TotalEntriesLocal = 0L;
        if (eocdPosition >= 20L) {
            byte[] locator = new byte[20];
            readFullyAt(channel, locator, 0, locator.length, eocdPosition - 20L);
            if (u32(locator, 0) == ZIP64_LOCATOR_SIGNATURE) {
                int zip64Disk = (int) u32(locator, 4);
                long zip64EocdOffset = u64(locator, 8);
                long totalDisks = u32(locator, 16);
                if (zip64Disk != 0 || totalDisks != 1L) {
                    throw new IOException("Multi-disk ZIP archives are not supported: " + path);
                }
                if (zip64EocdOffset < 0L || zip64EocdOffset > fileSize - 56L) {
                    throw new IOException("ZIP64 end of central directory offset out of bounds: " + path);
                }
                byte[] zip64 = new byte[56];
                readFullyAt(channel, zip64, 0, zip64.length, zip64EocdOffset);
                if (u32(zip64, 0) != ZIP64_EOCD_SIGNATURE) {
                    throw new IOException("Invalid ZIP64 end of central directory signature: " + path);
                }
                long recordSize = u64(zip64, 4);
                if (recordSize < 44L) {
                    throw new IOException("Invalid ZIP64 end of central directory record size: " + recordSize);
                }
                int zip64DiskNumber = (int) u32(zip64, 16);
                int zip64CentralDisk = (int) u32(zip64, 20);
                if (zip64DiskNumber != 0 || zip64CentralDisk != 0) {
                    throw new IOException("Multi-disk ZIP archives are not supported: " + path);
                }
                long entriesOnDisk64 = u64(zip64, 24);
                long totalEntries64 = u64(zip64, 32);
                if (entriesOnDisk64 != totalEntries64) {
                    throw new IOException("Multi-disk ZIP archives are not supported: " + path);
                }
                long centralDirectorySize64 = u64(zip64, 40);
                long centralDirectoryOffset64 = u64(zip64, 48);
                if (totalEntries64 < 0L || centralDirectorySize64 < 0L || centralDirectoryOffset64 < 0L) {
                    throw new IOException("Invalid ZIP64 central directory values: " + path);
                }
                centralDirectorySize = centralDirectorySize64;
                centralDirectoryOffset = centralDirectoryOffset64;
                zip64Parsed = true;
                diskNumber = 0;
                centralDirectoryDisk = 0;
                zip64TotalEntriesLocal = totalEntries64;
            }
        }
        if (!zip64Parsed) {
            if (zip64Sentinels) {
                throw new IOException("ZIP64 locator is missing for ZIP64 central directory: " + path);
            }
            zip64TotalEntriesLocal = totalEntries16;
        }
        if (diskNumber != 0 || centralDirectoryDisk != 0) {
            throw new IOException("Multi-disk ZIP archives are not supported: " + path);
        }
        if (centralDirectoryOffset < 0L || centralDirectorySize < 0L
                || centralDirectoryOffset > fileSize
                || centralDirectorySize > fileSize - centralDirectoryOffset) {
            throw new IOException("Central directory bounds are invalid: " + path);
        }
        if (centralDirectorySize > Integer.MAX_VALUE - 8L) {
            throw new IOException("Central directory is too large: " + centralDirectorySize);
        }
        long totalEntries = zip64TotalEntriesLocal;
        if (totalEntries < 0L) {
            throw new IOException("Invalid central directory entry count: " + totalEntries);
        }
        byte[] centralDirectory = new byte[(int) centralDirectorySize];
        readFullyAt(channel, centralDirectory, 0, centralDirectory.length, centralDirectoryOffset);

        List<RawCentralEntry> entries = new ArrayList<>((int) Math.min(totalEntries, 100_000L));
        int position = 0;
        for (long index = 0L; index < totalEntries; index++) {
            if (position + 46 > centralDirectory.length) {
                throw new IOException("Truncated central directory at entry " + index + ": " + path);
            }
            if (u32(centralDirectory, position) != CENTRAL_HEADER_SIGNATURE) {
                throw new IOException("Invalid central directory header signature at entry " + index + ": " + path);
            }
            int flags = u16(centralDirectory, position + 8);
            int method = u16(centralDirectory, position + 10);
            int dosTime = u16(centralDirectory, position + 12);
            int dosDate = u16(centralDirectory, position + 14);
            long crc = u32(centralDirectory, position + 16);
            long compressedSize = u32(centralDirectory, position + 20);
            long uncompressedSize = u32(centralDirectory, position + 24);
            int nameLength = u16(centralDirectory, position + 28);
            int extraLength = u16(centralDirectory, position + 30);
            int commentLength = u16(centralDirectory, position + 32);
            int diskStart = u16(centralDirectory, position + 34);
            long localHeaderOffset = u32(centralDirectory, position + 42);
            int headerEnd = position + 46 + nameLength + extraLength + commentLength;
            if (headerEnd > centralDirectory.length || headerEnd < position) {
                throw new IOException("Malformed central directory entry length at index " + index + ": " + path);
            }
            int nameStart = position + 46;
            byte[] nameBytes = new byte[nameLength];
            System.arraycopy(centralDirectory, nameStart, nameBytes, 0, nameLength);
            String name = decodeEntryName(nameBytes, (flags & UTF8_FLAG_MASK) != 0);
            long actualDiskStart = diskStart;
            int extraPosition = nameStart + nameLength;
            int extraEnd = extraPosition + extraLength;
            while (extraPosition + 4 <= extraEnd) {
                int headerId = u16(centralDirectory, extraPosition);
                int dataSize = u16(centralDirectory, extraPosition + 2);
                int dataStart = extraPosition + 4;
                if (dataStart + dataSize > extraEnd) {
                    throw new IOException("Malformed extra field in central directory entry " + name + ": " + path);
                }
                if (headerId == ZIP64_EXTRA_ID) {
                    int q = dataStart;
                    int qEnd = dataStart + dataSize;
                    if (uncompressedSize == U32_MAX) {
                        if (q + 8 > qEnd) {
                            throw new IOException("Truncated ZIP64 extra field for entry " + name + ": " + path);
                        }
                        uncompressedSize = u64(centralDirectory, q);
                        q += 8;
                    }
                    if (compressedSize == U32_MAX) {
                        if (q + 8 > qEnd) {
                            throw new IOException("Truncated ZIP64 extra field for entry " + name + ": " + path);
                        }
                        compressedSize = u64(centralDirectory, q);
                        q += 8;
                    }
                    if (localHeaderOffset == U32_MAX) {
                        if (q + 8 > qEnd) {
                            throw new IOException("Truncated ZIP64 extra field for entry " + name + ": " + path);
                        }
                        localHeaderOffset = u64(centralDirectory, q);
                        q += 8;
                    }
                    if (diskStart == U16_MAX) {
                        if (q + 4 > qEnd) {
                            throw new IOException("Truncated ZIP64 extra field for entry " + name + ": " + path);
                        }
                        actualDiskStart = u32(centralDirectory, q);
                    }
                }
                extraPosition = dataStart + dataSize;
            }
            if (actualDiskStart != 0L) {
                throw new IOException("Multi-disk ZIP archives are not supported (entry " + name + "): " + path);
            }
            if (method != 0 && method != 8) {
                throw new IOException("Unsupported compression method " + method + " for entry " + name + ": " + path);
            }
            if (compressedSize < 0L || uncompressedSize < 0L || localHeaderOffset < 0L) {
                throw new IOException("Invalid ZIP64 size or offset for entry " + name + ": " + path);
            }
            entries.add(new RawCentralEntry(name, flags, method, dosTime, dosDate, crc,
                    compressedSize, uncompressedSize, localHeaderOffset));
            position = headerEnd;
        }
        return entries;
    }


    private static void crossCheckWithZipFile(List<RawCentralEntry> rawEntries, ZipFile zip, Path path) throws IOException {
        List<ZipEntry> zipEntries = listZipEntries(zip);
        if (zipEntries.size() != rawEntries.size()) {
            throw new IOException("Central directory entry count mismatch for " + path
                    + ": parsed=" + rawEntries.size() + ", ZipFile=" + zipEntries.size());
        }
        for (int i = 0; i < rawEntries.size(); i++) {
            RawCentralEntry raw = rawEntries.get(i);
            ZipEntry ze = zipEntries.get(i);
            if (!raw.name().equals(ze.getName())
                    || raw.method() != ze.getMethod()
                    || raw.crc() != ze.getCrc()
                    || raw.compressedSize() != ze.getCompressedSize()
                    || raw.uncompressedSize() != ze.getSize()) {
                throw new IOException("Central directory metadata mismatch for entry " + raw.name() + " in " + path);
            }
        }
    }

    private static List<OutputPlan> buildReleasePlan(
            List<RawCentralEntry> rawEntries,
            Set<String> drops,
            Map<String, byte[]> replacements,
            Map<String, byte[]> extras) {
        List<RawCentralEntry> inputFiles = new ArrayList<>();
        Set<String> inputFileNames = new HashSet<>();
        for (RawCentralEntry raw : rawEntries) {
            if (raw.name().endsWith("/")) {
                continue;
            }
            inputFiles.add(raw);
            inputFileNames.add(raw.name());
        }
        inputFiles.sort((a, b) -> compareReleaseNames(a.name(), b.name()));

        List<OutputPlan> plans = new ArrayList<>(inputFiles.size() + extras.size() + replacements.size());
        for (RawCentralEntry raw : inputFiles) {
            String name = raw.name();
            if (drops.contains(name)) {
                continue;
            }
            if (extras.containsKey(name)) {
                // Written in the appended section below; suppressing the old copy avoids duplicates.
                continue;
            }
            if (replacements.containsKey(name)) {
                plans.add(new OutputPlan(name, null, requirePayload(replacements.get(name), name)));
            } else {
                plans.add(new OutputPlan(name, raw, null));
            }
        }

        TreeMap<String, byte[]> appended = new TreeMap<>();
        for (Map.Entry<String, byte[]> replacement : replacements.entrySet()) {
            String name = Objects.requireNonNull(replacement.getKey(), "replaceEntries contains a null key");
            if (!inputFileNames.contains(name)) {
                appended.put(name, requirePayload(replacement.getValue(), name));
            }
        }
        for (Map.Entry<String, byte[]> extra : extras.entrySet()) {
            String name = Objects.requireNonNull(extra.getKey(), "extraEntries contains a null key");
            appended.put(name, requirePayload(extra.getValue(), name));
        }
        for (Map.Entry<String, byte[]> entry : appended.entrySet()) {
            plans.add(new OutputPlan(entry.getKey(), null, entry.getValue()));
        }
        return plans;
    }

    private static byte[] requirePayload(byte[] bytes, String name) {
        if (bytes == null) {
            throw new IllegalArgumentException("Entry payload must not be null: " + name);
        }
        return bytes;
    }

    private static int compareReleaseNames(String a, String b) {
        if (MANIFEST_NAME.equals(a)) {
            return MANIFEST_NAME.equals(b) ? 0 : -1;
        }
        if (MANIFEST_NAME.equals(b)) {
            return 1;
        }
        return a.compareTo(b);
    }

    private static String decodeEntryName(byte[] bytes, boolean utf8Flag) throws IOException {
        if (bytes.length == 0) {
            return "";
        }
        java.nio.charset.CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            return decoder.decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            if (utf8Flag) {
                throw new IOException("Invalid UTF-8 ZIP entry name", e);
            }
            return new String(bytes, StandardCharsets.ISO_8859_1);
        }
    }

    // ---------------------------------------------------------------------
    // Raw PKZIP writer
    // ---------------------------------------------------------------------

    private static final class RawZipWriter implements java.io.Closeable {
        private static final int MAX_NAME_BYTES = 0xFFFF;

        private final CountingOutputStream out;
        private final byte[] transferBuffer = new byte[COPY_BUFFER_SIZE];
        private final List<CentralRecord> records = new ArrayList<>();
        private boolean finished;
        private boolean closed;

        record CentralRecord(
                String name,
                boolean directory,
                int method,
                long crc,
                long compressedSize,
                long uncompressedSize,
                long localOffset,
                int dosTime,
                int dosDate) {
        }

        RawZipWriter(Path path) throws IOException {
            Path parent = path.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            OutputStream raw = Files.newOutputStream(path,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            this.out = new CountingOutputStream(new BufferedOutputStream(raw, 1 << 20));
        }

        List<CentralRecord> records() {
            return List.copyOf(records);
        }

        void putStoredDirectory(String name, long timeMillis) throws IOException {
            if (!name.endsWith("/")) {
                throw new IllegalArgumentException("Directory entry name must end with '/': " + name);
            }
            beginEntry(name, timeMillis, 0, 0L, 0L, 0L);
        }

        void putStoredEmptyFile(String name, long timeMillis) throws IOException {
            requireFileEntryName(name);
            beginEntry(name, timeMillis, 0, 0L, 0L, 0L);
        }

        void putDeflatedBytes(String name, long timeMillis, long crc, long uncompressedSize, byte[] compressedBytes) throws IOException {
            requireFileEntryName(name);
            if (compressedBytes == null || compressedBytes.length == 0) {
                throw new IllegalArgumentException("Compressed payload must not be empty for entry " + name);
            }
            beginEntry(name, timeMillis, 8, crc, compressedBytes.length, uncompressedSize);
            out.write(compressedBytes);
        }

        void putDeflatedFromPath(
                String name, long timeMillis, long crc, long uncompressedSize, long compressedSize, Path payloadPath) throws IOException {
            requireFileEntryName(name);
            if (compressedSize <= 0L) {
                throw new IOException("Cached compressed payload is empty for entry " + name + ": " + payloadPath);
            }
            long actualSize = Files.size(payloadPath);
            if (actualSize != compressedSize) {
                throw new IOException("Cached compressed payload size changed for entry " + name
                        + ": expected=" + compressedSize + ", actual=" + actualSize);
            }
            beginEntry(name, timeMillis, 8, crc, compressedSize, uncompressedSize);
            copyPath(payloadPath, compressedSize);
        }

        void putRawFromChannel(
                String name,
                long timeMillis,
                int method,
                long crc,
                long compressedSize,
                long uncompressedSize,
                FileChannel source,
                long sourceOffset) throws IOException {
            requireFileEntryName(name);
            if (method != 0 && method != 8) {
                throw new IOException("Unsupported compression method " + method + " for entry " + name);
            }
            if (method == 0 && compressedSize != uncompressedSize) {
                throw new IOException("Stored entry size mismatch for " + name
                        + ": compressed=" + compressedSize + ", uncompressed=" + uncompressedSize);
            }
            if (compressedSize < 0L || uncompressedSize < 0L) {
                throw new IOException("Negative entry size for " + name);
            }
            beginEntry(name, timeMillis, method, crc, compressedSize, uncompressedSize);
            copyChannel(source, sourceOffset, compressedSize, name);
        }

        private static void requireFileEntryName(String name) {
            if (name.endsWith("/")) {
                throw new IllegalArgumentException("File entry name must not end with '/': " + name);
            }
        }

        private void beginEntry(
                String name, long timeMillis, int method, long crc, long compressedSize, long uncompressedSize) throws IOException {
            byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
            if (nameBytes.length > MAX_NAME_BYTES) {
                throw new IllegalArgumentException("ZIP entry name is too long (" + nameBytes.length + " UTF-8 bytes)");
            }
            if (method != 0 && method != 8) {
                throw new IllegalArgumentException("Unsupported ZIP compression method " + method + " for entry " + name);
            }
            long localOffset = out.count;
            boolean sizesUseZip64 = uncompressedSize >= U32_MAX || compressedSize >= U32_MAX;
            boolean offsetUsesZip64 = localOffset >= U32_MAX;
            int versionNeeded = (sizesUseZip64 || offsetUsesZip64) ? 45 : 20;
            int[] dos = dosDateTime(timeMillis);
            byte[] extra = sizesUseZip64
                    ? buildZip64Extra(true, uncompressedSize, compressedSize, false, 0L)
                    : EMPTY_BYTES;

            byte[] header = new byte[30 + nameBytes.length + extra.length];
            putIntLE(header, 0, LOCAL_HEADER_SIGNATURE);
            putShortLE(header, 4, versionNeeded);
            putShortLE(header, 6, FLAG_UTF8);
            putShortLE(header, 8, method);
            putShortLE(header, 10, dos[0]);
            putShortLE(header, 12, dos[1]);
            putIntLE(header, 14, crc);
            putIntLE(header, 18, sizesUseZip64 ? U32_MAX : compressedSize);
            putIntLE(header, 22, sizesUseZip64 ? U32_MAX : uncompressedSize);
            putShortLE(header, 26, nameBytes.length);
            putShortLE(header, 28, extra.length);
            System.arraycopy(nameBytes, 0, header, 30, nameBytes.length);
            if (extra.length > 0) {
                System.arraycopy(extra, 0, header, 30 + nameBytes.length, extra.length);
            }
            out.write(header);
            records.add(new CentralRecord(name, name.endsWith("/"), method, crc,
                    compressedSize, uncompressedSize, localOffset, dos[0], dos[1]));
        }

        private void copyPath(Path payloadPath, long expectedSize) throws IOException {
            byte[] buffer = transferBuffer;
            long remaining = expectedSize;
            try (InputStream in = Files.newInputStream(payloadPath)) {
                while (remaining > 0L) {
                    int chunk = (int) Math.min(remaining, buffer.length);
                    int read = in.read(buffer, 0, chunk);
                    if (read < 0) {
                        throw new EOFException("Cached compressed payload was truncated: " + payloadPath);
                    }
                    if (read == 0) {
                        continue;
                    }
                    out.write(buffer, 0, read);
                    remaining -= read;
                }
            }
        }

        private void copyChannel(FileChannel source, long sourceOffset, long length, String name) throws IOException {
            byte[] buffer = transferBuffer;
            long position = sourceOffset;
            long remaining = length;
            int zeroReads = 0;
            while (remaining > 0L) {
                int chunk = (int) Math.min(remaining, buffer.length);
                ByteBuffer byteBuffer = ByteBuffer.wrap(buffer, 0, chunk);
                int read = source.read(byteBuffer, position);
                if (read < 0) {
                    throw new EOFException("Unexpected end of input ZIP payload for entry " + name);
                }
                if (read == 0) {
                    if (++zeroReads > 64) {
                        throw new IOException("Unable to make progress copying entry " + name);
                    }
                    continue;
                }
                zeroReads = 0;
                out.write(buffer, 0, read);
                position += read;
                remaining -= read;
            }
        }

        void finish() throws IOException {
            if (finished) {
                return;
            }
            if (closed) {
                throw new IOException("ZIP writer is already closed");
            }
            long centralDirectoryOffset = out.count;
            for (CentralRecord record : records) {
                byte[] nameBytes = record.name().getBytes(StandardCharsets.UTF_8);
                boolean sizesUseZip64 = record.uncompressedSize() >= U32_MAX || record.compressedSize() >= U32_MAX;
                boolean offsetUsesZip64 = record.localOffset() >= U32_MAX;
                byte[] extra = (sizesUseZip64 || offsetUsesZip64)
                        ? buildZip64Extra(sizesUseZip64, record.uncompressedSize(), record.compressedSize(),
                                offsetUsesZip64, record.localOffset())
                        : EMPTY_BYTES;
                int versionNeeded = (sizesUseZip64 || offsetUsesZip64) ? 45 : 20;
                byte[] header = new byte[46];
                putIntLE(header, 0, CENTRAL_HEADER_SIGNATURE);
                putShortLE(header, 4, 20); // version made by: MS-DOS/FAT, 2.0 (matches JDK ZipOutputStream)
                putShortLE(header, 6, versionNeeded);
                putShortLE(header, 8, FLAG_UTF8);
                putShortLE(header, 10, record.method());
                putShortLE(header, 12, record.dosTime());
                putShortLE(header, 14, record.dosDate());
                putIntLE(header, 16, record.crc());
                putIntLE(header, 20, sizesUseZip64 ? U32_MAX : record.compressedSize());
                putIntLE(header, 24, sizesUseZip64 ? U32_MAX : record.uncompressedSize());
                putShortLE(header, 28, nameBytes.length);
                putShortLE(header, 30, extra.length);
                putShortLE(header, 32, 0); // file comment length
                putShortLE(header, 34, 0); // disk number start
                putShortLE(header, 36, 0); // internal file attributes
                putIntLE(header, 38, 0L); // external file attributes (matches JDK ZipOutputStream)
                putIntLE(header, 42, offsetUsesZip64 ? U32_MAX : record.localOffset());
                out.write(header);
                out.write(nameBytes);
                if (extra.length > 0) {
                    out.write(extra);
                }
            }
            long centralDirectorySize = out.count - centralDirectoryOffset;
            long entryCount = records.size();
            boolean needZip64 = entryCount >= U16_MAX || centralDirectorySize >= U32_MAX || centralDirectoryOffset >= U32_MAX;
            if (needZip64) {
                long zip64EocdOffset = out.count;
                byte[] zip64 = new byte[56];
                putIntLE(zip64, 0, ZIP64_EOCD_SIGNATURE);
                putLongLE(zip64, 4, 44L);
                putShortLE(zip64, 12, 45); // version made by
                putShortLE(zip64, 14, 45); // version needed
                putIntLE(zip64, 16, 0L); // this disk number
                putIntLE(zip64, 20, 0L); // disk with central directory
                putLongLE(zip64, 24, entryCount);
                putLongLE(zip64, 32, entryCount);
                putLongLE(zip64, 40, centralDirectorySize);
                putLongLE(zip64, 48, centralDirectoryOffset);
                out.write(zip64);

                byte[] locator = new byte[20];
                putIntLE(locator, 0, ZIP64_LOCATOR_SIGNATURE);
                putIntLE(locator, 4, 0L);
                putLongLE(locator, 8, zip64EocdOffset);
                putIntLE(locator, 16, 1L);
                out.write(locator);
            }

            byte[] eocd = new byte[22];
            putIntLE(eocd, 0, EOCD_SIGNATURE);
            putShortLE(eocd, 4, 0);
            putShortLE(eocd, 6, 0);
            putShortLE(eocd, 8, needZip64 ? U16_MAX : (int) entryCount);
            putShortLE(eocd, 10, needZip64 ? U16_MAX : (int) entryCount);
            putIntLE(eocd, 12, needZip64 ? U32_MAX : centralDirectorySize);
            putIntLE(eocd, 16, needZip64 ? U32_MAX : centralDirectoryOffset);
            putShortLE(eocd, 20, 0);
            out.write(eocd);
            out.flush();
            out.close();
            closed = true;
            finished = true;
        }

        @Override
        public void close() throws IOException {
            if (closed) {
                return;
            }
            closed = true;
            out.close();
        }
    }

    private static byte[] buildZip64Extra(
            boolean includeSizes, long uncompressedSize, long compressedSize, boolean includeOffset, long localOffset) {
        int payloadSize = (includeSizes ? 16 : 0) + (includeOffset ? 8 : 0);
        byte[] extra = new byte[4 + payloadSize];
        putShortLE(extra, 0, ZIP64_EXTRA_ID);
        putShortLE(extra, 2, payloadSize);
        int p = 4;
        if (includeSizes) {
            putLongLE(extra, p, uncompressedSize);
            p += 8;
            putLongLE(extra, p, compressedSize);
            p += 8;
        }
        if (includeOffset) {
            putLongLE(extra, p, localOffset);
        }
        return extra;
    }

    private static final class CountingOutputStream extends FilterOutputStream {
        long count;

        CountingOutputStream(OutputStream out) {
            super(out);
        }

        @Override
        public void write(int b) throws IOException {
            out.write(b);
            count++;
        }

        @Override
        public void write(byte[] bytes, int offset, int length) throws IOException {
            out.write(bytes, offset, length);
            count += length;
        }
    }

    // ---------------------------------------------------------------------
    // Shared low-level helpers
    // ---------------------------------------------------------------------

    private static void requireValidCompressionLevel(int compressionLevel) {
        if (compressionLevel < 0 || compressionLevel > 9) {
            throw new IllegalArgumentException("Compression level must be between 0 and 9: " + compressionLevel);
        }
    }

    private static void acquirePermit(Semaphore permits) throws IOException {
        try {
            permits.acquire();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting to compress a large JAR entry", e);
        }
    }

    private static <T> List<Future<T>> invokeAll(ExecutorService pool, List<Callable<T>> tasks) throws IOException {
        try {
            return pool.invokeAll(tasks);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while packing JAR", e);
        }
    }

    private static <T> T await(Future<T> future) throws IOException {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while packing JAR", e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof IOException io) {
                throw io;
            }
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IOException("JAR packing task failed", cause);
        }
    }

    private static void moveReplace(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException atomicFailure) {
            try {
                Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException fallbackFailure) {
                fallbackFailure.addSuppressed(atomicFailure);
                throw fallbackFailure;
            }
        }
    }

    private static void readFullyAt(FileChannel channel, byte[] destination, int offset, int length, long position) throws IOException {
        if (length == 0) {
            return;
        }
        ByteBuffer buffer = ByteBuffer.wrap(destination, offset, length);
        long filePosition = position;
        int zeroReads = 0;
        while (buffer.hasRemaining()) {
            int read = channel.read(buffer, filePosition);
            if (read < 0) {
                throw new EOFException("Unexpected end of file while reading ZIP data at offset " + filePosition);
            }
            if (read == 0) {
                if (++zeroReads > 64) {
                    throw new IOException("Unable to make progress reading ZIP data at offset " + filePosition);
                }
                continue;
            }
            zeroReads = 0;
            filePosition += read;
        }
    }

    private static int[] dosDateTime(long timeMillis) {
        LocalDateTime dateTime;
        if (timeMillis < 0L) {
            dateTime = LocalDateTime.of(1980, 1, 1, 0, 0, 0);
        } else {
            dateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(timeMillis), ZoneId.systemDefault());
            if (dateTime.getYear() < 1980) {
                dateTime = LocalDateTime.of(1980, 1, 1, 0, 0, 0);
            } else if (dateTime.getYear() > 2107) {
                dateTime = LocalDateTime.of(2107, 12, 31, 23, 59, 58);
            }
        }
        int dosTime = (dateTime.getHour() << 11) | (dateTime.getMinute() << 5) | (dateTime.getSecond() >>> 1);
        int dosDate = ((dateTime.getYear() - 1980) << 9) | (dateTime.getMonthValue() << 5) | dateTime.getDayOfMonth();
        return new int[]{dosTime, dosDate};
    }

    private static int u16(byte[] source, int offset) {
        return (source[offset] & 0xff) | ((source[offset + 1] & 0xff) << 8);
    }

    private static long u32(byte[] source, int offset) {
        return (u16(source, offset) & 0xffffL) | ((u16(source, offset + 2) & 0xffffL) << 16);
    }

    private static long u64(byte[] source, int offset) {
        long low = u32(source, offset);
        long high = u32(source, offset + 4);
        return low | (high << 32);
    }

    private static void putShortLE(byte[] target, int offset, int value) {
        target[offset] = (byte) value;
        target[offset + 1] = (byte) (value >>> 8);
    }

    private static void putIntLE(byte[] target, int offset, long value) {
        target[offset] = (byte) value;
        target[offset + 1] = (byte) (value >>> 8);
        target[offset + 2] = (byte) (value >>> 16);
        target[offset + 3] = (byte) (value >>> 24);
    }

    private static void putLongLE(byte[] target, int offset, long value) {
        putIntLE(target, offset, value);
        putIntLE(target, offset + 4, value >>> 32);
    }

    private static final class PackerThreadFactory implements ThreadFactory {
        private final AtomicInteger sequence = new AtomicInteger();

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "fast-jar-packer-" + sequence.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }
    }
}
