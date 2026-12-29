/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer;

/**
 * Thread-local stack for screen-space UI warp while emitting 2D meshes.
 */
public enum RenderWarpStack {
    ;
    private static final int MAX_DEPTH = 16;
    private static final ThreadLocal<State> STATE = ThreadLocal.withInitial(State::new);
    /**
     * Counts active warps across all threads so empty stacks avoid a ThreadLocal lookup during vertex emission.
     */
    private static final java.util.concurrent.atomic.AtomicInteger TOTAL_DEPTH = new java.util.concurrent.atomic.AtomicInteger();
    private static final java.util.concurrent.atomic.AtomicInteger EPOCH = new java.util.concurrent.atomic.AtomicInteger();

    /** Monotonic change marker for the active warp of any thread. */
    public static int epoch() {
        return EPOCH.get();
    }
    /** Primary render thread state, avoiding ThreadLocal map probes on the per-vertex path. */
    private static volatile Thread primaryThread;
    private static volatile State primaryState;

    private static State state() {
        Thread current = Thread.currentThread();
        if (primaryThread == current) {
            State state = primaryState;
            if (state != null) return state;
        }
        State state = STATE.get();
        if (primaryThread == null) {
            synchronized (RenderWarpStack.class) {
                if (primaryThread == null) {
                    primaryState = state;
                    primaryThread = current;
                }
            }
        }
        return state;
    }

    public static RenderWarp current() {
        Thread current = Thread.currentThread();
        if (primaryThread == current) {
            State state = primaryState;
            if (state != null) return state.depth > 0 ? state.stack[state.depth - 1] : RenderWarp.IDENTITY;
        }
        if (TOTAL_DEPTH.get() == 0) return RenderWarp.IDENTITY;
        State state = STATE.get();
        return state.depth > 0 ? state.stack[state.depth - 1] : RenderWarp.IDENTITY;
    }

    public static boolean active() {
        return current().active();
    }

    public static Scope push(RenderWarp warp) {
        State state = state();
        if (state.depth >= MAX_DEPTH) {
            throw new IllegalStateException("Render warp stack overflow");
        }
        state.stack[state.depth++] = warp != null ? warp : RenderWarp.IDENTITY;
        TOTAL_DEPTH.incrementAndGet();
        EPOCH.incrementAndGet();
        return new Scope(state);
    }

    public static void pop() {
        State state = state();
        if (state.depth <= 0) {
            throw new IllegalStateException("Render warp stack underflow");
        }
        state.stack[--state.depth] = null;
        TOTAL_DEPTH.decrementAndGet();
        EPOCH.incrementAndGet();
    }

    private static final class State {
        private final RenderWarp[] stack = new RenderWarp[MAX_DEPTH];
        private int depth;
    }

    public static final class Scope implements AutoCloseable {
        private final State state;
        private boolean closed;

        private Scope(State state) {
            this.state = state;
        }

        @Override
        public void close() {
            if (closed) return;
            if (state.depth <= 0) {
                throw new IllegalStateException("Render warp scope closed after stack was emptied");
            }
            state.stack[--state.depth] = null;
            TOTAL_DEPTH.decrementAndGet();
            EPOCH.incrementAndGet();
            closed = true;
        }
    }

    public static RenderWarpStack.Scope pushPerspectiveWarp(float x,
                                                            float y,
                                                            float width,
                                                            float height,
                                                            float yawDeg,
                                                            float pitchDeg,
                                                            float rollDeg,
                                                            float depth,
                                                            float perspective,
                                                            float scale) {
        return RenderWarpStack.push(RenderWarp.perspective(
                x, y, width, height, yawDeg, pitchDeg, rollDeg, depth, perspective, scale
        ));
    }
}
