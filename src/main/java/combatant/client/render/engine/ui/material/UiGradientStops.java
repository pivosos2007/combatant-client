/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import java.util.Arrays;
import java.util.Objects;

/** Immutable resolved color-stop sequence. Positions are in gradient-domain units, not clamped to [0,1]. */
public final class UiGradientStops {
    public enum Spread {
        PAD(0), REPEAT(1);
        private final int code;
        Spread(int code) { this.code = code; }
        public int code() { return code; }
    }
    public enum Interpolation {
        STRAIGHT_SRGB(0), PREMULTIPLIED_SRGB(1), PREMULTIPLIED_LINEAR_SRGB(2);
        private final int code;
        Interpolation(int code) { this.code = code; }
        public int code() { return code; }
    }

    private final float[] positions;
    private final int[] argb;
    private final Spread spread;
    private final Interpolation interpolation;
    private final boolean visibleAlpha;

    private UiGradientStops(float[] positions, int[] argb, Spread spread, Interpolation interpolation) {
        this.positions = positions;
        this.argb = argb;
        this.spread = Objects.requireNonNull(spread, "spread");
        this.interpolation = Objects.requireNonNull(interpolation, "interpolation");
        int combined = 0;
        for (int color : argb) combined |= color;
        visibleAlpha = (combined >>> 24) != 0;
        float period = positions[positions.length - 1] - positions[0];
        if (!Float.isFinite(period) || (spread == Spread.REPEAT && !(period > 0f))) {
            throw new IllegalArgumentException("Gradient stop range is not representable; repeating gradients require a positive period");
        }
    }

    /**
     * Resolves authored percentage + logical-pixel positions, using the actual gradient line basis.
     * NaN fraction denotes an omitted position (its length must be zero). A null lengths array is all zero.
     * A double-position stop is supplied as two entries with the same color. No sorting: author order matters.
     */
    public static UiGradientStops resolve(float[] fractions, float[] lengthsPx, int[] colors,
                                          double basisPx, Spread spread, Interpolation interpolation) {
        Objects.requireNonNull(fractions, "fractions");
        Objects.requireNonNull(colors, "colors");
        int n = colors.length;
        if (n == 0 || fractions.length != n || (lengthsPx != null && lengthsPx.length != n))
            throw new IllegalArgumentException("Gradient stop arrays must have the same nonzero length");
        if (!Double.isFinite(basisPx) || basisPx < 0.0) throw new IllegalArgumentException("Invalid gradient stop basis");
        // Header and pairs use an int-addressable byte buffer; device-specific bounds are checked by the RHI.
        Math.addExact(16, Math.multiplyExact(n, 8));
        float[] p = new float[n];
        for (int i = 0; i < n; i++) {
            float f = fractions[i], length = lengthsPx == null ? 0f : lengthsPx[i];
            if (!Float.isFinite(length) || (Float.isNaN(f) && length != 0f)
                    || (!Float.isNaN(f) && !Float.isFinite(f)) || (length != 0f && basisPx == 0.0))
                throw new IllegalArgumentException("Invalid gradient stop position at " + i);
            p[i] = Float.isNaN(f) ? Float.NaN : (float) (f + (length == 0f ? 0.0 : length / basisPx));
            if (!Float.isNaN(f) && !Float.isFinite(p[i])) throw new IllegalArgumentException("Gradient stop position overflow at " + i);
        }
        if (Float.isNaN(p[0])) p[0] = 0f;
        if (Float.isNaN(p[n - 1])) p[n - 1] = 1f;
        int previous = 0;
        for (int i = 1; i < n; i++) {
            if (Float.isNaN(p[i])) continue;
            p[i] = Math.max(p[i], p[previous]);
            for (int k = previous + 1; k < i; k++) {
                double f = (double) (k - previous) / (i - previous);
                p[k] = (float) ((1.0 - f) * p[previous] + f * p[i]);
            }
            previous = i;
        }
        return new UiGradientStops(p, colors.clone(), spread, interpolation);
    }

