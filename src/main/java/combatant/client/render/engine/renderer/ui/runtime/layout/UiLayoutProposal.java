/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.layout;

/**
 * Available logical border-box size on each axis. Positive infinity requests intrinsic sizing;
 * zero is a definite size. Explicit style dimensions and minimums may exceed the proposal.
 * The proposal is not an assigned rectangle, clip or guarantee of the measured extent.
 * Each axis is validated independently; positive infinity is the only non-finite value accepted.
 *
 * @param width proposed horizontal extent in logical pixels, or positive infinity
 * @param height proposed vertical extent in logical pixels, or positive infinity
 */
public record UiLayoutProposal(float width, float height) {
    public static final float UNBOUNDED = Float.POSITIVE_INFINITY;
    public static final UiLayoutProposal INTRINSIC = new UiLayoutProposal(UNBOUNDED, UNBOUNDED);

    /**
     * Normalizes signed zero and validates both axes.
     * @throws IllegalArgumentException for NaN, negative infinity or a negative extent
     */
    public UiLayoutProposal {
        width = requireAxis(width);
        height = requireAxis(height);
    }

    /** @return whether the horizontal proposal is finite, including zero */
    public boolean widthDefinite() { return Float.isFinite(width); }
    /** @return whether the vertical proposal is finite, including zero */
    public boolean heightDefinite() { return Float.isFinite(height); }

    static float requireAxis(float value) {
        if (!(value >= 0.0f)) throw new IllegalArgumentException("Invalid layout proposal: " + value);
        return value == 0.0f ? 0.0f : value;
    }
}
