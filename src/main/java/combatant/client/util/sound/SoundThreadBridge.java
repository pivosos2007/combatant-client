/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.util.sound;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Dispatches work to the thread that owns Minecraft's active sound Library.
 *
 * <p>Library initialization and cleanup may run on a control thread, while work runs on the
 * SoundEngine executor's current thread. Each executor lifetime and Library lifetime publishes
 * a new immutable state. Submitted tasks retain the state observed at admission and execute
 * only on that state's executor thread while it is still current. Readiness is an observation,
 * not a reservation. Suspending and closing invalidate admitted work, complete pending
 * synchronous calls with their fallback and notify pending asynchronous skips before cleanup;
 * cleanup itself runs on the executor thread. The bridge borrows the executor and never shuts
 * it down. The executor may restart its worker thread between suspend and resume.</p>
 */
final class SoundThreadBridge {
    private volatile State state = new State(null, null, Phase.DETACHED);
    /** Submitted synchronous tasks still awaiting a caller outcome, guarded by this monitor. */
    private final Set<FutureTask<?>> pendingCalls = new HashSet<>();
    /** Submitted asynchronous tasks not yet claimed for execution, guarded by this monitor. */
    private final Set<PendingAsync> pendingAsync = new HashSet<>();
    /** Current executor worker lookup, guarded by this monitor. */
    private Supplier<Thread> ownerLookup = Thread::currentThread;

    private enum Phase {
        DETACHED,
        CLOSED,
        OPEN,
        SUSPENDED,
        CLOSING
    }

    /**
     * State identity, not record equality, distinguishes generations and transitions.
     * @param executor borrowed executor, null before attachment
     * @param owner executor thread for the current generation, null when detached or closed
     * @param phase lifecycle phase
     */
    private record State(Executor executor, Thread owner, Phase phase) {
        boolean libraryOpen() {
            return phase == Phase.OPEN || phase == Phase.SUSPENDED || phase == Phase.CLOSING;
        }

        boolean ready() {
            return phase == Phase.OPEN;
        }
    }

    private static final class PendingAsync {
        private static final int QUEUED = 0;
        private static final int CLAIMED = 1;
        private static final int SKIPPED = 2;

        private final Runnable onSkipped;
        private final AtomicInteger phase = new AtomicInteger(QUEUED);

        PendingAsync(Runnable onSkipped) {
            this.onSkipped = onSkipped;
        }

        boolean claim() {
            return phase.compareAndSet(QUEUED, CLAIMED);
        }

        void skip() {
            if (phase.compareAndSet(QUEUED, SKIPPED)) onSkipped.run();
        }
    }

    /**
     * Installs a borrowed executor before the Library is opened. The default owner lookup uses
     * the thread that calls {@link #opened()}; production callers must supply the executor's
     * actual worker thread.
     * @param executor the executor that dispatches work to the Library owner
     * @throws NullPointerException if the executor is null
     * @throws IllegalStateException if the Library is open or closing
     */
    synchronized void attach(Executor executor) {
        attach(executor, Thread::currentThread);
    }

    /**
     * Installs a borrowed executor and worker-thread lookup before the Library is opened.
     * @param executor the executor that dispatches work to the Library owner
     * @param ownerLookup lookup of the executor's current worker thread
     * @throws NullPointerException if either argument is null
     * @throws IllegalStateException if the Library is open or closing
     */
    synchronized void attach(Executor executor, Supplier<Thread> ownerLookup) {
        Objects.requireNonNull(executor, "executor");
        Objects.requireNonNull(ownerLookup, "ownerLookup");
        if (state.libraryOpen()) throw new IllegalStateException("Cannot replace a live audio executor");
        this.ownerLookup = ownerLookup;
        state = new State(executor, null, Phase.CLOSED);
    }

