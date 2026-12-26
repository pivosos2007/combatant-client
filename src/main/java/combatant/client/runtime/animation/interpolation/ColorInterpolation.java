/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.interpolation;

import java.util.Objects;

/** Packed ARGB8 interpolation; RGB input/output is sRGB-encoded and alpha is linear. */
public final class ColorInterpolation {
    public enum Space { SRGB, LINEAR_SRGB }
    public enum Alpha { STRAIGHT, PREMULTIPLIED }

    private ColorInterpolation() { }

    /**
     * Clamps progress and quantizes each output channel to the nearest byte.
     * Premultiplication is performed in the selected interpolation space. The packed
     * result is straight alpha; an interior premultiplied result with zero quantized
     * alpha has zero RGB. Endpoints preserve the original packed bits.
     */
    public static int lerpClamped(int from, int to, double progress, Space space, Alpha alpha) {
        Objects.requireNonNull(space, "space");
        Objects.requireNonNull(alpha, "alpha");
        double t = ScalarInterpolation.clampProgress(progress);
        if (t == 0.0) return from;
        if (t == 1.0) return to;
        double a = (from >>> 24) / 255.0;
        double b = (to >>> 24) / 255.0;
        double opacity = mix(a, b, t);
        int outAlpha = quantize(opacity);
        boolean premultiplied = alpha == Alpha.PREMULTIPLIED;
        if (premultiplied && outAlpha == 0) return 0;
        boolean linear = space == Space.LINEAR_SRGB;
        return outAlpha << 24
                | channel(from, to, 16, t, a, b, opacity, linear, premultiplied) << 16
                | channel(from, to, 8, t, a, b, opacity, linear, premultiplied) << 8
                | channel(from, to, 0, t, a, b, opacity, linear, premultiplied);
    }

    private static int channel(int from, int to, int shift, double t, double a, double b,
                               double opacity, boolean linear, boolean premultiplied) {
        double x = ((from >>> shift) & 255) / 255.0;
        double y = ((to >>> shift) & 255) / 255.0;
        if (linear) {
            x = decodeSrgb(x);
            y = decodeSrgb(y);
        }
        double result = premultiplied ? mix(x * a, y * b, t) / opacity : mix(x, y, t);
        return quantize(linear ? encodeSrgb(result) : result);
    }

    private static double mix(double a, double b, double t) {
        return Math.fma(b - a, t, a);
    }

    private static double decodeSrgb(double x) {
        return x <= 0.04045 ? x / 12.92 : Math.pow((x + 0.055) / 1.055, 2.4);
    }

    private static double encodeSrgb(double x) {
        return x <= 0.0031308 ? x * 12.92 : 1.055 * Math.pow(x, 1.0 / 2.4) - 0.055;
    }

    private static int quantize(double x) {
        return (int) Math.round(Math.max(0.0, Math.min(1.0, x)) * 255.0);
    }
}
