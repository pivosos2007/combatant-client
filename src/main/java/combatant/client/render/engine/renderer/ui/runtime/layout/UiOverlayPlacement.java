/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.layout;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;

import java.util.Objects;

/** Pure, logical-coordinate placement for a measured anchored surface. No tree or renderer access. */
public final class UiOverlayPlacement {
    private UiOverlayPlacement() { }

    public enum Side {
        TOP, BOTTOM, LEFT, RIGHT;

        public Side opposite() {
            return switch (this) {
                case TOP -> BOTTOM;
                case BOTTOM -> TOP;
                case LEFT -> RIGHT;
                case RIGHT -> LEFT;
            };
        }

        public boolean vertical() { return this == TOP || this == BOTTOM; }
    }

    /** Physical cross-axis alignment, independent of document language. */
    public enum Alignment { START, CENTER, END }

    /** minAnchorWidth uses the visible anchor's width as a preferred minimum, not a hard fit constraint. */
    public record Policy(Side side, Alignment alignment, float gap, float viewportInset,
                         boolean flip, boolean minAnchorWidth, float minWidth, float minHeight) {
        public Policy {
            Objects.requireNonNull(side);
            Objects.requireNonNull(alignment);
            if (!nonnegative(gap) || !nonnegative(viewportInset) || !positive(minWidth) || !positive(minHeight)) {
                throw new IllegalArgumentException("Invalid overlay placement policy");
            }
        }
    }

    /** Available dimensions are constraints for a subsequent layout, not a second retained size. */
    public record Placement(Side side, UiBounds bounds, float availableWidth, float availableHeight,
                            boolean constrained) { }

    /** Intersection of positive-area rectangles, or null if either is invalid or fully clipped. */
    public static UiBounds intersection(UiBounds a, UiBounds b) {
        if (!rectangle(a) || !rectangle(b)) return null;
        double left = Math.max(a.x(), b.x()), top = Math.max(a.y(), b.y());
        double right = Math.min(right(a), right(b)), bottom = Math.min(bottom(a), bottom(b));
        if (left == a.x() && top == a.y() && right == right(a) && bottom == bottom(a)) return a;
        if (left == b.x() && top == b.y() && right == right(b) && bottom == bottom(b)) return b;
        return bounds(left, top, right, bottom);
    }

    public static boolean contains(UiBounds bounds, float x, float y) {
        return rectangle(bounds) && Float.isFinite(x) && Float.isFinite(y)
                && x >= bounds.x() && x <= right(bounds) && y >= bounds.y() && y <= bottom(bounds);
    }

    /** Anchor rectangles are clipped to the viewport. The side attaches to the visible portion. */
    public static Placement place(UiBounds anchor, UiBounds viewport, float width, float height, Policy policy) {
        Objects.requireNonNull(policy);
        var visible = intersection(anchor, viewport);
        if (visible == null) return null;
        return solve(visible, viewport, width, height, policy);
    }

    /** Point anchors (e.g. context menus) use the same side and flip contract. */
    public static Placement placePoint(float x, float y, UiBounds viewport, float width, float height, Policy policy) {
        Objects.requireNonNull(policy);
        if (!contains(viewport, x, y)) return null;
        return solve(new UiBounds(x, y, 0, 0), viewport, width, height, policy);
    }

    private static Placement solve(UiBounds anchor, UiBounds viewport, float width, float height, Policy policy) {
        if (!positive(width) || !positive(height)) return null;
        double left = (double) viewport.x() + policy.viewportInset();
        double top = (double) viewport.y() + policy.viewportInset();
        double right = right(viewport) - policy.viewportInset();
        double bottom = bottom(viewport) - policy.viewportInset();
        if (right <= left || bottom <= top) return null;
        double wantedW = Math.max(Math.max(width, policy.minWidth()), policy.minAnchorWidth() ? anchor.width() : 0);
        double wantedH = Math.max(height, policy.minHeight());
        var preferred = candidate(policy.side(), anchor, left, top, right, bottom, wantedW, wantedH, policy);
        if (!policy.flip() || preferred != null && !preferred.constrained()) return preferred;
        var opposite = candidate(policy.side().opposite(), anchor, left, top, right, bottom, wantedW, wantedH, policy);
        if (preferred == null || opposite != null && !opposite.constrained()) return opposite;
        if (opposite == null) return preferred;
        // Both sides need constraints: keep the greatest usable area, with stable preference on ties.
        return area(opposite.bounds()) > area(preferred.bounds()) ? opposite : preferred;
    }

    private static Placement candidate(Side side, UiBounds anchor, double left, double top, double right,
                                       double bottom, double wantedW, double wantedH, Policy policy) {
        double edge = switch (side) {
            case TOP -> Math.min(bottom, (double) anchor.y() - policy.gap());
            case BOTTOM -> Math.max(top, bottom(anchor) + policy.gap());
            case LEFT -> Math.min(right, (double) anchor.x() - policy.gap());
            case RIGHT -> Math.max(left, right(anchor) + policy.gap());
        };
        double maxW = switch (side) {
            case LEFT -> edge - left;
            case RIGHT -> right - edge;
            default -> right - left;
        };
        double maxH = switch (side) {
            case TOP -> edge - top;
            case BOTTOM -> bottom - edge;
            default -> bottom - top;
        };
        if (maxW < policy.minWidth() || maxH < policy.minHeight()) return null;
        double w = Math.min(wantedW, maxW), h = Math.min(wantedH, maxH);
        double x = side.vertical() ? clamp(align(anchor.x(), anchor.width(), w, policy.alignment()), left, right - w)
                : side == Side.LEFT ? edge - w : edge;
        double y = side.vertical() ? side == Side.TOP ? edge - h : edge
                : clamp(align(anchor.y(), anchor.height(), h, policy.alignment()), top, bottom - h);
        UiBounds result = bounds(x, y, x + w, y + h);
        return result == null ? null : new Placement(side, result, (float) maxW, (float) maxH,
                w < wantedW || h < wantedH);
    }

    private static double align(double start, double anchorSize, double size, Alignment alignment) {
        return switch (alignment) {
            case START -> start;
            case CENTER -> start + (anchorSize - size) * 0.5;
            case END -> start + anchorSize - size;
        };
    }

    private static double clamp(double value, double min, double max) { return Math.max(min, Math.min(max, value)); }
    private static double right(UiBounds b) { return (double) b.x() + b.width(); }
    private static double bottom(UiBounds b) { return (double) b.y() + b.height(); }
    private static double area(UiBounds b) { return (double) b.width() * b.height(); }
    private static boolean positive(float value) { return Float.isFinite(value) && value > 0; }
    private static boolean nonnegative(float value) { return Float.isFinite(value) && value >= 0; }
    private static boolean rectangle(UiBounds b) {
        return b != null && Float.isFinite(b.x()) && Float.isFinite(b.y())
                && positive(b.width()) && positive(b.height()) && Float.isFinite(b.right()) && Float.isFinite(b.bottom());
    }
    private static UiBounds bounds(double left, double top, double right, double bottom) {
        if (right <= left || bottom <= top) return null;
        var b = new UiBounds((float) left, (float) top, (float) (right - left), (float) (bottom - top));
        return rectangle(b) ? b : null;
    }
}
