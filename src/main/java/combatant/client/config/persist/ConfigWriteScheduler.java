/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.persist;

import combatant.client.runtime.task.TaskScope;
import combatant.client.runtime.time.MonotonicClock;
import combatant.client.util.logging.DebugLog;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * One serial persistence lane. Latest pending snapshot wins per path; failed writes remain dirty.
 * The single wakeup is bounded independently of the number of registered config paths.
 */
public final class ConfigWriteScheduler {
    @FunctionalInterface
    public interface Sink {
        void write(Path path, ConfigDocument document) throws IOException;
    }

    private final long debounceNanos;
    private final long maxDelayNanos;
    private final Sink sink;
    private final ScheduledThreadPoolExecutor executor;
    private final TaskScope tasks = new TaskScope(2);
    private final Object lock = new Object();
    private final Object writeLock = new Object();
    private final Map<Path, Pending> pending = new HashMap<>();
    private TaskScope.Task timer;
    private long timerDeadline;
    private boolean draining;
    private long revision;

    private record Pending(ConfigDocument document, long firstDirty, long due, long revision, int failures, boolean blocked) { }

    public ConfigWriteScheduler(long debounceMs, Sink sink) {
        this.debounceNanos = MonotonicClock.durationNanos(Duration.ofMillis(Math.max(0L, debounceMs)));
        this.maxDelayNanos = Math.max(TimeUnit.SECONDS.toNanos(1),
                Math.min(debounceNanos, Long.MAX_VALUE / 8) * 4);
        this.sink = Objects.requireNonNull(sink);
        this.executor = new ScheduledThreadPoolExecutor(1, r -> {
            Thread t = new Thread(r, "Combatant-ConfigSaver");
            t.setDaemon(true);
            return t;
        });
        executor.setRemoveOnCancelPolicy(true);
    }

    public static Sink fileSink() {
        return (path, document) -> {
            byte[] existing = AtomicFileStore.readIfExists(path);
            if (existing == null || !document.isValid(existing)) {
                byte[] backup = AtomicFileStore.readIfExists(AtomicFileStore.backupOf(path));
                if (backup != null && document.isValid(backup)) {
                    existing = backup;
                }
            }
            byte[] data = document.render(existing);
            if (!document.isValid(data)) throw new IllegalArgumentException("Invalid encoded config document");
            AtomicFileStore.write(path, data, document::isValid);
            DebugLog.config("Config saved: %s", path.toAbsolutePath());
        };
    }

    public void schedule(Path path, ConfigDocument document) { enqueue(path, document, debounceNanos); }

    /** The owner has already coalesced edits before snapshotting. Do not debounce twice. */
    public void scheduleReady(Path path, ConfigDocument document) { enqueue(path, document, 0); }

    private void enqueue(Path path, ConfigDocument document, long delay) {
        Objects.requireNonNull(path);
        Objects.requireNonNull(document);
        synchronized (lock) {
            long now = MonotonicClock.nowNanos();
            Pending old = pending.get(path);
            long first = old == null ? now : old.firstDirty();
            long until = Math.min(delay, MonotonicClock.remainingNanos(now, first + maxDelayNanos));
            pending.put(path, new Pending(document, first, now + until, ++revision, 0, false));
            armLocked();
        }
    }

    private void armLocked() {
        if (draining) return;
        if (pending.isEmpty()) {
            cancelTimerLocked();
            return;
        }
        long now = MonotonicClock.nowNanos();
        long delay = Long.MAX_VALUE;
        for (Pending entry : pending.values()) {
            if (!entry.blocked()) delay = Math.min(delay, MonotonicClock.remainingNanos(now, entry.due()));
        }
        if (delay == Long.MAX_VALUE) {
            cancelTimerLocked();
            return;
        }
        if (timer != null && timer.isCurrent()
                && MonotonicClock.remainingNanos(now, timerDeadline) <= delay) return;
        cancelTimerLocked();
        timerDeadline = now + delay;
        timer = tasks.schedule(executor, Duration.ofNanos(delay), this::drain);
    }

    private void cancelTimerLocked() {
        if (timer != null) timer.cancel(false);
        timer = null;
    }

    private void drain(TaskScope.Task task) {
        synchronized (writeLock) {
            Map<Path, Pending> batch = new HashMap<>();
            synchronized (lock) {
                if (timer != task || !task.isCurrent()) return;
                timer = null;
                draining = true;
                long now = MonotonicClock.nowNanos();
                for (var entry : pending.entrySet()) {
                    if (!entry.getValue().blocked() && MonotonicClock.reached(now, entry.getValue().due())) batch.put(entry.getKey(), entry.getValue());
                }
            }
            try {
                batch.forEach(this::writeIfCurrent);
            } finally {
                synchronized (lock) {
                    draining = false;
                    armLocked();
                }
            }
        }
    }

    /** Supersedes any earlier snapshot; synchronous I/O is reserved for explicit saves/flush. */
    public void writeNow(Path path, ConfigDocument document) {
        Objects.requireNonNull(path);
        Objects.requireNonNull(document);
        synchronized (writeLock) {
            Pending entry;
            synchronized (lock) {
                long now = MonotonicClock.nowNanos();
                entry = new Pending(document, now, now, ++revision, 0, false);
                pending.put(path, entry);
            }
            writeIfCurrent(path, entry);
            synchronized (lock) { armLocked(); }
        }
    }

    /** One synchronous attempt per current snapshot. Failures are retained and retried on the lane. */
    public void flushAll() {
        synchronized (writeLock) {
            Map<Path, Pending> batch;
            synchronized (lock) { batch = new HashMap<>(pending); }
            batch.forEach(this::writeIfCurrent);
            synchronized (lock) { armLocked(); }
        }
    }

    /** Serializes deletion with in-flight I/O so an old snapshot cannot resurrect the file. */
    public void cancel(Path path) {
        synchronized (writeLock) {
            synchronized (lock) {
                pending.remove(path);
                armLocked();
            }
        }
    }

    public int pendingCount() {
        synchronized (lock) { return pending.size(); }
    }

    private void writeIfCurrent(Path path, Pending entry) {
        synchronized (lock) {
            if (pending.get(path) != entry) return;
        }
        try {
            sink.write(path, entry.document());
            synchronized (lock) { pending.remove(path, entry); }
        } catch (IOException | UncheckedIOException failure) {
            retainFailure(path, entry, failure, false);
        } catch (RuntimeException failure) {
            retainFailure(path, entry, failure, true);
        }
    }

    private void retainFailure(Path path, Pending entry, Exception failure, boolean blocked) {
        int failures = entry.failures() == Integer.MAX_VALUE ? Integer.MAX_VALUE : entry.failures() + 1;
        long backoffMs = Math.min(5_000L, 250L << Math.min(5, failures - 1));
        if ((failures & (failures - 1)) == 0) {
            // Codec exceptions may embed the original configuration data.
            DebugLog.error("Config write failed for %s (%s, %s)", path.toAbsolutePath(),
                    failure.getClass().getSimpleName(), blocked ? "explicit retry required" : "retry scheduled");
        }
        synchronized (lock) {
            if (pending.get(path) == entry) {
                long now = MonotonicClock.nowNanos();
                pending.put(path, new Pending(entry.document(), entry.firstDirty(),
                        now + TimeUnit.MILLISECONDS.toNanos(backoffMs), entry.revision(), failures, blocked));
            }
        }
    }
}
