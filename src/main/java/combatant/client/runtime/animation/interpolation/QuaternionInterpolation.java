/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.interpolation;

import java.util.Objects;

/** Normalized shortest-path quaternion interpolation in XYZW order. */
public final class QuaternionInterpolation {
    public enum Mode { SLERP, NLERP }

    private QuaternionInterpolation() { }

    /**
     * Clamps finite progress to [0,1] and writes a unit quaternion to a caller-owned slice.
     * Inputs need not be normalized but must be finite and nonzero. The target may be
     * sign-negated to follow the shortest arc (the represented endpoint rotation is unchanged).
     * SLERP uses NLERP for near-parallel inputs (dot > 0.9995). Overlapping slices are allowed.
     * Invalid inputs leave the destination unchanged.
     */
    public static void lerpClamped(Mode mode, float[] from, int fromOffset, float[] to, int toOffset,
                                   double progress, float[] out, int outOffset) {
        Objects.requireNonNull(mode, "mode");
        Objects.checkFromIndexSize(fromOffset, 4, from.length);
        Objects.checkFromIndexSize(toOffset, 4, to.length);
        Objects.checkFromIndexSize(outOffset, 4, out.length);
        double t = ScalarInterpolation.clampProgress(progress);
        double ax = from[fromOffset], ay = from[fromOffset + 1], az = from[fromOffset + 2], aw = from[fromOffset + 3];
        double bx = to[toOffset], by = to[toOffset + 1], bz = to[toOffset + 2], bw = to[toOffset + 3];
        double ai = inverseNorm(ax, ay, az, aw), bi = inverseNorm(bx, by, bz, bw);
        ax *= ai; ay *= ai; az *= ai; aw *= ai;
        bx *= bi; by *= bi; bz *= bi; bw *= bi;
        double dot = ax * bx + ay * by + az * bz + aw * bw;
        if (dot < 0.0) {
            bx = -bx; by = -by; bz = -bz; bw = -bw;
            dot = -dot;
        }
        double u = 1.0 - t, v = t;
        if (mode == Mode.SLERP && dot <= 0.9995 && t > 0.0 && t < 1.0) {
            double angle = Math.acos(Math.min(1.0, dot));
            double inverseSin = 1.0 / Math.sin(angle);
            u = Math.sin((1.0 - t) * angle) * inverseSin;
            v = Math.sin(t * angle) * inverseSin;
        }
        double x = u * ax + v * bx, y = u * ay + v * by;
        double z = u * az + v * bz, w = u * aw + v * bw;
        double inv = inverseNorm(x, y, z, w);
        out[outOffset] = (float) (x * inv);
        out[outOffset + 1] = (float) (y * inv);
        out[outOffset + 2] = (float) (z * inv);
        out[outOffset + 3] = (float) (w * inv);
    }

    private static double inverseNorm(double x, double y, double z, double w) {
        double squared = x * x + y * y + z * z + w * w;
        if (!(squared > 0.0) || !Double.isFinite(squared)) {
            throw new IllegalArgumentException("Quaternion must be finite and nonzero");
        }
        return 1.0 / Math.sqrt(squared);
    }
}
