/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.animation;

import combatant.client.runtime.animation.easing.Easing;

import java.util.Locale;

public enum UiEasing {
    LINEAR(Easing.LINEAR),
    SMOOTHSTEP(Easing.SMOOTHSTEP),
    EASE_IN_CUBIC(Easing.IN_CUBIC),
    EASE_OUT_CUBIC(Easing.OUT_CUBIC),
    EASE_IN_OUT_CUBIC(Easing.IN_OUT_CUBIC),
    EASE_OUT_BACK(Easing.OUT_BACK),
    EASE_IN_BACK(Easing.IN_BACK);

    private final Easing curve;

    UiEasing(Easing curve) {
        this.curve = curve;
    }

    public static UiEasing parse(String value) {
        if (value == null || value.isBlank()) return EASE_OUT_CUBIC;
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "linear" -> LINEAR;
            case "smooth", "smoothstep" -> SMOOTHSTEP;
            case "in-cubic", "ease-in-cubic" -> EASE_IN_CUBIC;
            case "out-cubic", "ease-out-cubic" -> EASE_OUT_CUBIC;
            case "in-out-cubic", "ease-in-out-cubic" -> EASE_IN_OUT_CUBIC;
            case "out-back", "ease-out-back" -> EASE_OUT_BACK;
            case "in-back", "ease-in-back" -> EASE_IN_BACK;
            default -> EASE_OUT_CUBIC;
        };
    }

    public Easing curve() { return curve; }

    public float apply(float t) {
        return Float.isNaN(t) ? t : curve.apply(Math.max(0f, Math.min(1f, t)));
    }
}
