/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.shockwave;

import combatant.client.runtime.animation.interpolation.ScalarInterpolation;

public final class RippleAnimation {
    private RippleAnimation() {}

    /** Effect-specific setting names; sampling is provided by the common animation engine. */
    public enum Easing {
        LINEAR(combatant.client.runtime.animation.easing.Easing.LINEAR),
        ELASTIC(combatant.client.runtime.animation.easing.Easing.OUT_ELASTIC),
        BACK_OUT(combatant.client.runtime.animation.easing.Easing.OUT_BACK);

        private final combatant.client.runtime.animation.easing.Easing curve;

        Easing(combatant.client.runtime.animation.easing.Easing curve) {
            this.curve = curve;
        }
    }

    public static float radius(float progress, Easing easing) {
        float t = ScalarInterpolation.clampUnitIeee(progress);
        if (t == 0.0f || t == 1.0f) return t;
        return easing.curve.applyClampedIeee(t);
    }

    public static float envelope(float progress) {
        float rise = combatant.client.runtime.animation.easing.Easing.SMOOTHSTEP
                .applyClampedIeee(progress / 0.18f);
        return rise * ScalarInterpolation.clampUnitIeee((1.0f - progress) / 0.30f);
    }
}
