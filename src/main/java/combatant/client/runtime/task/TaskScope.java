/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.task;

import combatant.client.runtime.time.MonotonicClock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Owns jobs, not their execution lane. Workers must accept asynchronous submission or reject it;
 * caller-runs executors are not supported. A cancelled running job still consumes capacity until it exits.
 * Keep commits short and non-blocking; invalidation and commit are serialized on this scope.
 */
public final class TaskScope implements AutoCloseable {
    private final int maxInFlight;
    private final BooleanSupplier ownerAlive;
    private final Set<Task> active = new HashSet<>();
    private long generation;
    private boolean closed;

    public TaskScope(int maxInFlight) { this(maxInFlight, () -> true); }

    /** The lifetime predicate must be non-blocking and safe on the worker and commit threads. */
    public TaskScope(int maxInFlight, BooleanSupplier ownerAlive) {
        if (maxInFlight < 1) throw new IllegalArgumentException("Positive task capacity required");
        this.maxInFlight = maxInFlight;
        this.ownerAlive = Objects.requireNonNull(ownerAlive);
    }

    public synchronized long generation() { return generation; }
    public synchronized int inFlight() { return active.size(); }

    public synchronized Task submit(ExecutorService executor, Consumer<Task> work) {
        Objects.requireNonNull(executor);
        Objects.requireNonNull(work);
        Task task = reserve();
        try {
            task.future = executor.submit(() -> execute(task, work));
            return task;
        } catch (RuntimeException | Error failure) {
            task.cancelled = true;
            active.remove(task);
            throw failure;
        }
    }

    public synchronized Task schedule(ScheduledExecutorService executor, Duration delay, Consumer<Task> work) {
        Objects.requireNonNull(executor);
        Objects.requireNonNull(work);
        long nanos = MonotonicClock.durationNanos(delay);
        Task task = reserve();
        try {
            task.future = executor.schedule(() -> execute(task, work), nanos, TimeUnit.NANOSECONDS);
            return task;
        } catch (RuntimeException | Error failure) {
            task.cancelled = true;
            active.remove(task);
            throw failure;
        }
    }

    private Task reserve() {
        if (closed || !ownerAlive.getAsBoolean()) throw new RejectedExecutionException("Closed task scope");
        if (active.size() >= maxInFlight) throw new RejectedExecutionException("Task scope capacity exhausted");
        Task task = new Task(generation);
        active.add(task);
        return task;
    }

    private void execute(Task task, Consumer<Task> work) {
        synchronized (this) {
            if (!task.currentLocked()) {
                active.remove(task);
                return;
            }
            task.started = true;
        }
        try {
            work.accept(task);
        } catch (RuntimeException | Error failure) {
            synchronized (this) { task.failed = true; }
            throw failure;
        } finally {
            synchronized (this) { active.remove(task); }
        }
    }

    /** Invalidates completed results as well as running and queued jobs. The lane remains reusable. */
    public synchronized void invalidate() {
        ++generation;
        for (Task task : new ArrayList<>(active)) task.cancelLocked(true);
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        invalidate();
    }

    public final class Task {
        private final long submittedGeneration;
        private Future<?> future;
        private boolean started;
        private boolean cancelled;
        private boolean failed;

        private Task(long generation) { this.submittedGeneration = generation; }
        public long generation() { return submittedGeneration; }

        private boolean currentLocked() {
            return !closed && ownerAlive.getAsBoolean() && !cancelled && !failed && submittedGeneration == generation;
        }

        public boolean isCurrent() {
            synchronized (TaskScope.this) { return currentLocked(); }
        }

        public void checkCancelled() {
            if (!isCurrent() || Thread.currentThread().isInterrupted()) throw new CancellationException();
        }

        /** May be called on the result's owner thread after worker completion. */
        public boolean tryCommit(Runnable commit) {
            Objects.requireNonNull(commit);
            synchronized (TaskScope.this) {
                if (!currentLocked()) return false;
                commit.run();
                return true;
            }
        }

        /** Also invalidates a result whose worker has already completed. */
        public void cancel(boolean interrupt) {
            synchronized (TaskScope.this) { cancelLocked(interrupt); }
        }

        private void cancelLocked(boolean interrupt) {
            cancelled = true;
            if (future != null) future.cancel(interrupt);
            if (!started) active.remove(this);
        }

        public boolean isDone() {
            synchronized (TaskScope.this) { return future != null && future.isDone(); }
        }

        /** Blocking; never call from a render/client lane waiting for its own work. */
        public void await(Duration timeout) throws InterruptedException, ExecutionException, TimeoutException {
            Future<?> submitted;
            synchronized (TaskScope.this) { submitted = Objects.requireNonNull(future); }
            submitted.get(MonotonicClock.durationNanos(timeout), TimeUnit.NANOSECONDS);
        }
    }
}
