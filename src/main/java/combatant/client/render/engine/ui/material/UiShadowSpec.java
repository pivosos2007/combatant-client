/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import combatant.client.render.engine.ui.geometry.UiRect;
import org.jetbrains.annotations.Nullable;

/**
 * Bounded analytic shadow in logical UI units, independent of glow emission.
 * The blur radius is the nominal three-sigma support of a Gaussian edge profile.
 * Positive spread grows the outer mask or contracts the inner mask. Offset moves the
 * shadow mask in the logical coordinate space; opacity does not change its geometry.
 * The current parent clip and source-over color composition apply to both sides.
 *
 * @param blurRadius nominal blur support radius, zero for an unfiltered silhouette
 * @param spread signed expansion of the shadow region
 * @param offsetX horizontal translation of the mask
 * @param offsetY vertical translation of the mask
 * @param opacity multiplier of the shadow paint alpha, in [0, 1]
 * @param side whether the shadow is outside or inside the source silhouette
 */
public record UiShadowSpec(float blurRadius, float spread, float offsetX, float offsetY,
                           float opacity, Side side) {
    public enum Side { OUTER, INNER }

    public UiShadowSpec {
        blurRadius = Math.max(0f, finite(blurRadius));
        spread = finite(spread);
        offsetX = finite(offsetX);
        offsetY = finite(offsetY);
        opacity = Math.clamp(finite(opacity), 0f, 1f);
        if (side == null) side = Side.OUTER;
    }

    /**
     * Resolves the nominal mask support before projection-dependent AA padding.
     * A collapsed outer mask is empty; a collapsed inner mask shadows the entire source.
     *
     * @param source original silhouette bounds in logical coordinates
     * @return conservative nonempty support, or null for a no-op or unrepresentable input
     */
    public @Nullable UiRect support(UiRect source) {
        if (!valid(source) || opacity == 0f || (blurRadius == 0f && spread == 0f
                && offsetX == 0f && offsetY == 0f)) return null;
        double delta = side == Side.INNER ? -(double) spread : spread;
        double maskW = source.width() + 2.0 * delta, maskH = source.height() + 2.0 * delta;
        if (!representable(maskW) || !representable(maskH)) return null;
        if (maskW <= 0.0 || maskH <= 0.0) return side == Side.INNER ? source : null;
        double maskX = (double) source.x() + offsetX - delta;
        double maskY = (double) source.y() + offsetY - delta;
        UiRect expanded = UiRect.of(maskX - blurRadius, maskY - blurRadius,
                maskW + 2.0 * blurRadius, maskH + 2.0 * blurRadius);
        if (!valid(expanded)) return null;
        return side == Side.INNER ? source : expanded;
    }

    private static float finite(float value) {
        return Float.isFinite(value) ? value : 0f;
    }

    private static boolean representable(double value) {
        return Float.isFinite((float) value);
    }

    private static boolean valid(@Nullable UiRect rect) {
        return rect != null && rect.width() > 0f && rect.height() > 0f
                && Float.isFinite(rect.x()) && Float.isFinite(rect.y())
                && Float.isFinite(rect.width()) && Float.isFinite(rect.height())
                && Float.isFinite(rect.x() + rect.width()) && Float.isFinite(rect.y() + rect.height())
                && rect.x() + rect.width() > rect.x() && rect.y() + rect.height() > rect.y();
    }
}
