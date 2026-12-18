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
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Dispatches work to the thread that owns Minecraft's active sound Library.
 *
 * <p>Each lifecycle transition publishes a new immutable state. Submitted tasks
 * retain the state observed at admission and execute only on that state's owner
 * while it is still current. Readiness is an observation, not a reservation.
 * Closing invalidates work and completes pending synchronous calls before cleanup;
 * it retains the owner until cleanup completes. The bridge borrows the executor
 * and never shuts it down.
 */
final class SoundThreadBridge {
    private volatile State state = new State(null, null, false);
    /** Submitted synchronous tasks still awaiting a caller outcome, guarded by this monitor. */
    private final Set<FutureTask<?>> pendingCalls = new HashSet<>();

    /**
     * State identity, not record equality, distinguishes successive Library lifetimes.
     * @param executor borrowed executor, null before attachment
     * @param owner Library owner, null when detached or closed
     * @param ready whether the Library is open for task admission
     */
    private record State(Executor executor, Thread owner, boolean ready) {}

    /**
     * Installs a borrowed executor before the Library is opened.
     * @param executor the executor that dispatches work to the Library owner
     * @throws NullPointerException if the executor is null
     * @throws IllegalStateException if the Library is open or closing
     */
    synchronized void attach(Executor executor) {
        Objects.requireNonNull(executor, "executor");
        if (state.owner() != null) throw new IllegalStateException("Cannot replace a live audio executor");
        state = new State(executor, null, false);
    }

    /**
     * Marks the calling thread as the owner after the Library has initialized.
     * Work captured under earlier states is invalidated.
     * @throws IllegalStateException if no executor is attached or the Library is open or closing
     */
    synchronized void opened() {
        State previous = state;
        if (previous.executor() == null) throw new IllegalStateException("Minecraft audio executor is not attached");
        if (previous.owner() != null) throw new IllegalStateException("Audio Library is already open or closing");
        state = new State(previous.executor(), Thread.currentThread(), true);
    }

    /**
     * Invalidates admitted work and resolves unstarted synchronous tasks to their
     * fallback before running cleanup on the current owner. The owner thread is
     * cleared even if cleanup throws; the executor is retained.
     * @param cleanup work that must run while the old native context still exists
     * @throws NullPointerException if cleanup is null
     * @throws IllegalStateException if the Library is not open on the calling thread
     */
    void close(Runnable cleanup) {
        Objects.requireNonNull(cleanup, "cleanup");
        State closing;
        List<FutureTask<?>> invalidatedCalls;
        synchronized (this) {
            State previous = state;
            if (!previous.ready() || previous.owner() != Thread.currentThread()) {
                throw new IllegalStateException("Audio Library cleanup requires an open context on its owning thread");
            }
            closing = new State(previous.executor(), previous.owner(), false);
            state = closing;
            invalidatedCalls = new ArrayList<>(pendingCalls);
            pendingCalls.clear();
        }
        try {
            // State identity is already invalid. Running an unstarted FutureTask now
            // publishes only its fallback, even if the borrowed executor discarded it.
            // A running FutureTask cannot be run twice, including a reentrant close.
            for (FutureTask<?> task : invalidatedCalls) task.run();
            cleanup.run();
        }
        finally {
            synchronized (this) {
                state = new State(closing.executor(), null, false);
            }
        }
    }

    /** Returns an instantaneous readiness observation, not a reservation of the context. */
    boolean isReady() { return state.ready(); }

    /** Returns whether the current thread owns the Library, including during cleanup. */
    boolean isAudioThread() { return Thread.currentThread() == state.owner(); }

    /**
     * Runs an action inline on the owner, or submits it and waits without a timeout.
     *
     * <p>For a submitted action, interruption cancels work that has not claimed
     * execution and returns the fallback. Once execution is claimed, the caller
     * waits for the actual result or failure, restoring its interrupt flag on exit.
     * The audio owner is never interrupted by cancellation. Inline calls retain
     * their normal behavior. Do not hold resources needed by the audio executor;
     * a claimed action has no timeout. Closing resolves unstarted calls without
     * requiring executor progress. If an executor drops work while the Library
     * remains open, a call can still wait indefinitely. Submission failures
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
     * work is refused at admission or skipped at execution. The skip callback
     * runs on the submitting or executing thread, respectively; it must not
     * access native audio state. Executor submission failures propagate and
     * do not invoke the skip callback. An executor that never runs an accepted
     * task cannot deliver the callback.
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
        Runnable guarded = () -> {
            if (!valid(expected)) {
                onSkipped.run();
                return;
            }
            try { action.run(); }
            catch (RuntimeException e) { onError.accept(e); }
        };
        if (Thread.currentThread() == expected.owner()) guarded.run();
        else expected.executor().execute(guarded);
    }

    /** Tests admission identity and ownership without mixing separate state observations. */
    private boolean valid(State expected) {
        return expected.ready() && state == expected && Thread.currentThread() == expected.owner();
    }
}
