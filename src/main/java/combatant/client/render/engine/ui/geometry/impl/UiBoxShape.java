/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry.impl;

import combatant.client.render.engine.ui.geometry.UiBoxForm;
import combatant.client.render.engine.ui.geometry.UiCornerFit;
import combatant.client.render.engine.ui.geometry.UiCornerKind;
import combatant.client.render.engine.ui.geometry.UiCornerSpec;
import combatant.client.render.engine.ui.geometry.UiEdgeSpec;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiConvexCoverage;
import combatant.client.render.engine.ui.geometry.UiAnalyticBoxCoverage;
import combatant.client.render.engine.ui.geometry.UiSquircleProfile;

public final class UiBoxShape implements UiConvexCoverage, UiAnalyticBoxCoverage {
    private final UiRect bounds;
    private final UiBoxForm form;
    private final float squircleExponent;
    private final UiCornerSpec topLeft;
    private final UiCornerSpec topRight;
    private final UiCornerSpec bottomRight;
    private final UiCornerSpec bottomLeft;
    private final UiEdgeSpec top;
    private final UiEdgeSpec right;
    private final UiEdgeSpec bottom;
    private final UiEdgeSpec left;
    private final AuthoredCorners authoredCorners;

    private record AuthoredCorners(UiCornerSpec topLeft, UiCornerSpec topRight,
                                   UiCornerSpec bottomRight, UiCornerSpec bottomLeft) {}

    private UiBoxShape(UiRect bounds,
                       UiBoxForm form,
                       float squircleExponent,
                       UiCornerSpec topLeft,
                       UiCornerSpec topRight,
                       UiCornerSpec bottomRight,
                       UiCornerSpec bottomLeft,
                       UiEdgeSpec top,
                       UiEdgeSpec right,
                       UiEdgeSpec bottom,
                       UiEdgeSpec left) {
        this.bounds = bounds != null ? bounds : UiRect.of(0, 0, 0, 0);
        this.form = form != null ? form : UiBoxForm.RECT;
        this.squircleExponent = normalizeSquircleExponent(squircleExponent);
        UiCornerSpec tl = topLeft != null ? topLeft : UiCornerSpec.SQUARE;
        UiCornerSpec tr = topRight != null ? topRight : UiCornerSpec.SQUARE;
        UiCornerSpec br = bottomRight != null ? bottomRight : UiCornerSpec.SQUARE;
        UiCornerSpec bl = bottomLeft != null ? bottomLeft : UiCornerSpec.SQUARE;
        this.top = top != null ? top : UiEdgeSpec.STRAIGHT;
        this.right = right != null ? right : UiEdgeSpec.STRAIGHT;
        this.bottom = bottom != null ? bottom : UiEdgeSpec.STRAIGHT;
        this.left = left != null ? left : UiEdgeSpec.STRAIGHT;
        double width = this.bounds.width(), height = this.bounds.height();
        if (hasOnlyStraightEdges() && convexCorner(tl) && convexCorner(tr) && convexCorner(br) && convexCorner(bl)) {
            double factor = UiCornerFit.scale(width, height,
                    tl.extentX(), tl.extentY(), tr.extentX(), tr.extentY(),
                    br.extentX(), br.extentY(), bl.extentX(), bl.extentY());
            this.topLeft = UiCornerFit.scaled(tl, factor);
            this.topRight = UiCornerFit.scaled(tr, factor);
            this.bottomRight = UiCornerFit.scaled(br, factor);
            this.bottomLeft = UiCornerFit.scaled(bl, factor);
        } else {
            this.topLeft = UiCornerFit.fitNativeQuadrant(tl, width, height);
            this.topRight = UiCornerFit.fitNativeQuadrant(tr, width, height);
            this.bottomRight = UiCornerFit.fitNativeQuadrant(br, width, height);
            this.bottomLeft = UiCornerFit.fitNativeQuadrant(bl, width, height);
        }
        this.authoredCorners = this.topLeft == tl && this.topRight == tr && this.bottomRight == br && this.bottomLeft == bl
                ? null : new AuthoredCorners(tl, tr, br, bl);
    }

    private static boolean convexCorner(UiCornerSpec corner) {
        return switch (corner.kind()) {
            case SQUARE, ROUNDED, CHAMFERED -> true;
            default -> false;
        };
    }

    public static Builder rect(double x, double y, double width, double height) {
        return new Builder(UiRect.of(x, y, width, height));
    }

