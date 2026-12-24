/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

import java.util.Objects;

/**
 * A scalar spatial field, independent of geometry, paint, material and attachment format.
 * Resolve the field in the common top-left logical target space before submitting any of its
 * consumers. Descendants must not renormalize it to their own bounds.
 *
 * <p>Coordinates are logical pixels before the field's inverse affine transform. The ramp
 * endpoints are in the transformed metric's units. Coverage is not geometry alpha.</p>
 */
public record UiCoverageField(Metric metric, Transform transform, float start, float end,
                              float from, float to, Curve curve) {
    public enum Metric {
        LINEAR(0), RADIAL(1), BOX(2);

        private final int code;
        Metric(int code) { this.code = code; }
        public int code() { return code; }
    }

    public enum Curve {
        LINEAR(0), SMOOTH(1);

        private final int code;
        Curve(int code) { this.code = code; }
        public int code() { return code; }
    }

    /** Inverse mapping: q = M * (logicalPosition - origin). */
    public record Transform(float originX, float originY, float xx, float xy, float yx, float yy) {
        public Transform {
            requireFinite(originX, "originX");
            requireFinite(originY, "originY");
            requireFinite(xx, "xx");
            requireFinite(xy, "xy");
            requireFinite(yx, "yx");
            requireFinite(yy, "yy");
            if ((double) xx * yy - (double) xy * yx == 0.0) {
                throw new IllegalArgumentException("Singular coverage field transform");
            }
        }

        public static Transform translated(float x, float y) {
            return new Transform(x, y, 1f, 0f, 0f, 1f);
        }
    }

    public UiCoverageField {
        Objects.requireNonNull(metric, "metric");
        Objects.requireNonNull(transform, "transform");
        Objects.requireNonNull(curve, "curve");
        requireFinite(start, "start");
        requireFinite(end, "end");
        if (end < start || !Float.isFinite(end - start)) {
            throw new IllegalArgumentException("Invalid coverage ramp interval");
        }
        requireFraction(from, "from");
        requireFraction(to, "to");
    }

    /** A linear ramp with a direction and extent authored in shared logical space. */
    public static UiCoverageField linear(float x0, float y0, float x1, float y1,
                                         float from, float to, Curve curve) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float extent = (float) Math.hypot(dx, dy);
        if (!(extent > 0f) || !Float.isFinite(extent)) {
            throw new IllegalArgumentException("Linear coverage field requires distinct finite endpoints");
        }
        float ux = dx / extent;
        float uy = dy / extent;
        return new UiCoverageField(Metric.LINEAR,
                new Transform(x0, y0, ux, uy, -uy, ux), 0f, extent, from, to, curve);
    }

    /** A filled, expanding disk: one inside, zero outside, with a centered feather. */
    public static UiCoverageField radialWave(float x, float y, float radius, float feather, Curve curve) {
        if (!Float.isFinite(radius) || !Float.isFinite(feather) || radius < 0f || feather < 0f) {
            throw new IllegalArgumentException("Invalid coverage wave radius or feather");
        }
        float half = feather * 0.5f;
        return new UiCoverageField(Metric.RADIAL, Transform.translated(x, y),
                radius - half, radius + half, 1f, 0f, curve);
    }

    /** Converts this authored field into target space under target = origin + authored * scale.
     * Ramp endpoints remain in the authored metric; only the inverse coordinate mapping changes.
     */
    public UiCoverageField rebase(float x, float y, float scaleX, float scaleY) {
        requireFinite(x, "anchorX");
        requireFinite(y, "anchorY");
        if (!(scaleX > 0f) || !(scaleY > 0f) || !Float.isFinite(scaleX) || !Float.isFinite(scaleY))
            throw new IllegalArgumentException("Coverage anchor requires finite positive scales");
        if (x == 0f && y == 0f && scaleX == 1f && scaleY == 1f) return this;
        Transform t = transform;
        var mapped = new Transform(
                (float) ((double) x + (double) t.originX() * scaleX),
                (float) ((double) y + (double) t.originY() * scaleY),
                t.xx() / scaleX, t.xy() / scaleY, t.yx() / scaleX, t.yy() / scaleY);
        return new UiCoverageField(metric, mapped, start, end, from, to, curve);
    }

    /** CPU reference for the GLSL evaluator; no geometry bounds or framebuffer sampling. */
    public float sample(float logicalX, float logicalY) {
        requireFinite(logicalX, "logicalX");
        requireFinite(logicalY, "logicalY");
        float dx = logicalX - transform.originX();
        float dy = logicalY - transform.originY();
        float x = transform.xx() * dx + transform.xy() * dy;
        float y = transform.yx() * dx + transform.yy() * dy;
        float value = switch (metric) {
            case LINEAR -> x;
            case RADIAL -> (float) Math.hypot(x, y);
            case BOX -> Math.max(Math.abs(x), Math.abs(y));
        };
        if (start == end) return value < start ? from : to;
        float t = Math.clamp((value - start) / (end - start), 0f, 1f);
        if (curve == Curve.SMOOTH) t = t * t * (3f - 2f * t);
        return from + (to - from) * t;
    }

    private static void requireFinite(float value, String name) {
        if (!Float.isFinite(value)) throw new IllegalArgumentException("Non-finite coverage " + name);
    }

    private static void requireFraction(float value, String name) {
        requireFinite(value, name);
        if (value < 0f || value > 1f) throw new IllegalArgumentException("Coverage " + name + " outside [0,1]");
    }
}
