/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry;

/**
 * Optional geometry capability: a clockwise convex boundary in bounds-local coordinates.
 * Consumers choose their own vertex capacity and raster strategy. If unavailable, the
 * other accessors must not be used. Circular box corners are a separate exact contour
 * representation; their four vertices are the bounding rectangle in TL/TR/BR/BL order.
 */
public interface UiConvexCoverage extends UiShape {
    boolean providesConvexCoverage();
    int pointCount();
    float localX(int index);
    float localY(int index);
    default float rounding() { return 0f; }
    default boolean hasRoundedCorners() { return false; }
    default float cornerRadius(int index) { return 0f; }
}
