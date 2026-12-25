/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.nondraggable.impl.tab;

import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;

public final class TabListVisibility {
    private static final long OPEN_MS = 220L;
    private static final long CLOSE_MS = 170L;
    private static final long MAX_FRAME_GAP_MS = 500L;
    private Object level;
    private Object connection;
    private long lastFrame = -1L;
    private long start;
    private long duration;
    private float from;
    private float target;

    public void reset() {
        level = connection = null;
        lastFrame = -1L;
        start = duration = 0L;
        from = target = 0f;
    }

    /** Returns the eased visual presence for this extraction, not the state of the key binding. */
    public float update(boolean requested, boolean animate, long now, Object level, Object connection) {
        if (level == null || connection == null) {
            reset();
            return 0f;
        }
        if (this.level != level || this.connection != connection || lastFrame < 0L
                || now < lastFrame || now - lastFrame > MAX_FRAME_GAP_MS) {
            reset();
            this.level = level;
            this.connection = connection;
        }
        lastFrame = now;
        float next = requested ? 1f : 0f;
        if (!animate) {
            from = target = next;
            duration = 0L;
            return next;
        }
        float current = sample(now);
        if (next != target) {
            from = current;
            target = next;
            start = now;
            duration = Math.max(1L, Math.round((requested ? OPEN_MS : CLOSE_MS) * Math.abs(next - current)));
        }
        return current;
    }

    private float sample(long now) {
        if (duration == 0L || now - start >= duration) return target;
        return ScalarInterpolation.lerpClampedNativePrecision(from, target,
                Easing.SMOOTHSTEP.applyClampedIeee((now - start) / (float) duration));
    }
}
