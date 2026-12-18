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
 * Bounds outstanding jobs and associates their results with an invalidatable generation.
 *
 * <p>The caller owns the executor. It must accept asynchronous submissions or
 * reject them by throwing; caller-runs and silent-discard policies are unsupported.
 * A queued cancelled job releases its reservation immediately, whereas a started
 * job retains its reservation until the worker exits. Cancellation is cooperative.
 *
 * <p>The scope serializes reservations, generation changes and result commits on
 * its monitor. Worker bodies run outside that monitor. Result validity is not
 * equivalent to worker completion; a completed job may still commit in its
 * generation. Callers must publish results on the appropriate owner thread.
 */
public final class TaskScope implements AutoCloseable {
    private final int maxInFlight;
    private final BooleanSupplier ownerAlive;
    private final Set<Task> active = new HashSet<>();
    private long generation;
    private boolean closed;

    /**
     * Creates a scope without an external liveness predicate.
     * @param maxInFlight the positive maximum number of reserved jobs
     * @throws IllegalArgumentException if capacity is less than one
     */
    public TaskScope(int maxInFlight) { this(maxInFlight, () -> true); }

    /**
     * Creates a scope with an additional owner-liveness gate.
     * The predicate is evaluated under the scope monitor on submission, worker
     * and commit paths; it must be non-blocking, thread-safe and non-throwing.
     * A false result refuses current operations but does not itself cancel tasks.
     * @param maxInFlight the positive maximum number of reserved jobs
     * @param ownerAlive the lifetime predicate
     * @throws IllegalArgumentException if capacity is less than one
     * @throws NullPointerException if the predicate is null
     */
    public TaskScope(int maxInFlight, BooleanSupplier ownerAlive) {
        if (maxInFlight < 1) throw new IllegalArgumentException("Positive task capacity required");
        this.maxInFlight = maxInFlight;
        this.ownerAlive = Objects.requireNonNull(ownerAlive);
    }

    /**
     * Returns the current generation used to validate issued handles.
     * @return the generation token; initially zero
     */
    public synchronized long generation() { return generation; }
    /**
     * Returns the number of currently reserved jobs, including queued jobs and
     * cancelled workers that have not exited.
     * @return the reservation count
     */
    public synchronized int inFlight() { return active.size(); }

    /**
     * Reserves capacity and submits work to an asynchronous executor.
     * A submission that throws releases the reservation. The worker is skipped if its
     * handle is stale when execution begins.
     * @param executor the externally managed executor
     * @param work the worker body receiving its cancellation and publication handle
     * @return the handle for the submitted job, not its result
     * @throws NullPointerException if either argument is null
     * @throws RejectedExecutionException if closed, the owner is unavailable, capacity
     *         is exhausted or the executor rejects submission
     */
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

    /**
     * Reserves capacity immediately and submits work for delayed execution.
     * The delay is converted using the bounded monotonic interval convention.
     * @param executor the externally managed scheduled executor
     * @param delay the bounded, nonnegative delay
     * @param work the worker body receiving its cancellation and publication handle
     * @return the handle for the scheduled job
     * @throws NullPointerException if an argument is null
     * @throws ArithmeticException if nanosecond conversion overflows
     * @throws IllegalArgumentException if the interval is outside the permitted range
     * @throws RejectedExecutionException if closed, the owner is unavailable, capacity
     *         is exhausted or the executor rejects submission
     */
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

    /**
     * Reserves a slot for the current generation. The caller must hold the scope monitor.
     */
    private Task reserve() {
        if (closed || !ownerAlive.getAsBoolean()) throw new RejectedExecutionException("Closed task scope");
        if (active.size() >= maxInFlight) throw new RejectedExecutionException("Task scope capacity exhausted");
        Task task = new Task(generation);
        active.add(task);
        return task;
    }

    /**
     * Checks liveness before marking a job started, then invokes its body outside
     *  the monitor. Once started, the reservation is released on exit, including failure.
     */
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

    /**
     * Advances the generation and requests interruption of all reserved jobs.
     * Previously issued handles become stale, including handles for completed
     * workers. The scope remains reusable unless closed; this does not wait for
     * cancelled workers to exit or shut down their executors.
     */
    public synchronized void invalidate() {
        ++generation;
        for (Task task : new ArrayList<>(active)) task.cancelLocked(true);
    }

