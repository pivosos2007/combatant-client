/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

import java.util.Objects;

/**
 * One spatial paint on the coverage of an isolated group. Shadows contribute ordinary
 * premultiplied color and alpha; glows contribute independent linear RGB light energy.
 * Inner light is restricted to source coverage; outer light is restricted to its complement.
 * Neither light contribution adds alpha. Light is resolved after the shadow/color stack.
 * Positive spread enlarges the selected effect (erodes source coverage for inner effects).
 *
 * @param kind shadow or glow
 * @param placement outside/behind or inside/on the source
 * @param filter logical support and signed spread
 * @param offsetX logical horizontal displacement, positive right
 * @param offsetY logical vertical displacement, positive down
 * @param argb straight display-space paint
 * @param intensity shadow strength in [0, 1], or glow energy in [0, 16]
 */
public record UiSpatialEffect(Kind kind, Placement placement, UiCoverageFilter filter,
                              float offsetX, float offsetY, int argb, float intensity) {
    public static final float MAX_GLOW_INTENSITY = 16f;

    public enum Kind { SHADOW, GLOW }
    public enum Placement { OUTER, INNER }

    public UiSpatialEffect {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(placement, "placement");
        Objects.requireNonNull(filter, "filter");
        if (!Float.isFinite(offsetX) || !Float.isFinite(offsetY)
                || !Float.isFinite(intensity) || intensity < 0f
                || intensity > (kind == Kind.GLOW ? MAX_GLOW_INTENSITY : 1f))
            throw new IllegalArgumentException("Invalid spatial paint");
    }

    /** Inactive paint does not suppress the original group. */
    public boolean active() {
        return intensity > 0f && (argb >>> 24) != 0
                && (kind != Kind.GLOW || (argb & 0x00ffffff) != 0);
    }

    /** Resolve at execution, with no user-selected intermediate resolution. */
    public Resolved resolve(int width, int height, float logicalWidth, float logicalHeight) {
        var selected = placement == Placement.INNER
                ? new UiCoverageFilter(filter.radius(), -filter.spread()) : filter;
        var support = selected.resolve(width, height, logicalWidth, logicalHeight);
        return new Resolved(this, support, resolvePixelOffset(offsetX, width, logicalWidth),
                // Fullscreen UV uses the framebuffer texture's upward Y axis.
                -resolvePixelOffset(offsetY, height, logicalHeight));
    }

    public static float resolvePixelOffset(float offset, int extent, float logicalExtent) {
        double value = offset * (extent / (double) logicalExtent);
        if (!Double.isFinite(value) || Math.abs(value) > extent)
            throw new IllegalArgumentException("Spatial displacement exceeds target extent");
        return (float) value;
    }

    /** Physical mask support and texture-axis offset for one execution viewport. */
    public record Resolved(UiSpatialEffect effect, UiCoverageFilter.PixelSupport support,
                           float offsetX, float offsetY) {}
}