    public static UiGradientStops of(float[] positions, int[] colors, Spread spread, Interpolation interpolation) {
        return resolve(positions, null, colors, 0.0, spread, interpolation);
    }
    public int count() { return positions.length; }
    public float position(int index) { return positions[index]; }
    public int color(int index) { return argb[index]; }
    public Spread spread() { return spread; }
    public Interpolation interpolation() { return interpolation; }
    public boolean hasVisibleAlpha() { return visibleAlpha; }

    public UiGradientStops withAlphaScale(float factor) {
        if (!Float.isFinite(factor) || factor < 0f || factor > 1f) throw new IllegalArgumentException("Invalid alpha factor");
        if (factor == 1f) return this;
        int[] colors = argb.clone();
        for (int i = 0; i < colors.length; i++) {
            int c = colors[i];
            colors[i] = (c & 0x00ffffff) | (Math.round((c >>> 24) * factor) << 24);
        }
        return new UiGradientStops(positions, colors, spread, interpolation);
    }

    /** Reference evaluation at a resolved domain coordinate, with the same right-continuous hard stops as the shader. */
    public int sampleArgb(double coordinate) {
        if (!Double.isFinite(coordinate)) throw new IllegalArgumentException("Nonfinite gradient coordinate");
        int n = count();
        if (n == 1) return argb[0];
        double first = positions[0], last = positions[n - 1];
        if (spread == Spread.REPEAT) {
            double period = last - first;
            double q = (coordinate - first) % period;
            coordinate = first + (q < 0.0 ? q + period : q);
        }
        if (coordinate < first) return argb[0];
        if (coordinate >= last) return argb[n - 1];
        int lo = 0, hi = n;
        while (lo < hi) {
            int mid = lo + ((hi - lo) >>> 1);
            if (positions[mid] <= coordinate) lo = mid + 1; else hi = mid;
        }
        int left = lo - 1;
        double fraction = (coordinate - positions[left]) / ((double) positions[lo] - positions[left]);
        return interpolate(argb[left], argb[lo], fraction, interpolation);
    }

    private static int interpolate(int a, int b, double t, Interpolation mode) {
        double aa = (a >>> 24) / 255.0, ba = (b >>> 24) / 255.0;
        double alpha = aa + (ba - aa) * t;
        int result = channel(alpha) << 24;
        for (int shift = 0; shift <= 16; shift += 8) {
            double x = ((a >>> shift) & 255) / 255.0, y = ((b >>> shift) & 255) / 255.0;
            if (mode == Interpolation.PREMULTIPLIED_LINEAR_SRGB) { x = linear(x); y = linear(y); }
            if (mode != Interpolation.STRAIGHT_SRGB) { x *= aa; y *= ba; }
            double v = x + (y - x) * t;
            if (mode != Interpolation.STRAIGHT_SRGB) v = alpha > 0.0 ? v / alpha : 0.0;
            if (mode == Interpolation.PREMULTIPLIED_LINEAR_SRGB) v = srgb(v);
            result |= channel(v) << shift;
        }
        return result;
    }
    private static double linear(double x) { return x <= 0.04045 ? x / 12.92 : Math.pow((x + 0.055) / 1.055, 2.4); }
    private static double srgb(double x) { return x <= 0.0031308 ? x * 12.92 : 1.055 * Math.pow(x, 1.0 / 2.4) - 0.055; }
    private static int channel(double x) { return (int) Math.round(Math.max(0.0, Math.min(1.0, x)) * 255.0); }

    @Override public boolean equals(Object other) {
        return this == other || other instanceof UiGradientStops stops && spread == stops.spread
                && interpolation == stops.interpolation && Arrays.equals(positions, stops.positions) && Arrays.equals(argb, stops.argb);
    }
    @Override public int hashCode() {
        int hash = 31 * Arrays.hashCode(positions) + Arrays.hashCode(argb);
        return 31 * (31 * hash + spread.hashCode()) + interpolation.hashCode();
    }
}
