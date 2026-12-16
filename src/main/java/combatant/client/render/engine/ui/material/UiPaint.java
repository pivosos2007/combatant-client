/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import java.awt.Color;

public record UiPaint(UiPaintKind kind,
                      int topLeft,
                      int topRight,
                      int bottomRight,
                      int bottomLeft,
                      float angleDeg,
                      float offsetPx,
                      UiGradient gradient) {
    public UiPaint {
        if ((kind == UiPaintKind.VARIABLE_GRADIENT) != (gradient != null))
            throw new IllegalArgumentException("Variable gradient kind/payload mismatch");
    }

    public UiPaint(UiPaintKind kind, int topLeft, int topRight, int bottomRight, int bottomLeft,
                   float angleDeg, float offsetPx) {
        this(kind, topLeft, topRight, bottomRight, bottomLeft, angleDeg, offsetPx, null);
    }

    public static UiPaint gradient(UiGradient gradient) {
        java.util.Objects.requireNonNull(gradient, "gradient");
        if (gradient.stops().count() == 1) return solid(gradient.stops().color(0));
        return new UiPaint(UiPaintKind.VARIABLE_GRADIENT, 0, 0, 0, 0, 0f, 0f, gradient);
    }

    public void requireInlinePaint() {
        if (gradient != null) throw new IllegalArgumentException("This paint consumer does not admit variable gradients");
    }

    public int topLeft() { requireInlinePaint(); return topLeft; }
    public int topRight() { requireInlinePaint(); return topRight; }
    public int bottomRight() { requireInlinePaint(); return bottomRight; }
    public int bottomLeft() { requireInlinePaint(); return bottomLeft; }
    public float angleDeg() { requireInlinePaint(); return angleDeg; }
    public float offsetPx() { requireInlinePaint(); return offsetPx; }
    public static UiPaint solid(int argb) {
        return new UiPaint(UiPaintKind.SOLID, argb, argb, argb, argb, 0f, 0f);
    }

    /** IDE-friendly authored color overload. Internal/hot paths should keep using packed ARGB ints. */
    public static UiPaint solid(Color color) {
        return solid(color != null ? color.getRGB() : 0);
    }

    public static UiPaint corners(int topLeft, int topRight, int bottomRight, int bottomLeft) {
        boolean solid = topLeft == topRight && topLeft == bottomRight && topLeft == bottomLeft;
        return new UiPaint(solid ? UiPaintKind.SOLID : UiPaintKind.CORNER_GRADIENT,
                topLeft, topRight, bottomRight, bottomLeft, 0f, 0f);
    }

    public static UiPaint corners(Color topLeft, Color topRight, Color bottomRight, Color bottomLeft) {
        return corners(argb(topLeft), argb(topRight), argb(bottomRight), argb(bottomLeft));
    }

    public static UiPaint linear(int startArgb, int endArgb, float angleDeg, float offsetPx) {
        return new UiPaint(UiPaintKind.LINEAR_GRADIENT, startArgb, endArgb, endArgb, startArgb, angleDeg, offsetPx);
    }

    public static UiPaint linear(Color start, Color end, float angleDeg, float offsetPx) {
        return linear(argb(start), argb(end), angleDeg, offsetPx);
    }

    private static int argb(Color color) {
        return color != null ? color.getRGB() : 0;
    }

    /** Scales source alpha without modifying the authored sRGB colors or gradient. */
    public UiPaint withAlphaScale(float opacity) {
        float factor = Float.isFinite(opacity) ? Math.max(0f, Math.min(1f, opacity)) : 0f;
        if (factor == 1f) return this;
        if (gradient != null) return gradient(new UiGradient(gradient.domain(), gradient.stops().withAlphaScale(factor)));
        return new UiPaint(kind,
                scaledAlpha(topLeft, factor), scaledAlpha(topRight, factor),
                scaledAlpha(bottomRight, factor), scaledAlpha(bottomLeft, factor),
                angleDeg, offsetPx);
    }

    private static int scaledAlpha(int color, float factor) {
        return (color & 0x00FFFFFF) | (Math.round(((color >>> 24) & 255) * factor) << 24);
    }

    public boolean isSolid() {
        return gradient == null && (kind == UiPaintKind.SOLID || (topLeft == topRight && topLeft == bottomRight && topLeft == bottomLeft));
    }

    /**
     * Conservative source-alpha admission for color paint, independent of geometry.
     * A true result does not guarantee coverage at a particular sample.
     */
    public boolean hasVisibleAlpha() {
        return switch (kind) {
            case SOLID -> (topLeft >>> 24) != 0;
            case LINEAR_GRADIENT -> ((topLeft | topRight) >>> 24) != 0;
            case CORNER_GRADIENT -> ((topLeft | topRight | bottomRight | bottomLeft) >>> 24) != 0;
            case VARIABLE_GRADIENT -> gradient.stops().hasVisibleAlpha();
            case TEXTURE -> throw new IllegalArgumentException("Texture paint requires resource-specific alpha admission");
        };
    }

    public int solidColor() {
        requireInlinePaint();
        return topLeft;
    }
}
