/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.map.storage;

import combatant.client.config.ConfigPaths;
import combatant.client.config.subsystem.MapStorageConfig;
import combatant.client.util.logging.DebugLog;
import combatant.client.runtime.time.MonotonicClock;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.HashSet;
import java.util.Set;

/**
 * Bounded asynchronous map-history backend. Render/client threads only enqueue immutable frames.
 * Compression, disk writes, index maintenance, lazy reads and retention run on one storage worker.
 */
public final class MapHistoryStore {
    private static final MapHistoryStore INSTANCE = new MapHistoryStore();
    private static final DateTimeFormatter DAY = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final int CAPACITY = 8192;
    private static final Duration SHUTDOWN_TIMEOUT = Duration.ofSeconds(15);

    private final MapStorageConfig config = MapStorageConfig.get();
    private final Path root = FabricLoader.getInstance().getGameDir()
            .resolve(ConfigPaths.root()).resolve("map_history").toAbsolutePath().normalize();
    private final ArrayBlockingQueue<Command> queue = new ArrayBlockingQueue<>(CAPACITY);
    private final Object admission = new Object();
    private final Set<CompletableFuture<?>> controls = new HashSet<>();
    private volatile boolean accepting = true;
    private final AtomicLong pendingWrites = new AtomicLong();
    private final AtomicLong failedWrites = new AtomicLong();
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicLong writtenRecords = new AtomicLong();
    private final AtomicLong writtenChunks = new AtomicLong();
    private Thread worker;

    // Worker-thread only.
    private final Map<ChunkKey, Buffer> buffers = new HashMap<>();
    private final Map<RecordKey, MapHistoryRecord> lastMaterial = new LinkedHashMap<>(16, 0.75f, true);
    private MapHistoryCatalog catalog;
    private long lastRetentionNanos;
    private long retryAtNanos;
    private boolean retryPending;

    private MapHistoryStore() { }

    private void startLocked() {
        if (worker != null) return;
        Thread candidate = new Thread(this::loop, "Combatant-Map-History");
        candidate.setDaemon(true);
        candidate.start();
        worker = candidate;
    }

    /** Accepted records not yet persisted or intentionally deduplicated. */
    public long pendingRecords() { return pendingWrites.get(); }

    /** Accepted records abandoned on terminal worker failure. */
    public long failedRecords() { return failedWrites.get(); }

    public static MapHistoryStore get() {
        return INSTANCE;
    }

    public Path root() {
        return root;
    }

    public long droppedRecords() {
        return dropped.get();
    }

    public long writtenRecords() {
        return writtenRecords.get();
    }

    public long writtenChunks() {
        return writtenChunks.get();
    }

    public boolean offer(String serverKey, MapHistoryRecord record) {
        if (!accepting || !config.enabled() || record == null || serverKey == null || serverKey.isBlank()) {
            return false;
        }
        if (!sourceEnabled(record)) return false;
        if (record.type() == MapHistoryRecordType.BEARING
                && config.retentionMode() != MapHistoryRetentionMode.WITH_BEARINGS) {
            return false;
        }
        synchronized (admission) {
            if (!accepting) return false;
            if (pendingWrites.get() >= CAPACITY || queue.remainingCapacity() == 0) {
                dropped.incrementAndGet();
                return false;
            }
            startLocked();
            pendingWrites.incrementAndGet();
            if (!queue.offer(new WriteCommand(serverKey.trim(), record))) {
                pendingWrites.decrementAndGet();
                dropped.incrementAndGet();
                return false;
            }
            return true;
        }
    }

    public CompletableFuture<List<MapHistoryRecord>> queryAsync(MapHistoryQuery query) {
        CompletableFuture<List<MapHistoryRecord>> future = new CompletableFuture<>();
        return submit(new QueryCommand(query, future), future);
    }

    public CompletableFuture<List<MapHistoryCatalogEntry>> searchAsync(String query, int limit) {
        CompletableFuture<List<MapHistoryCatalogEntry>> future = new CompletableFuture<>();
        return submit(new SearchCommand(query, limit, future), future);
    }

