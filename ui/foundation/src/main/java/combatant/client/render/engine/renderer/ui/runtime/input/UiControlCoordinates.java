/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;

/** Logical-space normalized coordinates for native controlled gestures. Invalid geometry is
 * represented by NaN rather than accidentally selecting either endpoint. */
public final class UiControlCoordinates {
    private UiControlCoordinates() { }

    public enum Axis { HORIZONTAL, VERTICAL }

    public static double fraction(UiBounds bounds, Axis axis, boolean reverse, float x, float y) {
        if (bounds == null || axis == null || !Float.isFinite(x) || !Float.isFinite(y)) return Double.NaN;
        double origin = axis == Axis.HORIZONTAL ? bounds.x() : bounds.y();
        double extent = axis == Axis.HORIZONTAL ? bounds.width() : bounds.height();
        double coordinate = axis == Axis.HORIZONTAL ? x : y;
        if (!Double.isFinite(origin) || !Double.isFinite(extent) || extent <= 0) return Double.NaN;
        double unit = clamp((coordinate - origin) / extent);
        return reverse ? 1 - unit : unit;
    }

    static double clamp(double value) {
        return Double.isFinite(value) ? Math.max(0, Math.min(1, value)) : Double.NaN;
    }
}