    /**
     * Marks the executor's current worker thread as the owner after the Library has initialized.
     * Work captured under earlier states is invalidated. The caller need not be the owner.
     * @throws IllegalStateException if no executor is attached, the Library is open or closing,
     *                               or the executor thread is unavailable
     */
    synchronized void opened() {
        State previous = state;
        if (previous.executor() == null) throw new IllegalStateException("Minecraft audio executor is not attached");
        if (previous.libraryOpen()) throw new IllegalStateException("Audio Library is already open or closing");
        Thread owner = currentOwner();
        state = new State(previous.executor(), owner, Phase.OPEN);
    }

    /**
     * Invalidates admitted work while the Library stays open so the executor can shut down and
     * restart its worker thread. Unstarted synchronous calls resolve to their fallback and
     * unstarted asynchronous tasks notify their skip callbacks before cleanup runs on the old
     * executor thread. New submissions are refused until {@link #resume()}. If cleanup throws,
     * the state remains suspended; the Library is still open.
     * @param cleanup work that must run on the old executor thread while the context still exists
     * @throws NullPointerException if cleanup is null
     * @throws IllegalStateException if the Library is not open
     */
    void suspend(Runnable cleanup) {
        Objects.requireNonNull(cleanup, "cleanup");
        State previous;
        List<FutureTask<?>> invalidatedCalls;
        List<PendingAsync> invalidatedAsync;
        synchronized (this) {
            previous = state;
            if (previous.phase() != Phase.OPEN) {
                throw new IllegalStateException("Audio Library is not open");
            }
            state = new State(previous.executor(), previous.owner(), Phase.SUSPENDED);
            invalidatedCalls = drainPendingCalls();
            invalidatedAsync = drainPendingAsync();
        }
        RuntimeException skipFailure = cancelPendingAsync(invalidatedAsync);
        completeCalls(invalidatedCalls);
        Throwable cleanupFailure = null;
        try {
            runOnOwner(previous, cleanup);
        } catch (RuntimeException | Error failure) {
            cleanupFailure = failure;
        }
        rethrowCompletionFailure(skipFailure, cleanupFailure);
    }

    /**
     * Publishes a new generation on the executor's current worker thread and resumes admission
     * after {@link #suspend(Runnable)}. Work retained from the suspended generation remains
     * invalid. A close between suspend and resume wins.
     * @throws IllegalStateException if the executor thread is unavailable
     */
    synchronized void resume() {
        State previous = state;
        if (previous.phase() != Phase.SUSPENDED) return;
        Thread owner = currentOwner();
        state = new State(previous.executor(), owner, Phase.OPEN);
    }

    /**
     * Invalidates admitted work and resolves unstarted synchronous tasks to their fallback before
     * running cleanup on the current executor owner. A suspended Library can still close. The
     * owner thread is cleared even if cleanup throws; the executor is retained.
     * @param cleanup work that must run while the old native context still exists
     * @throws NullPointerException if cleanup is null
     * @throws IllegalStateException if the Library is not open or is already closing
     */
    void close(Runnable cleanup) {
        Objects.requireNonNull(cleanup, "cleanup");
        State previous;
        State closing;
        List<FutureTask<?>> invalidatedCalls;
        List<PendingAsync> invalidatedAsync;
        State cleanupTarget;
        synchronized (this) {
            previous = state;
            if (previous.phase() == Phase.CLOSING) {
                throw new IllegalStateException("Audio Library cleanup is already in progress");
            }
            if (!previous.libraryOpen()) {
                throw new IllegalStateException("Audio Library is not open");
            }
            Thread closingOwner = previous.owner();
            if (previous.phase() == Phase.SUSPENDED) {
                Thread currentOwner = ownerLookup.get();
                if (currentOwner != null) closingOwner = currentOwner;
            }
            closing = new State(previous.executor(), closingOwner, Phase.CLOSING);
            cleanupTarget = new State(previous.executor(), closingOwner, previous.phase());
            state = closing;
            invalidatedCalls = drainPendingCalls();
            invalidatedAsync = drainPendingAsync();
        }
        RuntimeException skipFailure = cancelPendingAsync(invalidatedAsync);
        completeCalls(invalidatedCalls);
        Throwable cleanupFailure = null;
        try {
            runOnOwner(cleanupTarget, cleanup);
        } catch (RuntimeException | Error failure) {
            cleanupFailure = failure;
        } finally {
            synchronized (this) {
                state = new State(closing.executor(), null, Phase.CLOSED);
            }
        }
        rethrowCompletionFailure(skipFailure, cleanupFailure);
    }