    public CompletableFuture<Void> rebuildIndexAsync() {
        CompletableFuture<Void> future = new CompletableFuture<>();
        return submit(new RebuildCommand(future), future);
    }

    public CompletableFuture<Void> flushAsync() {
        CompletableFuture<Void> future = new CompletableFuture<>();
        return submit(new FlushCommand(future), future);
    }

    private <T> CompletableFuture<T> submit(Command command, CompletableFuture<T> future) {
        synchronized (admission) {
            if (!accepting) {
                future.completeExceptionally(new IOException("Map history is closed"));
            } else if (queue.remainingCapacity() == 0) {
                future.completeExceptionally(new IOException("Map history queue is full"));
            } else {
                startLocked();
                controls.add(future);
                queue.add(command);
            }
        }
        return future;
    }

    /** Stops admission before draining; the deadline includes waiting for the worker, not a queued sentinel. */
    public void shutdown() {
        Thread draining;
        synchronized (admission) {
            accepting = false;
            draining = worker;
        }
        if (draining == null || draining == Thread.currentThread()) return;
        long deadline = MonotonicClock.deadlineAfter(SHUTDOWN_TIMEOUT);
        try {
            while (draining.isAlive()) {
                long remaining = MonotonicClock.remainingNanos(MonotonicClock.nowNanos(), deadline);
                if (remaining == 0) break;
                TimeUnit.NANOSECONDS.timedJoin(draining, remaining);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        if (draining.isAlive()) {
            DebugLog.warn("Map history shutdown incomplete; {} accepted records pending", pendingWrites.get());
            // A timed-out I/O operation may still finish. Never interrupt an append in progress.
            List<CompletableFuture<?>> pending;
            synchronized (admission) { pending = List.copyOf(controls); }
            // Do not execute arbitrary completion callbacks on the shutdown caller.
            for (CompletableFuture<?> future : pending) future.orTimeout(0, TimeUnit.NANOSECONDS);
        }
    }

    private void failControls(Throwable failure) {
        List<CompletableFuture<?>> pending;
        synchronized (admission) {
            pending = List.copyOf(controls);
        }
        for (CompletableFuture<?> future : pending) {
            future.completeExceptionally(failure);
            synchronized (admission) { controls.remove(future); }
        }
    }

    private void loop() {
        Throwable terminal = null;
        try {
            Files.createDirectories(root);
            catalog = new MapHistoryCatalog(root);
            catalog.loadOrRebuild();
            enforceRetention();
            while (accepting || !queue.isEmpty()) {
                Command command = queue.poll(250, TimeUnit.MILLISECONDS);
                if (command != null) handle(command);
                try {
                    long now = MonotonicClock.nowNanos();
                    if (!retryPending || MonotonicClock.reached(now, retryAtNanos)) {
                        flushDue(false);
                        retryPending = false;
                    }
                    if (accepting) maybeRetention();
                } catch (IOException error) {
                    retryPending = true;
                    retryAtNanos = MonotonicClock.nowNanos() + TimeUnit.MILLISECONDS.toNanos(config.flushIntervalMs());
                    DebugLog.error("Map history maintenance failed", error);
                }
            }
            flushDue(true);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            terminal = interrupted;
        } catch (IOException | RuntimeException error) {
            terminal = error;
            DebugLog.error("Map history worker stopped", error);
        } finally {
            synchronized (admission) {
                accepting = false;
                queue.clear();
                failedWrites.addAndGet(pendingWrites.getAndSet(0));
            }
            buffers.clear();
            lastMaterial.clear();
            failControls(terminal != null ? terminal : new IOException("Map history worker closed"));
            if (failedWrites.get() != 0) {
                DebugLog.warn("Map history closed with {} accepted records not confirmed persisted", failedWrites.get());
            }
        }
    }

    private void handle(Command command) {
        CompletableFuture<?> control = switch (command) {
            case QueryCommand query -> query.future;
            case SearchCommand search -> search.future;
            case RebuildCommand rebuild -> rebuild.future;
            case FlushCommand flush -> flush.future;
            case WriteCommand write -> null;
        };
        try {
            switch (command) {
                case WriteCommand write -> accept(write.serverKey, write.record);
                case QueryCommand query -> query.future.complete(read(query.query));
                case SearchCommand search -> search.future.complete(catalog.search(search.query, search.limit));
                case RebuildCommand rebuild -> {
                    flushDue(true);
                    catalog.rebuild();
                    rebuild.future.complete(null);
                }
                case FlushCommand flush -> {
                    flushDue(true);
                    flush.future.complete(null);
                }
            }
        } catch (IOException | RuntimeException error) {
            if (control != null) control.completeExceptionally(error);
            else throw new IllegalStateException("Map history write processing failed", error);
        } finally {
            if (control != null && control.isDone()) {
                synchronized (admission) { controls.remove(control); }
            }
        }
    }

    private void accept(String serverKey, MapHistoryRecord record) {
        if (!materialChange(serverKey, record)) {
            pendingWrites.decrementAndGet();
            return;
        }
        ChunkKey key = new ChunkKey(serverKey, record.targetUuid(), record.worldKey(), record.source(),
                record.sourceKey(), record.type());
        Buffer buffer = buffers.computeIfAbsent(key, ignored -> new Buffer(MonotonicClock.nowNanos()));
        buffer.records.add(record);
    }

    private boolean materialChange(String serverKey, MapHistoryRecord record) {
        RecordKey key = new RecordKey(serverKey, record.targetUuid(), record.worldKey(), record.source(),
                record.sourceKey(), record.type());
        MapHistoryRecord previous = lastMaterial.get(key);
        if (previous == null) {
            rememberMaterial(key, record);
            return true;
        }

        boolean persist = switch (record) {
            case MapEstimateFrame next when previous instanceof MapEstimateFrame old -> estimateChanged(old, next);
            case MapExactPointFrame next when previous instanceof MapExactPointFrame old -> exactChanged(old, next);
            case MapBearingFrame next when previous instanceof MapBearingFrame old ->
                    next.sourceRevision() != old.sourceRevision();
            case MapHistoryEventFrame next when previous instanceof MapHistoryEventFrame old ->
                    next.eventKind() != old.eventKind() || next.sourceRevision() != old.sourceRevision()
                            || next.generation() != old.generation() || next.segmentId() != old.segmentId();
            default -> true;
        };
        if (persist) rememberMaterial(key, record);
        return persist;
    }

    private void rememberMaterial(RecordKey key, MapHistoryRecord record) {
        lastMaterial.put(key, record);
        if (lastMaterial.size() > CAPACITY) lastMaterial.remove(lastMaterial.keySet().iterator().next());
    }

    private boolean estimateChanged(MapEstimateFrame old, MapEstimateFrame next) {
        if (next.segmentId() != old.segmentId()) return true;
        if (next.observedAtMs() - old.observedAtMs() >= config.estimateMaxIntervalMs()) return true;
        if (Math.hypot(next.x() - old.x(), next.z() - old.z()) >= config.estimateCenterChange()) return true;
        double baseUncertainty = Math.max(0.001, old.uncertaintyMajor());
        double uncertaintyDelta = Math.abs(next.uncertaintyMajor() - old.uncertaintyMajor()) / baseUncertainty;
        if (uncertaintyDelta >= config.estimateUncertaintyImprovePct()) return true;
        return Math.abs(next.confidence() - old.confidence()) >= config.estimateConfidenceChange();
    }

    private boolean exactChanged(MapExactPointFrame old, MapExactPointFrame next) {
        if (next.observedAtMs() - old.observedAtMs() >= config.exactMaxIntervalMs()) return true;
        double dx = next.x() - old.x();
        double dy = next.y() - old.y();
        double dz = next.z() - old.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz) >= config.exactPositionChange();
    }

    private void flushDue(boolean force) throws IOException {
        if (buffers.isEmpty()) return;
        long now = MonotonicClock.nowNanos();
        List<Map.Entry<ChunkKey, Buffer>> entries = new ArrayList<>(buffers.entrySet());
        IOException failure = null;
        for (Map.Entry<ChunkKey, Buffer> entry : entries) {
            Buffer buffer = entry.getValue();
            if (buffer.records.isEmpty()) {
                buffers.remove(entry.getKey());
                continue;
            }
            boolean intervalDue = now - buffer.firstBufferedNanos >= TimeUnit.MILLISECONDS.toNanos(config.flushIntervalMs());
            if (!force && buffer.records.size() < config.chunkRecords() && !intervalDue) continue;
            try {
                flushKey(entry.getKey(), buffer, force || intervalDue);
            } catch (IOException error) {
                if (failure == null) failure = error;
            }
        }
        if (failure != null) throw failure;
    }

    private void flushKey(ChunkKey key, Buffer buffer, boolean forceAll) throws IOException {
        int chunkSize = Math.max(1, config.chunkRecords());
        while (!buffer.records.isEmpty() && (forceAll || buffer.records.size() >= chunkSize)) {
            int count = forceAll ? Math.min(chunkSize, buffer.records.size()) : chunkSize;
            List<MapHistoryRecord> chunk = List.copyOf(buffer.records.subList(0, count));
            writeChunk(key.serverKey, chunk);
            buffer.records.subList(0, count).clear();
            pendingWrites.addAndGet(-count);
            buffer.firstBufferedNanos = MonotonicClock.nowNanos();
        }
        if (buffer.records.isEmpty()) buffers.remove(key);
    }

    private void writeChunk(String serverKey, List<MapHistoryRecord> chunk) throws IOException {
        if (chunk.isEmpty()) return;
        long timestamp = chunk.getFirst().observedAtMs();
        Path file = selectFile(serverKey, timestamp);
        List<MapHistoryChunkMeta> appended;
        try (CbpDatFile data = CbpDatFile.open(file, serverKey)) {
            appended = data.appendChunks(serverKey, List.of(chunk));
        }
        try {
            catalog.add(file, appended);
        } catch (IOException catalogError) {
            DebugLog.error("Failed to update map history catalog; rebuilding", catalogError);
            try {
                catalog.rebuild();
            } catch (IOException rebuildError) {
                DebugLog.error("Failed to rebuild map history catalog after committed chunk", rebuildError);
            }
        }
        writtenChunks.addAndGet(appended.size());
        writtenRecords.addAndGet(chunk.size());
    }

    private List<MapHistoryRecord> read(MapHistoryQuery query) throws IOException {
        if (query == null) return List.of();
        // Make records already accepted by the client visible to history reads.
        flushDue(true);
        List<Path> files = catalog.filesFor(query);
        if (files.isEmpty()) return List.of();

        List<MapHistoryRecord> out = new ArrayList<>();
        for (Path file : files) {
            if (!Files.isRegularFile(file)) continue;
            List<MapHistoryChunkMeta> metas;
            try {
                metas = CbpDatFile.inspect(file);
            } catch (IOException ignored) {
                continue;
            }
            String server = metas.stream().map(MapHistoryChunkMeta::serverKey).filter(s -> !s.isBlank()).findFirst()
                    .orElse(query.serverKey());
            try (CbpDatFile data = CbpDatFile.open(file, server)) {
                out.addAll(data.read(query));
            } catch (IOException ignored) {
            }
        }
        out.sort(Comparator.comparingLong(MapHistoryRecord::observedAtMs));
        return List.copyOf(out);
    }

    private Path selectFile(String serverKey, long observedAtMs) throws IOException {
        LocalDate date = Instant.ofEpochMilli(Math.max(0L, observedAtMs)).atZone(ZoneOffset.UTC).toLocalDate();
        Path dir = root.resolve("data").resolve(CbpDatFile.serverRef(serverKey).toString());
        Files.createDirectories(dir);
        String prefix = DAY.format(date) + "-";
        int highest = -1;
        Path latest = null;
        try (var stream = Files.list(dir)) {
            for (Path candidate : stream.filter(Files::isRegularFile).toList()) {
                String name = candidate.getFileName().toString();
                if (!name.startsWith(prefix) || !name.endsWith(".cbpdat")) continue;
                int dash = prefix.length();
                int dot = name.length() - ".cbpdat".length();
                try {
                    int seq = Integer.parseInt(name.substring(dash, dot));
                    if (seq > highest) {
                        highest = seq;
                        latest = candidate;
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        if (latest != null && Files.size(latest) < config.maxFileSizeBytes()) return latest;
        int next = Math.max(0, highest + 1);
        return dir.resolve(prefix + String.format(java.util.Locale.ROOT, "%04d.cbpdat", next));
    }

    private void maybeRetention() {
        long now = MonotonicClock.nowNanos();
        if (now - lastRetentionNanos < TimeUnit.MINUTES.toNanos(10)) return;
        try {
            enforceRetention();
        } catch (IOException error) {
            DebugLog.error("Map history retention failed", error);
        }
    }

    private void enforceRetention() throws IOException {
        lastRetentionNanos = MonotonicClock.nowNanos();
        Path dataRoot = root.resolve("data");
        if (!Files.isDirectory(dataRoot)) return;

        List<FileState> files = new ArrayList<>();
        try (var stream = Files.walk(dataRoot)) {
            for (Path path : stream.filter(Files::isRegularFile)
                    .filter(candidate -> candidate.getFileName().toString().endsWith(".cbpdat")).toList()) {
                FileTime modified = Files.getLastModifiedTime(path);
                files.add(new FileState(path, Files.size(path), modified.toMillis()));
            }
        }

        long cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(config.maxHistoryDays());
        boolean deleted = false;
        for (FileState state : files) {
            if (state.modifiedAt < cutoff) {
                Files.deleteIfExists(state.path);
                deleted = true;
            }
        }

        files.removeIf(state -> !Files.isRegularFile(state.path));
        long total = files.stream().mapToLong(FileState::size).sum();
        long limit = config.maxTotalStorageBytes();
        if (total > limit) {
            files.sort(Comparator.comparingLong(FileState::modifiedAt));
            for (FileState state : files) {
                if (total <= limit) break;
                if (Files.deleteIfExists(state.path)) {
                    total -= state.size;
                    deleted = true;
                }
            }
        }
        if (deleted) catalog.removeMissingFiles();
    }

    private boolean sourceEnabled(MapHistoryRecord record) {
        return switch (record.source()) {
            case HEURISTIC_TRIANGULATED -> config.storeHeuristic();
            case DUPLEX_TRIANGULATED -> config.storeDuplex();
            case MAPLINK_EXACT -> config.storeMapLinkExact();
            case LOCATOR_EXACT, LOCATOR_APPROXIMATE -> config.storeLocatorExact();
            case LOCAL_ENTITY_EXACT -> config.storeLocalExact();
            case LOCATOR_BEARING -> true;
        };
    }

    private sealed interface Command permits WriteCommand, QueryCommand, SearchCommand,
            RebuildCommand, FlushCommand {
    }

    private record WriteCommand(String serverKey, MapHistoryRecord record) implements Command {
    }

    private record QueryCommand(MapHistoryQuery query,
                                CompletableFuture<List<MapHistoryRecord>> future) implements Command {
    }

    private record SearchCommand(String query, int limit,
                                 CompletableFuture<List<MapHistoryCatalogEntry>> future) implements Command {
    }

    private record RebuildCommand(CompletableFuture<Void> future) implements Command {
    }

    private record FlushCommand(CompletableFuture<Void> future) implements Command {
    }

    private record ChunkKey(String serverKey, UUID targetUuid, String worldKey, MapHistorySource source,
                            String sourceKey, MapHistoryRecordType type) {
    }

    private record RecordKey(String serverKey, UUID targetUuid, String worldKey, MapHistorySource source,
                             String sourceKey, MapHistoryRecordType type) {
    }

    private static final class Buffer {
        private final List<MapHistoryRecord> records = new ArrayList<>();
        private long firstBufferedNanos;

        private Buffer(long firstBufferedNanos) {
            this.firstBufferedNanos = firstBufferedNanos;
        }
    }

    private record FileState(Path path, long size, long modifiedAt) {
    }
}
