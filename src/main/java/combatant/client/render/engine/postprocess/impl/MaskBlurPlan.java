/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.postprocess.impl;

import combatant.client.render.engine.postprocess.EffectResolutionPolicy;
import java.util.List;

/** Pass radii are in destination texels; the public effect radius is in framebuffer pixels. */
public record MaskBlurPlan(int width, int height, boolean outline, List<Pass> passes) {
    public static MaskBlurPlan create(int width, int height, float radius, boolean outline) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("mask extent");
        float r = Float.isFinite(radius) ? Math.max(0.0f, Math.min(radius, 63.0f)) : 0.0f;
        if (outline) {
            return new MaskBlurPlan(width, height, true, List.of(
                    new Pass(Stage.OUTLINE_HORIZONTAL, r), new Pass(Stage.OUTLINE_VERTICAL, r)));
        }
        EffectResolutionPolicy.Scale scale = r > 24.0f ? EffectResolutionPolicy.Scale.QUARTER
                : r > 6.0f ? EffectResolutionPolicy.Scale.HALF : EffectResolutionPolicy.Scale.FULL;
        EffectResolutionPolicy resolution = scale == EffectResolutionPolicy.Scale.FULL
                ? EffectResolutionPolicy.FULL
                : new EffectResolutionPolicy(scale, EffectResolutionPolicy.Reconstruction.LINEAR);
        int w = resolution.reducedExtent(width);
        int h = resolution.reducedExtent(height);
        float rx = resolution.scaledRadius(r, width, w);
        float ry = resolution.scaledRadius(r, height, h);
        if (w == width && h == height) {
            return new MaskBlurPlan(w, h, false, List.of(
                    new Pass(Stage.GLOW_FROM_MASK, rx), new Pass(Stage.GLOW_VERTICAL, ry)));
        }
        return new MaskBlurPlan(w, h, false, List.of(
                new Pass(Stage.DOWNSAMPLE, 0.0f), new Pass(Stage.GLOW_HORIZONTAL, rx),
                new Pass(Stage.GLOW_VERTICAL, ry)));
    }

    public record Pass(Stage stage, float radius) {}

    public enum Stage {
        DOWNSAMPLE(0, 0, 0),
        GLOW_FROM_MASK(1, 1, 0),
        GLOW_HORIZONTAL(2, 1, 0),
        GLOW_VERTICAL(2, 0, 1),
        OUTLINE_HORIZONTAL(3, 1, 0),
        OUTLINE_VERTICAL(4, 0, 1);

        private final int shaderId;
        private final int dx;
        private final int dy;

        Stage(int shaderId, int dx, int dy) {
            this.shaderId = shaderId;
            this.dx = dx;
            this.dy = dy;
        }

        public int shaderId() { return shaderId; }
        public int dx() { return dx; }
        public int dy() { return dy; }
    }
}
