/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry;

/** Resolves corner extents in the same logical box used for paint and clipping. */
public final class UiCornerFit {
    private UiCornerFit() {}

    static float extent(double value) {
        return Double.isFinite(value) && value > 0.0 ? (float) Math.min(value, Float.MAX_VALUE) : 0f;
    }

    /** Common overlap factor for clockwise XY pairs. Extents must be finite and nonnegative. */
    public static double scale(double width, double height,
                               double tlX, double tlY, double trX, double trY,
                               double brX, double brY, double blX, double blY) {
        if (!Double.isFinite(width) || !Double.isFinite(height) || width <= 0.0 || height <= 0.0) return 0.0;
        double horizontal = Math.max(tlX + trX, blX + brX);
        double vertical = Math.max(tlY + blY, trY + brY);
        double factor = 1.0;
        if (horizontal > width) factor = width / horizontal;
        if (vertical > height) factor = Math.min(factor, height / vertical);
        return factor;
    }

    /** Resolves four equal-axis corners, preserving their relative sizes. */
    public static void normalizeCircular(double width, double height,
                                         double tl, double tr, double br, double bl, float[] out) {
        if (out == null || out.length < 4) throw new IllegalArgumentException("Four corner output slots required");
        tl = extent(tl); tr = extent(tr); br = extent(br); bl = extent(bl);
        double factor = scale(width, height, tl, tl, tr, tr, br, br, bl, bl);
        out[0] = (float) (tl * factor);
        out[1] = (float) (tr * factor);
        out[2] = (float) (br * factor);
        out[3] = (float) (bl * factor);
    }

    /** Resolves paired corner extents. Output is TL/TR/BR/BL X, followed by TL/TR/BR/BL Y. */
    public static void normalizeAxes(double width, double height,
                                     double tlX, double tlY, double trX, double trY,
                                     double brX, double brY, double blX, double blY, float[] out) {
        if (out == null || out.length < 8) throw new IllegalArgumentException("Eight corner output slots required");
        tlX = extent(tlX); tlY = extent(tlY);
        trX = extent(trX); trY = extent(trY);
        brX = extent(brX); brY = extent(brY);
        blX = extent(blX); blY = extent(blY);
        if (tlX == 0.0 || tlY == 0.0) { tlX = 0.0; tlY = 0.0; }
        if (trX == 0.0 || trY == 0.0) { trX = 0.0; trY = 0.0; }
        if (brX == 0.0 || brY == 0.0) { brX = 0.0; brY = 0.0; }
        if (blX == 0.0 || blY == 0.0) { blX = 0.0; blY = 0.0; }
        double factor = scale(width, height, tlX, tlY, trX, trY, brX, brY, blX, blY);
        out[0] = (float) (tlX * factor); out[4] = (float) (tlY * factor);
        out[1] = (float) (trX * factor); out[5] = (float) (trY * factor);
        out[2] = (float) (brX * factor); out[6] = (float) (brY * factor);
        out[3] = (float) (blX * factor); out[7] = (float) (blY * factor);
    }

    /** Native quadrant-based optical profiles require each circular radius to fit its quadrant. */
    public static void normalizeQuadrantCircular(double width, double height,
                                                 double tl, double tr, double br, double bl, float[] out) {
        if (out == null || out.length < 4) throw new IllegalArgumentException("Four corner output slots required");
        float cap = extent(Math.min(width, height) * 0.5);
        out[0] = Math.min(extent(tl), cap);
        out[1] = Math.min(extent(tr), cap);
        out[2] = Math.min(extent(br), cap);
        out[3] = Math.min(extent(bl), cap);
    }

    /** Canonicalizes a resolved corner without modifying its authored specification. */
    public static UiCornerSpec scaled(UiCornerSpec corner, double factor) {
        if (corner.isSquare() || factor <= 0.0 || corner.extentX() <= 0f || corner.extentY() <= 0f) {
            return UiCornerSpec.SQUARE;
        }
        if (factor == 1.0) return corner;
        return new UiCornerSpec(corner.kind(), (float) (corner.radiusX() * factor), (float) (corner.radiusY() * factor),
                (float) (corner.cutX() * factor), (float) (corner.cutY() * factor));
    }

    /** Native concave corners and decorated edges keep their quadrant-local contour contract. */
    public static UiCornerSpec fitNativeQuadrant(UiCornerSpec corner, double width, double height) {
        float maxX = extent(width * 0.5), maxY = extent(height * 0.5);
        if (corner.extentX() <= maxX && corner.extentY() <= maxY) return scaled(corner, 1.0);
        return scaled(new UiCornerSpec(corner.kind(), Math.min(corner.radiusX(), maxX), Math.min(corner.radiusY(), maxY),
                Math.min(corner.cutX(), maxX), Math.min(corner.cutY(), maxY)), 1.0);
    }
}
