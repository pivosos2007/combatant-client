/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
//todo unify with AnimationUtility
package combatant.client.render.effects.shockwave;

public final class RippleAnimation {
    private RippleAnimation() {}

    public enum Easing { LINEAR, ELASTIC, BACK_OUT }

    public static float radius(float progress, Easing easing) {
        float t = Math.clamp(progress, 0.0f, 1.0f);
        if (t == 0.0f || t == 1.0f) return t;
        float q = t - 1.0f;
        return switch (easing) {
            case LINEAR -> t;
            case ELASTIC -> (float) (1.0 + Math.pow(2.0, -10.0 * t)
                    * Math.sin((10.0 * t - 0.75) * (2.0 * Math.PI / 3.0)));
            case BACK_OUT -> 1.0f + q * q * (2.70158f * q + 1.70158f);
        };
    }

    public static float envelope(float progress) {
        float rise = Math.clamp(progress / 0.18f, 0.0f, 1.0f);
        return rise * rise * (3.0f - 2.0f * rise)
                * Math.clamp((1.0f - progress) / 0.30f, 0.0f, 1.0f);
    }
}
