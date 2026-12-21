/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.appleskin;

public final class FoodSyncLogic {
    public static final float MAX_SATURATION = 20.0f;
    public static final float MAX_EXHAUSTION = 40.0f;

    private FoodSyncLogic() { }

    public static float sanitizeSaturation(float value) {
        if (!Float.isFinite(value) || value < 0.0f) return Float.NaN;
        return Math.min(value, MAX_SATURATION);
    }

    public static float sanitizeExhaustion(float value) {
        if (!Float.isFinite(value) || value < 0.0f) return Float.NaN;
        return Math.min(value, MAX_EXHAUSTION);
    }

    public static boolean shouldSendSaturation(Float lastSent, float current) {
        return lastSent == null || lastSent.floatValue() != current;
    }

    public static boolean shouldSendExhaustion(Float lastSent, float current) {
        return lastSent == null || Math.abs(lastSent - current) >= 0.01f;
    }
}
