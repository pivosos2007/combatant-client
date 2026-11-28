/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.particle;

public final class AmbientParticleMath {
    private AmbientParticleMath() {}

    /** Age is normalized to one fade interval; the full lifetime spans two intervals. */
    public static float spriteAlpha(double age) {
        return (float) Math.max(0, Math.min(age, 2 - age));
    }

    /** Age and lifetime are in seconds. */
    public static float dashAlpha(double age, double life) {
        if (life <= 0 || age <= 0 || age >= life) return 0;
        return smooth(age / 0.1) * smooth((1 - age / life) / 0.38);
    }

    public static float dashWidth(float t, float belly) {
        float remaining = 1 - t;
        return smooth(t / Math.max(0.02f, belly)) * (0.16f + 0.84f * remaining * remaining);
    }

    public static float headGlow(float t) {
        float x = Math.max(0, 1 - t / 0.55f);
        return x * x;
    }

    private static float smooth(double t) {
        float x = (float) Math.max(0, Math.min(1, t));
        return x * x * (3 - 2 * x);
    }
}
