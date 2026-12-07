/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.runtime.task.TaskScope;
import java.util.ArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A small set of persistent, single-threaded lanes for UI V8 isolates.
 *
 * <p>An isolate is always accessed from the same lane. Each runtime uses a
 * mailbox and therefore has at most one queued/in-flight task, rather than
 * accumulating one JS evaluation for every rendered frame.</p>
 */
final class UiScriptWorkerPool {
    private static final int BACKGROUND_LANES = Math.min(2, Math.max(1, Runtime.getRuntime().availableProcessors() / 4));
    private static final int LANES = BACKGROUND_LANES + 1;
    private static final int QUEUE_CAPACITY = 128;
    private static final AtomicInteger NEXT_LANE = new AtomicInteger();
    private static final ThreadPoolExecutor[] EXECUTORS = createExecutors();
    private static final UiScriptEngine[] ENGINES = new UiScriptEngine[LANES];
    private static final ArrayList<ArrayList<OwnedInstance>> INSTANCES = createInstanceLists();
    private static volatile boolean shuttingDown;

    private UiScriptWorkerPool() {
    }

    static int selectLane() {
        return Math.floorMod(NEXT_LANE.getAndIncrement(), BACKGROUND_LANES);
    }

    static int interactiveLane() {
        return BACKGROUND_LANES;
    }

    static boolean submit(int lane, Runnable task) {
        if (shuttingDown) return false;
        try {
            EXECUTORS[lane].execute(task);
            return true;
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // The render thread never waits for capacity. A subsequent frame retries.
            return false;
        }
    }

    static boolean submit(int lane, TaskScope scope, Consumer<TaskScope.Task> work) {
        if (shuttingDown) return false;
        try {
            scope.submit(EXECUTORS[lane], work);
            return true;
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            return false;
        }
    }

    static UiScriptEngine.Instance openInstance(int lane, BooleanSupplier alive) {
        if (ENGINES[lane] == null) ENGINES[lane] = UiScriptEngineProvider.javet();
        UiScriptEngine.Instance instance = ENGINES[lane].openInstance();
        INSTANCES.get(lane).add(new OwnedInstance(instance, alive));
        return instance;
    }

    private static void sweep(int lane) {
        var iterator = INSTANCES.get(lane).iterator();
        while (iterator.hasNext()) {
            OwnedInstance owned = iterator.next();
            if (!owned.alive.getAsBoolean()) {
                try { owned.instance.close(); }
                finally { iterator.remove(); }
            }
        }
    }

    /** A full queue already guarantees another sweep; disposal cannot be dropped with a visual task. */
    static void invalidate(int lane) { submit(lane, () -> {}); }

    private record OwnedInstance(UiScriptEngine.Instance instance, BooleanSupplier alive) { }

    /**
     * Drain then close V8 isolates on their owning lanes before native unload.
     * Called exclusively at process shutdown, never during a render frame.
     */
    static boolean shutdown() {
        shuttingDown = true;
        boolean scheduled = true;
        for (int lane = 0; lane < LANES; lane++) {
            int index = lane;
            ThreadPoolExecutor executor = EXECUTORS[lane];
            executor.prestartCoreThread();
            boolean accepted;
            try {
                accepted = executor.getQueue().offer(() -> {
                    for (OwnedInstance owned : INSTANCES.get(index)) {
                        try { owned.instance.close(); } catch (Throwable ignored) { }
                    }
                    INSTANCES.get(index).clear();
                    if (ENGINES[index] != null) ENGINES[index].close();
                    ENGINES[index] = null;
                }, 10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                accepted = false;
            }
            scheduled &= accepted;
        }
        for (ThreadPoolExecutor executor : EXECUTORS) executor.shutdown();
        boolean drained = true;
        for (ThreadPoolExecutor executor : EXECUTORS) {
            try {
                if (!executor.awaitTermination(10, TimeUnit.SECONDS)) drained = false;
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                drained = false;
                break;
            }
        }
        return scheduled && drained;
    }

    private static ArrayList<ArrayList<OwnedInstance>> createInstanceLists() {
        ArrayList<ArrayList<OwnedInstance>> result = new ArrayList<>(LANES);
        for (int i = 0; i < LANES; i++) result.add(new ArrayList<>());
        return result;
    }

    private static ThreadPoolExecutor[] createExecutors() {
        ThreadPoolExecutor[] executors = new ThreadPoolExecutor[LANES];
        for (int i = 0; i < LANES; i++) {
            int index = i;
            executors[i] = new ThreadPoolExecutor(
                    1, 1, 0, TimeUnit.MILLISECONDS,
                    new ArrayBlockingQueue<>(QUEUE_CAPACITY),
                    runnable -> {
                        Thread thread = new Thread(runnable, "Combatant-UI-V8-" + index);
                        thread.setDaemon(true);
                        return thread;
                    },
                    new ThreadPoolExecutor.AbortPolicy()
            ) {
                @Override protected void beforeExecute(Thread thread, Runnable task) {
                    super.beforeExecute(thread, task);
                    sweep(index);
                }

                @Override protected void afterExecute(Runnable task, Throwable failure) {
                    // Cancelled TaskScope futures still need to trigger owner-affine disposal.
                    try { sweep(index); }
                    finally { super.afterExecute(task, failure); }
                }
            };
        }
        return executors;
    }
}
