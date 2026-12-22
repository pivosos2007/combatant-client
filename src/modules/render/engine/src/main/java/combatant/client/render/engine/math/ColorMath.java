/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.math;

import net.minecraft.util.Mth;

/**
 * Arithmetic on packed eight-bit RGB and ARGB values. Channel interpolation and
 * premultiplication operate on the stored numeric values without converting
 * between sRGB and linear light.
 */
public enum ColorMath {
    ;

    /**
     * Replaces alpha without modifying the lower 24 RGB bits.
     *
     * @param rgb packed RGB; any existing alpha is ignored
     * @param alpha replacement alpha, clamped to [0, 255]
     * @return packed {@code 0xAARRGGBB}
     */
    public static int colorWithAlpha(int rgb, int alpha) {
        int a = clamp255(alpha);
        return (a << 24) | (rgb & 0x00FFFFFF);
    }

    /**
     * Interpolates each stored RGB byte independently, rounding to the nearest byte.
     *
     * @param rgbA first packed RGB; alpha is ignored
     * @param rgbB second packed RGB; alpha is ignored
     * @param t finite interpolation fraction, clamped to [0, 1]
     * @return packed RGB with the high byte set to zero
     */
    public static int mixRgb(int rgbA, int rgbB, float t) {
        float clamped = Math.clamp(t, 0f, 1f);
        int ar = (rgbA >>> 16) & 0xFF;
        int ag = (rgbA >>> 8) & 0xFF;
        int ab = rgbA & 0xFF;
        int br = (rgbB >>> 16) & 0xFF;
        int bg = (rgbB >>> 8) & 0xFF;
        int bb = rgbB & 0xFF;

        int r = Math.round(ar + (br - ar) * clamped);
        int g = Math.round(ag + (bg - ag) * clamped);
        int b = Math.round(ab + (bb - ab) * clamped);
        return (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(b);
    }

    /**
     * Scales only the stored alpha byte, leaving RGB unchanged. This does not
     * preserve a premultiplied-alpha representation when the multiplier changes.
     *
     * @param argb packed input color
     * @param alpha finite multiplier, clamped to [0, 1]
     * @return packed color with scaled, rounded alpha
     */
    public static int scaleAlpha(int argb, float alpha) {
        int a = (argb >>> 24) & 0xFF;
        int na = Math.round(a * Math.clamp(alpha, 0f, 1f));
        return (argb & 0x00FFFFFF) | ((na & 0xFF) << 24);
    }

    /**
     * Multiplies each RGB byte by the clamped alpha divided by 255, rounding to
     * the nearest integer. Input RGB must not already be premultiplied.
     *
     * @param rgb packed straight RGB; any high byte is ignored
     * @param alpha coverage byte, clamped to [0, 255]
     * @return packed ARGB with premultiplied RGB
     */
    public static int premultiplyAlpha(int rgb, int alpha) {
        int a = clamp255(alpha);
        int r = (rgb >>> 16) & 0xFF;
        int g = (rgb >>> 8) & 0xFF;
        int b = rgb & 0xFF;
        r = (r * a + 127) / 255;
        g = (g * a + 127) / 255;
        b = (b * a + 127) / 255;
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /**
     * Premultiplies the stored RGB bytes by the stored alpha byte.
     *
     * @param argb packed straight-alpha color
     * @return packed premultiplied-alpha color
     */
    public static int premultiplyArgb(int argb) {
        return premultiplyAlpha(argb & 0x00FFFFFF, (argb >>> 24) & 0xFF);
    }

    private static int clamp255(int v) {
        return Math.min(255, Math.max(0, v));
    }
}
