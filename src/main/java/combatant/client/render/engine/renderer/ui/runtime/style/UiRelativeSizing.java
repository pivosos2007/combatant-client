/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.style;

/**
 * Border-box dimensions and bounds relative to the parent's definite inner viewport.
 * A fraction of 1 denotes 100%; UNSET and an indefinite reference leave the property auto.
 * An explicit logical dimension in UiStyle takes precedence over its corresponding fraction.
 */
public record UiRelativeSizing(float width, float height, float minWidth, float minHeight,
                               float maxWidth, float maxHeight) {
    public static final float UNSET = Float.NaN;
    public static final UiRelativeSizing NONE = new UiRelativeSizing(UNSET, UNSET, UNSET, UNSET, UNSET, UNSET);

    public UiRelativeSizing {
        width = checked(width);
        height = checked(height);
        minWidth = checked(minWidth);
        minHeight = checked(minHeight);
        maxWidth = checked(maxWidth);
        maxHeight = checked(maxHeight);
    }

    public static UiRelativeSizing size(float width, float height) {
        return new UiRelativeSizing(width, height, UNSET, UNSET, UNSET, UNSET);
    }

    private static float checked(float value) {
        if (Float.isNaN(value)) return UNSET;
        if (!Float.isFinite(value) || value < 0.0f) throw new IllegalArgumentException("Invalid relative size");
        return value == 0.0f ? 0.0f : value;
    }

    static float resolve(float fraction, float reference, boolean definite, float fallback) {
        if (!definite || Float.isNaN(fraction)) return fallback;
        if (!Float.isFinite(reference) || reference < 0.0f) throw new IllegalArgumentException("Invalid relative size reference");
        double result = (double) fraction * reference;
        if (result > Float.MAX_VALUE) throw new IllegalArgumentException("Relative size overflow");
        return (float) result;
    }
}
