/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.blend;

/**
 * Color operations accepted by the existing backdrop material pipeline.
 * Standard modes combine two straight RGB colors in normalized display space, independently of
 * alpha or the Porter-Duff operator. The five optical responses retain their material-specific
 * behavior and are not general framebuffer blend modes.
 *
 * <p>Shader IDs are explicit and stable across this enum and the shared GLSL blend kernel;
 * neither an ordinal nor an animated parameter may select a new graphics pipeline.</p>
 */
public enum UiBackdropBlendMode {
    NORMAL(0),
    MULTIPLY(1),
    SCREEN(2),
    OVERLAY(3),
    DIFFERENCE(4),
    EXCLUSION(5),
    NEGATIVE(6),
    MONOCHROME(7),
    MONO_NEGATIVE(8),
    DUOTONE(9),
    SOLARIZE(10),
    DARKEN(11),
    LIGHTEN(12),
    COLOR_DODGE(13),
    COLOR_BURN(14),
    HARD_LIGHT(15),
    SOFT_LIGHT(16),
    HUE(17),
    SATURATION(18),
    COLOR(19),
    LUMINOSITY(20);

    private final int shaderId;

    UiBackdropBlendMode(int shaderId) {
        this.shaderId = shaderId;
    }

    /**
     * Returns whether the operation is a standard two-color blend rather than an optical filter.
     * @return true for the 16 standard RGB modes; false for the existing optical responses
     */
    public boolean isStandardColorBlend() {
        return switch (this) {
            case NEGATIVE, MONOCHROME, MONO_NEGATIVE, DUOTONE, SOLARIZE -> false;
            default -> true;
        };
    }

    /** @return stable numeric opcode consumed by the backdrop shader, not the enum ordinal */
    public int shaderId() {
        return shaderId;
    }
}
