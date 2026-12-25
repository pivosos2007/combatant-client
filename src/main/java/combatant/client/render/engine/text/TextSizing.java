/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

/**
 * Converts logical text sizes to dimensionless renderer scales relative to an 18-unit reference.
 * This conversion does not select an atlas or apply framebuffer pixel density; it is not a glyph
 * advance, cap height or line height measurement.
 */
public final class TextSizing {
    public static final float REFERENCE_SIZE = 18.0f;
    public static final float MIN_SIZE = 0.18f;

    private TextSizing() {
    }

    /**
     * Clamps a finite logical size to at least {@link #MIN_SIZE} and divides by the reference size.
     * Non-finite input selects unit scale; finite values have no explicit upper bound.
     */
    public static float scaleForSize(float size) {
        if (!Float.isFinite(size)) return 1.0f;
        return Math.max(MIN_SIZE, size) / REFERENCE_SIZE;
    }

    /** Double-precision variant of the same size policy; the constants retain their float values. */
    public static double scaleForSize(double size) {
        if (!Double.isFinite(size)) return 1.0;
        return Math.max(MIN_SIZE, size) / REFERENCE_SIZE;
    }

    /**
     * Converts a finite scale, clamped to at least 0.01, back to logical size.
     * Non-finite input selects the reference size. Float rounding and the lower clamps mean
     * this is not an exact inverse for all inputs; very large finite scales can overflow.
     */
    public static float sizeForScale(float scale) {
        if (!Float.isFinite(scale)) return REFERENCE_SIZE;
        return Math.max(0.01f, scale) * REFERENCE_SIZE;
    }
}