    public static UiBoxShape square(double x, double y, double width, double height) {
        return rect(x, y, width, height).build();
    }

    public static UiBoxShape rounded(double x, double y, double width, double height, double radius) {
        return rect(x, y, width, height).allCorners(UiCornerSpec.rounded(radius, radius)).build();
    }

    public static UiBoxShape squircle(double x, double y, double width, double height) {
        return squircle(x, y, width, height, UiSquircleProfile.STANDARD);
    }

    public static UiBoxShape squircle(double x, double y, double width, double height, UiSquircleProfile profile) {
        return rect(x, y, width, height).squircle(profile).build();
    }

    public static UiBoxShape squircle(double x, double y, double width, double height, double exponent) {
        return rect(x, y, width, height).squircle(exponent).build();
    }

    public static UiBoxShape chamfered(double x, double y, double width, double height, double cut) {
        return rect(x, y, width, height).allCorners(UiCornerSpec.chamfered(cut)).build();
    }

    public boolean supportsAnalyticClip() {
        return providesAnalyticBoxCoverage();
    }

    public boolean supportsCircularCorners() {
        if (isSquircle() || !hasOnlyStraightEdges()) return false;
        for (int i = 0; i < 4; i++) {
            UiCornerSpec c = corner(i);
            if (c.kind() != UiCornerKind.SQUARE
                    && (c.kind() != UiCornerKind.ROUNDED || c.radiusX() != c.radiusY())) return false;
        }
        return true;
    }

    @Override public boolean providesConvexCoverage() { return supportsCircularCorners(); }
    @Override public int pointCount() { return 4; }
    @Override public float localX(int index) { return (index & 3) == 1 || (index & 3) == 2 ? bounds.width() : 0f; }
    @Override public float localY(int index) { return (index & 3) >= 2 ? bounds.height() : 0f; }
    @Override public boolean hasRoundedCorners() { return supportsCircularCorners(); }
    @Override public float cornerRadius(int index) { return corner(index).radiusX(); }

    public boolean supportsChamferCorners() {
        if (isSquircle() || !hasOnlyStraightEdges()) return false;
        boolean chamfer = false;
        for (int i = 0; i < 4; i++) {
            UiCornerKind kind = corner(i).kind();
            if (kind == UiCornerKind.CHAMFERED) chamfer = true;
            else if (kind != UiCornerKind.SQUARE) return false;
        }
        return chamfer;
    }

    public UiRect bounds() {
        return bounds;
    }

    public UiBoxForm form() {
        return form;
    }

    public boolean isSquircle() {
        return form == UiBoxForm.SQUIRCLE;
    }

    public float squircleExponent() {
        return squircleExponent;
    }

    public UiCornerSpec topLeft() {
        return topLeft;
    }

    public UiCornerSpec topRight() {
        return topRight;
    }

    public UiCornerSpec bottomRight() {
        return bottomRight;
    }

    public UiCornerSpec bottomLeft() {
        return bottomLeft;
    }

    public UiEdgeSpec top() {
        return top;
    }

    public UiEdgeSpec right() {
        return right;
    }

    public UiEdgeSpec bottom() {
        return bottom;
    }

    public UiEdgeSpec left() {
        return left;
    }

    public boolean hasOnlyStraightEdges() {
        return top.isStraight() && right.isStraight() && bottom.isStraight() && left.isStraight();
    }

    public boolean hasUniformCornerKind(UiCornerKind kind) {
        return topLeft.kind() == kind && topRight.kind() == kind && bottomRight.kind() == kind && bottomLeft.kind() == kind;
    }

    public UiCornerSpec corner(int clockwiseIndex) {
        return switch (clockwiseIndex & 3) {
            case 0 -> topLeft;
            case 1 -> topRight;
            case 2 -> bottomRight;
            default -> bottomLeft;
        };
    }

    public UiEdgeSpec edge(int clockwiseIndex) {
        return switch (clockwiseIndex & 3) {
            case 0 -> top;
            case 1 -> right;
            case 2 -> bottom;
            default -> left;
        };
    }

    /** Rebuilds the authored corner values, not the result of a previous overlap fit. */
    public Builder toBuilder() {
        Builder builder = new Builder(bounds).form(form).squircleExponent(squircleExponent)
                .top(top).right(right).bottom(bottom).left(left);
        return authoredCorners == null ? builder.corners(topLeft, topRight, bottomRight, bottomLeft)
                : builder.corners(authoredCorners.topLeft(), authoredCorners.topRight(),
                        authoredCorners.bottomRight(), authoredCorners.bottomLeft());
    }

