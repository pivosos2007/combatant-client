/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

/** A single primary press recognizer. The dispatcher owns capture, admission and cancellation. */
public final class UiPointerGesture {
    /** Logical pixel slop; zero hold duration disables hold and repeat. At least one outcome is required. */
    public record Policy(float slop, long holdNanos, boolean tap, boolean drag, boolean captureDescendants,
                         long repeatNanos) {
        public Policy(float slop, long holdNanos, boolean tap, boolean drag) {
            this(slop, holdNanos, tap, drag, false, 0L);
        }

        public Policy(float slop, long holdNanos, boolean tap, boolean drag, boolean captureDescendants) {
            this(slop, holdNanos, tap, drag, captureDescendants, 0L);
        }

        public Policy {
            if (!Float.isFinite(slop) || slop < 0 || holdNanos < 0 || repeatNanos < 0
                    || repeatNanos > 0 && holdNanos == 0
                    || !(tap || drag || holdNanos > 0)) throw new IllegalArgumentException("Invalid gesture policy");
        }
    }

    enum Transition { NONE, DRAG_BEGIN, DRAG_UPDATE, HOLD, HOLD_REPEAT, TAP, DRAG_END, CANCEL }
    private enum State { PENDING, DRAGGING, HELD, SUPPRESSED, FINISHED }

    private final Policy policy;
    private final float startX, startY;
    private final long pressedAt;
    private float x, y;
    private long nextRepeatAt;
    private State state = State.PENDING;

    UiPointerGesture(Policy policy, float x, float y, long now) {
        this.policy = java.util.Objects.requireNonNull(policy);
        if (!Float.isFinite(x) || !Float.isFinite(y)) throw new IllegalArgumentException("Invalid gesture position");
        startX = this.x = x;
        startY = this.y = y;
        pressedAt = now;
    }

    float startX() { return startX; }
    float startY() { return startY; }
    float x() { return x; }
    float y() { return y; }
    boolean dragging() { return state == State.DRAGGING; }
    boolean capturesDescendants() { return policy.captureDescendants(); }
    long elapsed(long now) { return Math.max(0L, now - pressedAt); }

    /** Crossing slop wins over a simultaneously observed hold deadline. No late tap after slop. */
    Transition advance(float nextX, float nextY, long now, boolean boundsChanged) {
        if (state == State.FINISHED) return Transition.NONE;
        if (!Float.isFinite(nextX) || !Float.isFinite(nextY) || now - pressedAt < 0) {
            state = State.FINISHED;
            return Transition.CANCEL;
        }
        boolean moved = x != nextX || y != nextY || boundsChanged;
        x = nextX; y = nextY;
        if (state == State.DRAGGING) return moved ? Transition.DRAG_UPDATE : Transition.NONE;
        if (state == State.HELD) {
            if (policy.repeatNanos() > 0 && now >= nextRepeatAt) {
                nextRepeatAt = now > Long.MAX_VALUE - policy.repeatNanos()
                        ? Long.MAX_VALUE : now + policy.repeatNanos();
                return Transition.HOLD_REPEAT;
            }
            return Transition.NONE;
        }
        if (state != State.PENDING) return Transition.NONE;
        double dx = (double) x - startX, dy = (double) y - startY;
        if (dx * dx + dy * dy > (double) policy.slop() * policy.slop()) {
            state = policy.drag() ? State.DRAGGING : State.SUPPRESSED;
            return policy.drag() ? Transition.DRAG_BEGIN : Transition.NONE;
        }
        if (policy.holdNanos() != 0 && elapsed(now) >= policy.holdNanos()) {
            state = State.HELD;
            if (policy.repeatNanos() > 0) {
                nextRepeatAt = now > Long.MAX_VALUE - policy.repeatNanos()
                        ? Long.MAX_VALUE : now + policy.repeatNanos();
            }
            return Transition.HOLD;
        }
        return Transition.NONE;
    }

    /** Advance with the actual release position before calling finish. */
    Transition finish(boolean overOrigin) {
        State prior = state;
        state = State.FINISHED;
        return switch (prior) {
            case DRAGGING -> Transition.DRAG_END;
            case PENDING -> policy.tap() && overOrigin ? Transition.TAP : Transition.CANCEL;
            case SUPPRESSED -> Transition.CANCEL;
            case HELD, FINISHED -> Transition.NONE;
        };
    }
}
