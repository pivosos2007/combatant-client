/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.runtime.task.TaskScope;
import combatant.client.util.logging.DebugLog;

import java.util.ArrayList;
import java.util.Objects;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RunnableFuture;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Persistent, single-owner lanes for UI V8 isolates. */
final class UiScriptWorkerPool {
    private static final int BACKGROUND_LANES = Math.min(2, Math.max(1, Runtime.getRuntime().availableProcessors() / 4));
    private static final int QUEUE_CAPACITY = 128;
    private static final int OWNER_ACK_RESERVE = 16;
    private static final AtomicInteger NEXT_LANE = new AtomicInteger();
    private static final AtomicLong V8_PRESSURE_PUBLISHED = new AtomicLong();
    private static final Lane[] LANES = createLanes();
    private static volatile boolean shuttingDown;

    private UiScriptWorkerPool() { }

    static int selectLane() {
        return Math.floorMod(NEXT_LANE.getAndIncrement(), BACKGROUND_LANES);
    }

    static int interactiveLane() {
        return BACKGROUND_LANES;
    }

    static boolean submit(int lane, Runnable task) {
        Lane target = LANES[lane];
        if (shuttingDown || target.failed) return false;
        try {
            // FutureTask contains task failures instead of terminating the isolate's owner thread.
            target.executor.submit(task);
            return true;
        } catch (RejectedExecutionException ignored) {
            return false;
        }
    }

    static boolean submit(int lane, TaskScope scope, Consumer<TaskScope.Task> work) {
        return submitScoped(lane, scope, work, false);
    }

    /** Owner decisions occupy reserved admission capacity but retain FIFO order with visual work. */
    static boolean submitOwnerDecision(int lane, TaskScope scope, Consumer<TaskScope.Task> work) {
        return submitScoped(lane, scope, work, true);
    }

    private static boolean submitScoped(int lane, TaskScope scope, Consumer<TaskScope.Task> work, boolean decision) {
        Lane target = LANES[lane];
        if (shuttingDown || target.failed) return false;
        try {
            scope.submit(decision ? target.ownerDecisions : target.executor, work);
            return true;
        } catch (RejectedExecutionException ignored) {
            return false;
        }
    }

    static UiScriptEngine.Instance openInstance(int lane, BooleanSupplier alive) {
        return openInstance(lane, alive, null);
    }

    /** The retry callback runs after a lane turn when a rejected decision requests retry. */
    static UiScriptEngine.Instance openInstance(int lane, BooleanSupplier alive, Runnable retryOwnerDecision) {
        return LANES[lane].openInstance(alive, retryOwnerDecision);
    }

    /** Retires the exact instance on its lane and removes its retry registration. */
    static void retireInstance(int lane, UiScriptEngine.Instance instance) {
        LANES[lane].retireInstance(instance);
    }

    /** Wake an idle lane after an owner decision failed admission; a busy lane retries on drain. */
    static void requestOwnerDecisionRetry(int lane) {
        Lane target = LANES[lane];
        if (shuttingDown || target.failed) return;
        target.ownerRetryPending.set(true);
        target.invalidate();
    }

    /** Coalesce disposal requests; a full queue already guarantees another owner-side sweep. */
    static void invalidate(int lane) { LANES[lane].invalidate(); }

    private static void publishV8Pressure() {
        long pressure = UiScriptMemoryAdmission.V8_SHARED.pressureEpoch();
        long previous = V8_PRESSURE_PUBLISHED.get();
        if (pressure <= previous || !V8_PRESSURE_PUBLISHED.compareAndSet(previous, pressure)) return;
        // Never start an unused lane solely to reclaim memory.
        for (Lane lane : LANES) if (lane.owner != null && !lane.failed) lane.invalidate();
    }