    public static final class Builder {
        private final UiRect bounds;
        private UiBoxForm form = UiBoxForm.RECT;
        private float squircleExponent = UiSquircleProfile.STANDARD.exponent();
        private UiCornerSpec topLeft = UiCornerSpec.SQUARE;
        private UiCornerSpec topRight = UiCornerSpec.SQUARE;
        private UiCornerSpec bottomRight = UiCornerSpec.SQUARE;
        private UiCornerSpec bottomLeft = UiCornerSpec.SQUARE;
        private UiEdgeSpec top = UiEdgeSpec.STRAIGHT;
        private UiEdgeSpec right = UiEdgeSpec.STRAIGHT;
        private UiEdgeSpec bottom = UiEdgeSpec.STRAIGHT;
        private UiEdgeSpec left = UiEdgeSpec.STRAIGHT;

        private Builder(UiRect bounds) {
            this.bounds = bounds;
        }

        public Builder form(UiBoxForm form) {
            this.form = form != null ? form : UiBoxForm.RECT;
            return this;
        }

        public Builder squircle(UiSquircleProfile profile) {
            UiSquircleProfile safe = profile != null ? profile : UiSquircleProfile.STANDARD;
            this.form = UiBoxForm.SQUIRCLE;
            this.squircleExponent = safe.exponent();
            return this;
        }

        public Builder squircle(double exponent) {
            this.form = UiBoxForm.SQUIRCLE;
            this.squircleExponent = normalizeSquircleExponent(exponent);
            return this;
        }

        private Builder squircleExponent(double exponent) {
            this.squircleExponent = normalizeSquircleExponent(exponent);
            return this;
        }

        public Builder allCorners(UiCornerSpec corner) {
            this.topLeft = this.topRight = this.bottomRight = this.bottomLeft = corner != null ? corner : UiCornerSpec.SQUARE;
            return this;
        }

        public Builder rounded(double radius) {
            return allCorners(UiCornerSpec.rounded(radius));
        }

        public Builder chamfered(double cut) {
            return allCorners(UiCornerSpec.chamfered(cut));
        }

        public Builder topLeft(UiCornerSpec topLeft) {
            this.topLeft = topLeft != null ? topLeft : UiCornerSpec.SQUARE;
            return this;
        }

        public Builder topRight(UiCornerSpec topRight) {
            this.topRight = topRight != null ? topRight : UiCornerSpec.SQUARE;
            return this;
        }

        public Builder bottomRight(UiCornerSpec bottomRight) {
            this.bottomRight = bottomRight != null ? bottomRight : UiCornerSpec.SQUARE;
            return this;
        }

        public Builder bottomLeft(UiCornerSpec bottomLeft) {
            this.bottomLeft = bottomLeft != null ? bottomLeft : UiCornerSpec.SQUARE;
            return this;
        }

        public Builder corners(UiCornerSpec topLeft, UiCornerSpec topRight, UiCornerSpec bottomRight, UiCornerSpec bottomLeft) {
            return topLeft(topLeft).topRight(topRight).bottomRight(bottomRight).bottomLeft(bottomLeft);
        }

        public Builder top(UiEdgeSpec top) {
            this.top = top != null ? top : UiEdgeSpec.STRAIGHT;
            return this;
        }

        public Builder right(UiEdgeSpec right) {
            this.right = right != null ? right : UiEdgeSpec.STRAIGHT;
            return this;
        }

        public Builder bottom(UiEdgeSpec bottom) {
            this.bottom = bottom != null ? bottom : UiEdgeSpec.STRAIGHT;
            return this;
        }

        public Builder left(UiEdgeSpec left) {
            this.left = left != null ? left : UiEdgeSpec.STRAIGHT;
            return this;
        }

        public Builder edges(UiEdgeSpec top, UiEdgeSpec right, UiEdgeSpec bottom, UiEdgeSpec left) {
            return top(top).right(right).bottom(bottom).left(left);
        }

        public UiBoxShape build() {
            return new UiBoxShape(bounds, form, squircleExponent,
                    topLeft, topRight, bottomRight, bottomLeft, top, right, bottom, left);
        }
    }

    private static float normalizeSquircleExponent(double exponent) {
        if (!Double.isFinite(exponent)) return UiSquircleProfile.STANDARD.exponent();
        return (float) Math.max(2.0, Math.min(16.0, exponent));
    }
}
