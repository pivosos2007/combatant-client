/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw;

/**
 * Native filter execution profiles. The pyramid depth affects sampling cost and the
 * relationship between tap offset and blur radius; it is not compositing opacity.
 * FINE uses two full-resolution separable Gaussian passes rather than a pyramid.
 * @see UiBlurSpec
 */
public enum UiBlurQuality {
    LOW(0, 2),
    MEDIUM(1, 3),
    HIGH(2, 3),
    ULTRA(3, 5),
    LIQUID_GLASS(4, 4),
    FINE(5, 1);

    /** Maximum Gaussian standard deviation, in source pixels, for FINE. */
    public static final float FINE_MAX_SIGMA_PX = 4f;

    public static final UiBlurQuality DEFAULT = MEDIUM;
    public static final UiBlurQuality GLASS = LIQUID_GLASS;
    public static final float DEFAULT_OFFSET_PX = 1.0f;
    public static final float GLASS_OFFSET_PX = 1.15f;

    public final int id;
    /** Number of downsample levels; FINE has no pyramid and uses its dedicated two-pass path. */
    public final int iterations;

    UiBlurQuality(int id, int iterations) {
        this.id = id;
        this.iterations = iterations;
    }

}
