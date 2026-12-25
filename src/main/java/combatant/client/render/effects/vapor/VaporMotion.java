/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.vapor;

public final class VaporMotion {
    private VaporMotion() {}

    public record Shape(float horizontal, float vertical, float lift, float envelope, float drift) {}

    public static Shape shape(float age, float burst, float rise, float radius, float height) {
        if (age < 0 || age >= burst + rise) return new Shape(0, 0, 0, 0, 0);
        if (age < burst) {
            float t = smooth(age / burst);
            float x = radius * t;
            float y = x * (0.55f + 0.30f * t);
            return new Shape(x, y, y * 0.55f, smooth(Math.min(1, t * 2)), 0.15f * t);
        }
        float t = (age - burst) / rise;
        float x = radius * (1 - 0.45f * t);
        float y = x * (0.85f + 1.15f * (float) Math.sin(Math.PI * smooth(Math.min(1, t * 1.2f))));
        return new Shape(x, y, radius * 0.85f * 0.55f + height * (float) Math.pow(t, 1.3),
                1 - smooth((t - 0.72f) / 0.28f), 0.15f + 0.85f * t);
    }

    /** Fades before the ellipsoid reaches the perspective singularity; both inputs are in clip-w units. */
    public static float nearProjectionFade(float centerW, float depthExtent) {
        if (!Float.isFinite(centerW) || !Float.isFinite(depthExtent) || depthExtent <= 0) return 0;
        float clearance = centerW - depthExtent;
        float margin = Math.max(0.08f, depthExtent * 0.20f);
        return smooth((clearance - margin) / Math.max(0.30f, depthExtent * 0.80f));
    }

    /** Radii in normalized texture coordinates, not NDC or pixels. */
    public static float screenProjectionFade(float radiusU, float radiusV) {
        if (!Float.isFinite(radiusU) || !Float.isFinite(radiusV) || radiusU <= 0 || radiusV <= 0) return 0;
        return 1 - smooth((Math.max(radiusU, radiusV) - 0.24f) / 0.20f);
    }

    public static float smooth(float t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    @FunctionalInterface
    public interface Emission { void accept(double fraction, double time); }

    public static final class Emitter {
        private double distance;
        private double nextTime = Double.NEGATIVE_INFINITY;

        public void reset() { distance = 0; nextTime = Double.NEGATIVE_INFINITY; }

        /**
         * Emits along a path segment at both the minimum spatial and temporal intervals.
         * Start, end, interval and callback timestamps must use the same time unit.
         */
        public void advance(double length, double start, double end, double spacing, double interval, Emission emission) {
            if (length <= 1e-6 || end <= start) return;
            double cursor = 0;
            while (cursor < length) {
                double spatial = cursor + Math.max(0, spacing - distance);
                double temporal = (nextTime - start) / (end - start) * length;
                double next = Math.max(spatial, temporal);
                if (next > length + 1e-9) {
                    distance = Math.min(spacing, distance + length - cursor);
                    break;
                }
                next = Math.min(length, next);
                double fraction = next / length;
                double time = start + (end - start) * fraction;
                emission.accept(fraction, time);
                nextTime = time + interval;
                distance = 0;
                cursor = next;
            }
        }
    }
}
