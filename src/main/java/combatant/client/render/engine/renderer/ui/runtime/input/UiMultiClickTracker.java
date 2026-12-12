/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

/** Owner-local, one-shot sequence of completed clicks; no input polling or global registry. */
final class UiMultiClickTracker {
    static final long WINDOW_NANOS = 400_000_000L;
    private static final float SLOP = 4f;
    private Object identity;
    private float x;
    private long release;
    private int count;

    static boolean withinSlop(float first, float next) {
        return Float.isFinite(first) && Float.isFinite(next) && Math.abs(first - next) <= SLOP;
    }

    /** Consumes the predecessor even when it does not match the next press. */
    int begin(Object exactIdentity, float pressX, long now) {
        long elapsed = now - release;
        int next = identity != null && identity == exactIdentity && elapsed >= 0
                && elapsed <= WINDOW_NANOS && withinSlop(x, pressX) ? count + 1 : 1;
        reset();
        return next;
    }

    void complete(Object exactIdentity, float pressX, long now, int clicks) {
        reset();
        if (exactIdentity == null || !Float.isFinite(pressX) || clicks < 1 || clicks >= 3) return;
        identity = exactIdentity;
        x = pressX;
        release = now;
        count = clicks;
    }

    void expire(long now) {
        if (identity != null && (now - release < 0 || now - release > WINDOW_NANOS)) reset();
    }

    void reset() { identity = null; count = 0; }
}