    /**
     * Permanently closes this scope and invalidates its handles on the first call.
     * Does not wait for running jobs or shut down their executors.
     */
    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        invalidate();
    }

    /**
     * Handle for a job reserved in one scope generation. Its currentness is independent
     * of the future's completion state. All mutable handle state is guarded by the
     * owning scope monitor; a handle does not own the execution lane.
     */
    public final class Task {
        private final long submittedGeneration;
        private Future<?> future;
        private boolean started;
        private boolean cancelled;
        private boolean failed;

        private Task(long generation) { this.submittedGeneration = generation; }
        /**
         * Returns the generation captured when this job was reserved.
         * @return the captured generation token
         */
        public long generation() { return submittedGeneration; }

        /**
         * Tests the currentness gate. The caller must hold the scope monitor.
         */
        private boolean currentLocked() {
            return !closed && ownerAlive.getAsBoolean() && !cancelled && !failed && submittedGeneration == generation;
        }

        /**
         * Tests whether the scope and owner are live and this handle is neither cancelled,
         * failed nor from an older generation. The result is a momentary observation, not
         * permission to publish after releasing the monitor.
         * @return true if all currentness conditions hold
         */
        public boolean isCurrent() {
            synchronized (TaskScope.this) { return currentLocked(); }
        }

        /**
         * Checks the handle and the calling thread's interruption status.
         * Does not clear the interruption flag.
         * @throws CancellationException if the handle is stale or the calling thread is interrupted
         */
        public void checkCancelled() {
            if (!isCurrent() || Thread.currentThread().isInterrupted()) throw new CancellationException();
        }

        /**
         * Runs a result publication while the handle is current, under the scope monitor.
         * Worker completion is not checked. Repeated commits are permitted; this
         * method neither dispatches to an owner thread nor rolls back a throwing
         * callback. The caller must arrange result visibility and thread affinity,
         * and the callback must be short and non-blocking.
         * @param commit the publication callback
         * @return true if the callback ran and returned normally, false if the handle was stale
         * @throws NullPointerException if commit is null
         */
        public boolean tryCommit(Runnable commit) {
            Objects.requireNonNull(commit);
            synchronized (TaskScope.this) {
                if (!currentLocked()) return false;
                commit.run();
                return true;
            }
        }

        /**
         * Invalidates this handle and requests cancellation of its future.
         * This also invalidates a completed result. It does not await worker exit
         * or undo side effects already performed by work or a commit.
         * @param interrupt whether to request interruption of a running worker
         */
        public void cancel(boolean interrupt) {
            synchronized (TaskScope.this) { cancelLocked(interrupt); }
        }

        /**
         * Marks the handle cancelled and cancels its installed future. The caller must
         * hold the scope monitor. A job that has not started releases its reservation here.
         */
        private void cancelLocked(boolean interrupt) {
            cancelled = true;
            if (future != null) future.cancel(interrupt);
            if (!started) active.remove(this);
        }

        /**
         * Tests whether the installed future reports completion.
         * @return true if the future is done, including exceptional completion or cancellation;
         *         this does not establish worker exit or result validity
         */
        public boolean isDone() {
            synchronized (TaskScope.this) { return future != null && future.isDone(); }
        }

        /**
         * Waits for the submitted future, not for successful publication of its result.
         * A cancelled future may finish before the worker exits. Do not block a
         * client or render lane on work that needs that lane to finish.
         * @param timeout a bounded, nonnegative wait interval
         * @throws InterruptedException if interrupted while waiting
         * @throws ExecutionException if the future completed exceptionally
         * @throws TimeoutException if the wait expires
         * @throws CancellationException if the future was cancelled
         * @throws NullPointerException if timeout is null or the future has not been installed
         * @throws ArithmeticException if nanosecond conversion overflows
         * @throws IllegalArgumentException if the interval is outside the permitted range
         */
        public void await(Duration timeout) throws InterruptedException, ExecutionException, TimeoutException {
            Future<?> submitted;
            synchronized (TaskScope.this) { submitted = Objects.requireNonNull(future); }
            submitted.get(MonotonicClock.durationNanos(timeout), TimeUnit.NANOSECONDS);
        }
    }
}
