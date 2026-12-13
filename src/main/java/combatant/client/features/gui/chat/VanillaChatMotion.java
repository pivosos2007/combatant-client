/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;

public final class VanillaChatMotion {
    private static final long MESSAGE_MS = 150L;
    private static final long INPUT_MS = 170L;
    private Object connection;
    private long lastArrival = -1L;

    public void clear() {
        connection = null;
        lastArrival = -1L;
    }

    public void synchronize(Object connection) {
        if (this.connection != connection) {
            clear();
            this.connection = connection;
        }
    }

    public void arrived(long now) {
        lastArrival = now;
    }

    /** Offset in unscaled chat-local units, applied before drawing or capturing text. */
    public float messageOffset(long now, int lineHeight, boolean scrolled) {
        if (scrolled || lastArrival < 0L || now < lastArrival || lineHeight <= 0) return 0f;
        float progress = ScalarInterpolation.clampUnitIeee((now - lastArrival) / (float) MESSAGE_MS);
        return lineHeight * 0.8f * (1f - progress);
    }

    /** Offset in logical GUI pixels; negative values are the small overshoot above the resting position. */
    public static int inputOffset(long elapsedMs) {
        return Math.round(8f * (1f - Easing.OUT_BACK.applyClampedIeee(elapsedMs / (float) INPUT_MS)));
    }
}