    /** Only at process exit: wait for both the executor and the owner-affine native cleanup. */
    static boolean shutdown() {
        shuttingDown = true;
        for (Lane lane : LANES) lane.executor.shutdown();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        boolean drained = true;
        try {
            for (Lane lane : LANES) {
                long remaining = Math.max(0L, deadline - System.nanoTime());
                if (!lane.executor.awaitTermination(remaining, TimeUnit.NANOSECONDS)) {
                    drained = false;
                    continue;
                }
                Thread owner = lane.owner;
                remaining = deadline - System.nanoTime();
                if (owner != null && remaining > 0) TimeUnit.NANOSECONDS.timedJoin(owner, remaining);
                if (lane.failed || (owner != null && owner.isAlive())) drained = false;
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
        return drained;
    }

    private static final class OwnerDecisionTask<T> extends FutureTask<T> {
        OwnerDecisionTask(Runnable work, T result) { super(work, result); }
        OwnerDecisionTask(Callable<T> work) { super(work); }
    }

    /** All queued work shares one FIFO; ordinary work cannot consume the ACK reserve. */
    private static final class LaneQueue extends ArrayBlockingQueue<Runnable> {
        LaneQueue() { super(QUEUE_CAPACITY + OWNER_ACK_RESERVE); }

        @Override public synchronized boolean offer(Runnable work) {
            if (!(work instanceof OwnerDecisionTask<?>) && size() >= QUEUE_CAPACITY) return false;
            return super.offer(work);
        }
    }

    /** Tags TaskScope's actual FutureTask, so cancellation and executor.purge see the same future. */
    private static final class OwnerDecisionExecutor extends AbstractExecutorService {
        private final ThreadPoolExecutor lane;

        OwnerDecisionExecutor(ThreadPoolExecutor lane) { this.lane = lane; }

        @Override protected <T> RunnableFuture<T> newTaskFor(Runnable work, T value) {
            return new OwnerDecisionTask<>(work, value);
        }

        @Override protected <T> RunnableFuture<T> newTaskFor(Callable<T> work) {
            return new OwnerDecisionTask<>(work);
        }

        @Override public void execute(Runnable work) { lane.execute(work); }
        @Override public void shutdown() { lane.shutdown(); }
        @Override public List<Runnable> shutdownNow() { return lane.shutdownNow(); }
        @Override public boolean isShutdown() { return lane.isShutdown(); }
        @Override public boolean isTerminated() { return lane.isTerminated(); }
        @Override public boolean awaitTermination(long time, TimeUnit unit) throws InterruptedException {
            return lane.awaitTermination(time, unit);
        }
    }

    private record OwnedInstance(UiScriptEngine.Instance instance, BooleanSupplier alive,
                                 Runnable retryOwnerDecision) { }

    private static Lane[] createLanes() {
        Lane[] lanes = new Lane[BACKGROUND_LANES + 1];
        for (int i = 0; i < lanes.length; i++) lanes[i] = new Lane(i);
        return lanes;
    }

    private static final class Lane {
        private final int index;
        private final ThreadPoolExecutor executor;
        private final AbstractExecutorService ownerDecisions;
        private final ArrayList<OwnedInstance> instances = new ArrayList<>();
        private final AtomicBoolean invalidationPending = new AtomicBoolean();
        private final AtomicBoolean ownerRetryPending = new AtomicBoolean();
        private UiScriptEngine engine;
        private long enginePressureEpoch;
        private int retryCursor;
        private volatile Thread owner;
        private volatile boolean failed;

        private Lane(int index) {
            this.index = index;
            executor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
                    new LaneQueue(), this::newOwner,
                    new ThreadPoolExecutor.AbortPolicy()) {
                @Override protected void beforeExecute(Thread thread, Runnable task) {
                    super.beforeExecute(thread, task);
                    sweep();
                }

                @Override protected void afterExecute(Runnable task, Throwable failure) {
                    try {
                        reportTaskFailure(task, failure);
                        sweep();
                        retryOwnerDecisions();
                        publishV8Pressure();
                    } finally {
                        super.afterExecute(task, failure);
                    }
                }
            };
            ownerDecisions = new OwnerDecisionExecutor(executor);
        }

        private synchronized Thread newOwner(Runnable worker) {
            // A replacement thread cannot inherit V8 handles from a dead owner.
            if (owner != null) {
                failed = true;
                return null;
            }
            Thread thread = new Thread(() -> {
                try {
                    worker.run();
                } catch (RuntimeException | Error failure) {
                    failed = true;
                    throw failure;
                } finally {
                    if (!shuttingDown) failed = true;
                    try {
                        closeOwnedResources();
                    } catch (RuntimeException | Error failure) {
                        failed = true;
                        throw failure;
                    }
                }
            }, "Combatant-UI-V8-" + index);
            thread.setDaemon(true);
            owner = thread;
            return thread;
        }

        private UiScriptEngine.Instance openInstance(BooleanSupplier alive, Runnable retryOwnerDecision) {
            if (Thread.currentThread() != owner) throw new IllegalStateException("UI instance opened outside its lane");
            Objects.requireNonNull(alive);
            if (failed || shuttingDown || !alive.getAsBoolean()) throw new RejectedExecutionException("UI owner unavailable");
            if (engine == null) {
                engine = UiScriptEngineProvider.javet();
                enginePressureEpoch = UiScriptMemoryAdmission.V8_SHARED.pressureEpoch();
            }
            UiScriptEngine.Instance instance = engine.openInstance();
            instances.add(new OwnedInstance(instance, alive, retryOwnerDecision));
            return instance;
        }

        private void reportTaskFailure(Runnable task, Throwable failure) {
            if (failure == null && task instanceof Future<?> future && future.isDone() && !future.isCancelled()) {
                try {
                    future.get();
                } catch (CancellationException ignored) {
                    return;
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (ExecutionException execution) {
                    failure = execution.getCause();
                }
            }
            if (failure != null) DebugLog.error("[Javet] UI lane {} task failed", index, failure);
        }

        private void invalidate() {
            if (shuttingDown || !invalidationPending.compareAndSet(false, true)) return;
            try {
                // A wakeup is needed only for an idle lane. Rejection by a full queue is safe:
                // beforeExecute/afterExecute will observe the pending flag on the owner thread.
                executor.submit(() -> {});
            } catch (RejectedExecutionException ignored) {
                // Shutdown closes all instances on the owner; a full live queue drains normally.
            }
        }

        private void sweep() {
            if (invalidationPending.get() && invalidationPending.getAndSet(false)) {
                // TaskScope.close() cancels queued FutureTasks but ThreadPoolExecutor does not
                // remove them automatically. Reclaim capacity before another visual revision runs.
                executor.purge();
            }
            var iterator = instances.iterator();
            while (iterator.hasNext()) {
                OwnedInstance owned = iterator.next();
                boolean alive;
                try {
                    alive = owned.alive.getAsBoolean();
                } catch (RuntimeException failure) {
                    DebugLog.error("[Javet] UI lane {} owner predicate failed", index, failure);
                    alive = false;
                }
                if (!alive) {
                    iterator.remove();
                    closeInstance(owned);
                }
            }
            if (engine != null && instances.isEmpty()
                    && enginePressureEpoch != UiScriptMemoryAdmission.V8_SHARED.pressureEpoch()) {
                closeEngine();
            }
        }

        private void retryOwnerDecisions() {
            if (failed || shuttingDown || !ownerRetryPending.getAndSet(false) || instances.isEmpty()) return;
            int count = instances.size();
            int start = retryCursor % count;
            retryCursor = start + 1;
            int index = start;
            for (int i = 0; i < count; i++) {
                OwnedInstance owned = instances.get(index);
                if (owned.retryOwnerDecision != null) owned.retryOwnerDecision.run();
                if (++index == count) index = 0;
            }
        }

        private void retireInstance(UiScriptEngine.Instance instance) {
            if (Thread.currentThread() != owner) throw new IllegalStateException("UI instance retired outside its lane");
            for (int i = 0; i < instances.size(); i++) {
                if (instances.get(i).instance == instance) {
                    closeInstance(instances.remove(i));
                    return;
                }
            }
        }

        private void closeInstance(OwnedInstance owned) {
            try {
                owned.instance.close();
            } catch (RuntimeException | Error failure) {
                failed = true;
                DebugLog.error("[Javet] UI lane {} instance cleanup failed", index, failure);
            }
        }

        private void closeOwnedResources() {
            try {
                for (OwnedInstance owned : instances) closeInstance(owned);
            } finally {
                instances.clear();
                closeEngine();
            }
        }

        private void closeEngine() {
            if (engine == null) return;
            try {
                engine.close();
            } catch (RuntimeException | Error failure) {
                failed = true;
                DebugLog.error("[Javet] UI lane {} isolate cleanup failed", index, failure);
            } finally {
                engine = null;
            }
        }
    }
}