    private static void rethrowCompletionFailure(RuntimeException skipFailure, Throwable cleanupFailure) {
        if (cleanupFailure instanceof Error error) {
            if (skipFailure != null) error.addSuppressed(skipFailure);
            throw error;
        }
        if (cleanupFailure instanceof RuntimeException runtime) {
            if (skipFailure != null) runtime.addSuppressed(skipFailure);
            throw runtime;
        }
        if (skipFailure != null) throw skipFailure;
    }

    /** Returns an instantaneous readiness observation, not a reservation of the context. */
    boolean isReady() {
        return state.ready();
    }

    /** Returns whether the Library context is open, including suspended and closing states. */
    boolean isLibraryOpen() {
        return state.libraryOpen();
    }

    /** Returns whether the current thread owns the Library, including during cleanup. */
    boolean isAudioThread() {
        return Thread.currentThread() == state.owner();
    }

    private Thread currentOwner() {
        Thread owner = ownerLookup.get();
        if (owner == null) throw new IllegalStateException("Minecraft audio executor thread is unavailable");
        return owner;
    }

    private List<FutureTask<?>> drainPendingCalls() {
        List<FutureTask<?>> calls = new ArrayList<>(pendingCalls);
        pendingCalls.clear();
        return calls;
    }

    private List<PendingAsync> drainPendingAsync() {
        List<PendingAsync> tasks = new ArrayList<>(pendingAsync);
        pendingAsync.clear();
        return tasks;
    }

    private static void completeCalls(List<FutureTask<?>> calls) {
        for (FutureTask<?> task : calls) task.run();
    }

    private static RuntimeException cancelPendingAsync(List<PendingAsync> tasks) {
        RuntimeException failure = null;
        for (PendingAsync task : tasks) {
            try {
                task.skip();
            } catch (RuntimeException error) {
                if (failure == null) failure = error;
                else failure.addSuppressed(error);
            }
        }
        return failure;
    }

