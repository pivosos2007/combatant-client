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
 * The recursive measurement path uses primitive limits rather than allocating proposals per node.
 */
public record UiLayoutProposal(float width, float height) {
    public static final float UNBOUNDED = Float.POSITIVE_INFINITY;
    public static final UiLayoutProposal INTRINSIC = new UiLayoutProposal(UNBOUNDED, UNBOUNDED);

    public UiLayoutProposal {
        width = requireAxis(width);
        height = requireAxis(height);
    }

    public boolean widthDefinite() { return Float.isFinite(width); }
    public boolean heightDefinite() { return Float.isFinite(height); }

    static float requireAxis(float value) {
        if (!(value >= 0.0f)) throw new IllegalArgumentException("Invalid layout proposal: " + value);
        return value == 0.0f ? 0.0f : value;
    }
}
