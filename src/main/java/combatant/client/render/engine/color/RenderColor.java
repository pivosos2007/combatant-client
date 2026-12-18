/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.color;

/**
 * Mutable four-channel, eight-bit color represented as separate integer components.
 * Constructors clamp or unpack channels; public field assignments bypass validation.
 * Callers must keep channels in [0, 255] before packing or converting to AWT.
 * No transfer-function conversion or alpha premultiplication is performed.
 */
public class RenderColor {
    public int r;
    public int g;
    public int b;
    public int a;

    /**
     * Creates a color, clamping each component independently to [0, 255].
     *
     * @param r red channel
     * @param g green channel
     * @param b blue channel
     * @param a alpha channel
     */
    public RenderColor(int r, int g, int b, int a) {
        this.r = clamp(r);
        this.g = clamp(g);
        this.b = clamp(b);
        this.a = clamp(a);
    }

    /**
     * Unpacks all four bytes, including alpha.
     *
     * @param argb packed {@code 0xAARRGGBB} color
     */
    public RenderColor(int argb) {
        this.a = (argb >>> 24) & 0xFF;
        this.r = (argb >>> 16) & 0xFF;
        this.g = (argb >>> 8) & 0xFF;
        this.b = argb & 0xFF;
    }

    /**
     * Copies the packed RGB and alpha components returned by AWT.
     *
     * @param color source color; null produces transparent black
     */
    public RenderColor(java.awt.Color color) {
        this(color != null ? color.getRGB() : 0);
    }

    /**
     * Creates an independent AWT color from the current channels.
     *
     * @return a new color with the same component values
     * @throws IllegalArgumentException if a directly assigned channel is outside [0, 255]
     */
    public java.awt.Color awt() {
        return new java.awt.Color(r, g, b, a);
    }

    private static int clamp(int v) {
        if (v < 0) return 0;
        if (v > 255) return 255;
        return v;
    }

    /**
     * Packs the current channels as {@code 0xAARRGGBB} without masking or clamping.
     * The caller must maintain the eight-bit channel range.
     *
     * @return packed color including alpha
     */
    public int argb() {
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /**
     * Creates an independent copy, clamping any out-of-range channel assignments.
     */
    public RenderColor copy() {
        return new RenderColor(r, g, b, a);
    }

    /**
     * Replaces alpha, clamped to [0, 255], without modifying RGB.
     */
    public void setAlpha(int alpha) {
        this.a = clamp(alpha);
    }
}
