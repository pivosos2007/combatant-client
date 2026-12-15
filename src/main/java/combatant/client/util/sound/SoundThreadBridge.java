/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.util.sound;

import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Dispatches work to the thread that owns Minecraft's active sound Library.
 *
 * <p>Each attachment, opening and closing advances a generation. Tasks check
 * their captured generation and the executing thread before invoking user code.
 * The executor, owner thread and readiness flag are published separately;
 * callers must serialize lifecycle transitions rather than treat readiness as
 * an atomic reservation. The bridge does not own or shut down the executor.
 */
final class SoundThreadBridge {
    private volatile Executor executor;
    private volatile Thread audioThread;
    private volatile boolean ready;
    private final AtomicLong generation = new AtomicLong();

    /**
     * Installs a borrowed executor before the Library is opened.
     * @param executor the executor that dispatches work to the Library owner
     * @throws NullPointerException if the executor is null
     * @throws IllegalStateException if the Library is marked ready
     */
    void attach(Executor executor) {
        Objects.requireNonNull(executor, "executor");
        if (ready) throw new IllegalStateException("Cannot replace a live audio executor");
        this.executor = executor;
        generation.incrementAndGet();
    }

    /**
     * Marks the calling thread as the owner after the Library has initialized.
     * Work captured under earlier generations is invalidated.
     * @throws IllegalStateException if no executor has been attached
     */
    void opened() {
        if (executor == null) throw new IllegalStateException("Minecraft audio executor is not attached");
        audioThread = Thread.currentThread();
        generation.incrementAndGet();
        ready = true;
    }

    /**
     * Invalidates admitted work before running cleanup on the current owner.
     * The owner thread is cleared even if cleanup throws; the executor is retained.
     * @param cleanup work that must run while the old native context still exists
     * @throws NullPointerException if cleanup is null
     * @throws IllegalStateException if called from a thread other than the owner
     */
    void close(Runnable cleanup) {
        Objects.requireNonNull(cleanup, "cleanup");
        if (audioThread != Thread.currentThread()) {
            throw new IllegalStateException("Audio Library cleanup must run on its owning thread");
        }
        ready = false;
        generation.incrementAndGet();
        try { cleanup.run(); }
        finally { audioThread = null; }
    }

    /** Returns an instantaneous readiness observation, not a reservation of the context. */
    boolean isReady() { return ready && executor != null && audioThread != null; }
    boolean isAudioThread() { return Thread.currentThread() == audioThread; }

    /**
     * Runs an action inline on the owner, or submits it and waits without a timeout.
     *
     * <p>An interrupted wait restores the interrupt flag and returns the fallback,
     * but does not cancel the submitted task. The action may still have effects
     * after the caller returns. Do not call while holding a resource needed by
     * the audio executor. Executor submission failures propagate to the caller.
     *
     * @param action work that requires the current audio context
     * @param fallback result for unavailable or invalidated work, or an interrupted wait
     * @param <T> result type
     * @return the action result or the supplied fallback
     * @throws NullPointerException if the action is null
     * @throws IllegalStateException if a submitted action fails with a checked exception
     */
    <T> T call(Supplier<T> action, T fallback) {
        Objects.requireNonNull(action, "action");
        if (!isReady()) return fallback;
        long expected = generation.get();
        if (isAudioThread()) return valid(expected) ? action.get() : fallback;
        Executor target = executor;
        FutureTask<T> task = new FutureTask<>(() -> valid(expected) ? action.get() : fallback);
        target.execute(task);
        try {
            return task.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return fallback;
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Error error) throw error;
            if (cause instanceof RuntimeException runtime) throw runtime;
            throw new IllegalStateException("Audio task failed", cause);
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
     * @throws NullPointerException if the action is null
     */
    void execute(Runnable action, Consumer<RuntimeException> onError) {
        Objects.requireNonNull(action, "action");
        if (!isReady()) return;
        long expected = generation.get();
        Runnable guarded = () -> {
            if (!valid(expected)) return;
            try { action.run(); }
            catch (RuntimeException e) { onError.accept(e); }
        };
        if (isAudioThread()) guarded.run();
        else executor.execute(guarded);
    }

    /** Checks whether a task may execute on the current thread at this point. */
    private boolean valid(long expected) {
        return isReady() && generation.get() == expected && isAudioThread();
    }
}