    private static void runOnOwner(State expected, Runnable cleanup) {
        if (Thread.currentThread() == expected.owner()) {
            cleanup.run();
            return;
        }
        FutureTask<Void> task = new FutureTask<>(cleanup, null);
        expected.executor().execute(task);
        boolean interrupted = false;
        try {
            for (;;) {
                try {
                    task.get();
                    return;
                } catch (InterruptedException e) {
                    interrupted = true;
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof Error error) throw error;
                    if (cause instanceof RuntimeException runtime) throw runtime;
                    throw new IllegalStateException("Audio cleanup failed", cause);
                }
            }
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    /**
     * Runs an action inline on the owner, or submits it and waits without a timeout.
     *
     * <p>For a submitted action, interruption cancels work that has not claimed
     * execution and returns the fallback. Once execution is claimed, the caller
     * waits for the actual result or failure, restoring its interrupt flag on exit.
     * The audio owner is never interrupted by cancellation. Inline calls retain
     * their normal behavior. Do not hold resources needed by the audio executor;
     * a claimed action has no timeout. Suspending or closing the Library resolves
     * unstarted calls without requiring executor progress, even if the executor
     * drops queued work or restarts its worker. If an executor drops work while the
     * Library remains open, a call can still wait indefinitely. Submission failures
     * propagate to the caller.
     *
     * @param action work that requires the current audio context
     * @param fallback result for unavailable or invalidated work, or interruption before execution is claimed
     * @param <T> result type
     * @return the action result or the supplied fallback
     * @throws NullPointerException if the action is null
     * @throws IllegalStateException if a submitted action fails with a checked exception
     */
    <T> T call(Supplier<T> action, T fallback) {
        Objects.requireNonNull(action, "action");
        State expected = state;
        if (!expected.ready()) return fallback;
        if (Thread.currentThread() == expected.owner()) return valid(expected) ? action.get() : fallback;
        if (Thread.currentThread().isInterrupted()) return fallback;
        // FutureTask.cancel(false) alone can discard the result of an already running action.
        AtomicBoolean claimed = new AtomicBoolean();
        FutureTask<T> task = new FutureTask<>(() ->
                claimed.compareAndSet(false, true) && valid(expected) ? action.get() : fallback);
        synchronized (this) {
            if (state != expected) return fallback;
            pendingCalls.add(task);
        }
        boolean interrupted = false;
        try {
            if (!task.isDone()) expected.executor().execute(task);
            for (;;) {
                try {
                    return task.get();
                } catch (InterruptedException e) {
                    interrupted = true;
                    if (claimed.compareAndSet(false, true)) {
                        task.cancel(false);
                        return fallback;
                    }
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof Error error) throw error;
                    if (cause instanceof RuntimeException runtime) throw runtime;
                    throw new IllegalStateException("Audio task failed", cause);
                }
            }
        } finally {
            synchronized (this) {
                pendingCalls.remove(task);
            }
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    /**
     * Runs an action inline on the owner or submits it without waiting for completion.
     *
     * <p>Unavailable or invalidated work is silently skipped. Runtime exceptions
     * from the action are passed to the error consumer on the execution thread;
     * errors and submission failures are not handled by that consumer.
     * @param action work that requires the current audio context
     * @param onError non-null consumer for exceptions thrown by the action
     * @throws NullPointerException if either argument is null
     */
    void execute(Runnable action, Consumer<RuntimeException> onError) {
        execute(action, onError, () -> {});
    }

    /**
     * Like {@link #execute(Runnable, Consumer)}, but notifies the caller when
     * work is refused at admission, invalidated by suspend/close, or skipped at
     * execution. The skip callback runs exactly once on the submitting, executing
     * or suspending/closing thread; it must not access native audio state. Executor
     * submission failures propagate and do not invoke the skip callback. Suspending
     * or closing notifies accepted-but-unstarted work without requiring executor
     * progress, so an executor that drops queued tasks cannot leave a skip pending.
     * @param action work requiring the captured audio context
     * @param onError consumer of runtime failures from the action
     * @param onSkipped callback for refusal or invalidation of the task
     * @throws NullPointerException if any argument is null
     */
    void execute(Runnable action, Consumer<RuntimeException> onError, Runnable onSkipped) {
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(onError, "onError");
        Objects.requireNonNull(onSkipped, "onSkipped");
        State expected = state;
        if (!expected.ready()) {
            onSkipped.run();
            return;
        }
        if (Thread.currentThread() == expected.owner()) {
            if (!valid(expected)) {
                onSkipped.run();
                return;
            }
            try {
                action.run();
            } catch (RuntimeException e) {
                onError.accept(e);
            }
            return;
        }
        PendingAsync pending = new PendingAsync(onSkipped);
        boolean admitted;
        synchronized (this) {
            admitted = state == expected && expected.ready();
            if (admitted) pendingAsync.add(pending);
        }
        if (!admitted) {
            onSkipped.run();
            return;
        }
        Runnable guarded = () -> {
            if (!valid(expected) || !pending.claim()) {
                pending.skip();
                return;
            }
            synchronized (this) {
                pendingAsync.remove(pending);
            }
            try {
                action.run();
            } catch (RuntimeException e) {
                onError.accept(e);
            }
        };
        try {
            expected.executor().execute(guarded);
        } catch (RuntimeException | Error failure) {
            synchronized (this) {
                pendingAsync.remove(pending);
            }
            throw failure;
        }
    }

    /** Tests admission identity and ownership without mixing separate state observations. */
    private boolean valid(State expected) {
        return expected.ready() && state == expected && Thread.currentThread() == expected.owner();
    }
}
