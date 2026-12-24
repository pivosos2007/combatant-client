/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;

/** Pure logical geometry for a captured translation or edge/corner resize. No live node writes. */
public final class UiDragGeometry {
    private UiDragGeometry() { }

    public enum Edge {
        LEFT(-1, 0), RIGHT(1, 0), TOP(0, -1), BOTTOM(0, 1),
        TOP_LEFT(-1, -1), TOP_RIGHT(1, -1), BOTTOM_LEFT(-1, 1), BOTTOM_RIGHT(1, 1);

        private final int x, y;
        Edge(int x, int y) { this.x = x; this.y = y; }
    }

    public record Limits(float minWidth, float maxWidth, float minHeight, float maxHeight) {
        public Limits {
            if (!validRange(minWidth, maxWidth) || !validRange(minHeight, maxHeight)) {
                throw new IllegalArgumentException("Invalid resize limits");
            }
        }
        private static boolean validRange(float min, float max) {
            return Float.isFinite(min) && Float.isFinite(max) && min >= 0 && max >= min;
        }
    }

    /** The caller supplies the initial box to resize (not necessarily the drag handle's box).
     * Pointer delta is relative to physical press, not to the repeatedly laid-out current box.
     * The opposing edge stays anchored even when a size limit is reached. */
    public static UiBounds resize(UiBounds initial, Edge edge, Limits limits, UiControlledDrag.Frame frame) {
        if (!valid(initial) || edge == null || limits == null || !validPointer(frame)) return null;
        double dx = (double) frame.x() - frame.startX(), dy = (double) frame.y() - frame.startY();
        double w = edge.x == 0 ? initial.width() : clamp(initial.width() + edge.x * dx, limits.minWidth(), limits.maxWidth());
        double h = edge.y == 0 ? initial.height() : clamp(initial.height() + edge.y * dy, limits.minHeight(), limits.maxHeight());
        double x = edge.x < 0 ? (double) initial.x() + initial.width() - w : initial.x();
        double y = edge.y < 0 ? (double) initial.y() + initial.height() - h : initial.y();
        return box(x, y, w, h);
    }

    public static UiBounds translate(UiBounds initial, UiControlledDrag.Frame frame) {
        if (!valid(initial) || !validPointer(frame)) return null;
        return box(initial.x() + ((double) frame.x() - frame.startX()),
                initial.y() + ((double) frame.y() - frame.startY()), initial.width(), initial.height());
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static boolean validPointer(UiControlledDrag.Frame frame) {
        return frame != null && Float.isFinite(frame.startX()) && Float.isFinite(frame.startY())
                && Float.isFinite(frame.x()) && Float.isFinite(frame.y());
    }

    static boolean valid(UiBounds bounds) {
        return bounds != null && Float.isFinite(bounds.x()) && Float.isFinite(bounds.y())
                && Float.isFinite(bounds.width()) && Float.isFinite(bounds.height())
                && bounds.width() >= 0 && bounds.height() >= 0
                && Float.isFinite(bounds.right()) && Float.isFinite(bounds.bottom());
    }

    private static UiBounds box(double x, double y, double w, double h) {
        var result = new UiBounds((float) x, (float) y, (float) w, (float) h);
        return valid(result) ? result : null;
    }
}
