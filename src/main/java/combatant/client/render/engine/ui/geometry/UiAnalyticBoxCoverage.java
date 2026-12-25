/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry;

/** Resolved box coverage shared by paint, clipping and compatible material consumers.
 * Corners are in TL/TR/BR/BL order; a squircle supplies its analytic exponent.
 * Mixed corner families and modified edges require another coverage strategy.
 */
public interface UiAnalyticBoxCoverage extends UiShape {
    boolean hasOnlyStraightEdges();
    boolean supportsCircularCorners();
    boolean supportsChamferCorners();
    boolean isSquircle();
    float squircleExponent();
    UiCornerSpec corner(int index);

    default boolean providesAnalyticBoxCoverage() {
        return hasOnlyStraightEdges() && (isSquircle() || supportsCircularCorners() || supportsChamferCorners());
    }
}
