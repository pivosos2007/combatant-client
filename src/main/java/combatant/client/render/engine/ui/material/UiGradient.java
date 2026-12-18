/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import combatant.client.render.engine.ui.geometry.UiRect;
import java.util.Objects;

/** Independent paint domain and immutable stops. Local coordinates are relative to the paint reference box. */
public record UiGradient(Domain domain, UiGradientStops stops) {
    public UiGradient {
        Objects.requireNonNull(domain, "domain");
        Objects.requireNonNull(stops, "stops");
    }

    public sealed interface Domain permits Linear, AffineLinear, Radial, Conic {
        Parameters resolve(UiRect bounds);
    }
    /** Combatant angle convention: 0 points right, 90 down. Positive offset advances the color line. */
    public record Linear(float angleDeg, float offsetPx) implements Domain {
        public Linear { finite(angleDeg, offsetPx); }
        @Override public Parameters resolve(UiRect bounds) {
            validateBounds(bounds);
            double angle = Math.toRadians((double) angleDeg % 360.0);
            double x = Math.cos(angle), y = Math.sin(angle);
            double px = bounds.width() * x, py = bounds.height() * y;
            double min = Math.min(0.0, px) + Math.min(0.0, py);
            double range = Math.abs(px) + Math.abs(py);
            if (!(range > 0.0)) throw new IllegalArgumentException("Degenerate linear gradient domain");
            return new Parameters(0, (float) (x / range), (float) (y / range),
                    (float) ((offsetPx - min) / range), 0f, range);
        }
    }
    /**
     * Native affine linear coordinate evaluated relative to a reference rectangle. Unlike
     * an angle-based gradient, this preserves an independently authored line after shear,
     * reflection and nonuniform scaling. No new shader kind or table layout is required.
     *
     * @param u coefficient of local X divided by reference width
     * @param v coefficient of local Y divided by reference height
     * @param bias coordinate at the reference origin
     */
    public record AffineLinear(float u, float v, float bias) implements Domain {
        public AffineLinear {
            finite(u, v, bias);
            if (u == 0f && v == 0f) throw new IllegalArgumentException("Degenerate affine linear gradient");
        }
        @Override public Parameters resolve(UiRect bounds) {
            validateBounds(bounds);
            double x = (double) u / bounds.width(), y = (double) v / bounds.height();
            return new Parameters(0, (float) x, (float) y, bias, 0f, 1.0 / Math.hypot(x, y));
        }
    }

    /** Explicit ellipse: center and radii are fractions of reference width and height. */
    public record Radial(float centerX, float centerY, float radiusX, float radiusY) implements Domain {
        public Radial {
            finite(centerX, centerY, radiusX, radiusY);
            if (!(radiusX > 0f) || !(radiusY > 0f)) throw new IllegalArgumentException("Positive radial radii required");
        }
        @Override public Parameters resolve(UiRect bounds) {
            validateBounds(bounds);
            double rx = (double) radiusX * bounds.width(), ry = (double) radiusY * bounds.height();
            return new Parameters(1, centerX * bounds.width(), centerY * bounds.height(),
                    (float) (1.0 / rx), (float) (1.0 / ry), rx);
        }
    }
    /** CSS angular convention: 0 points up, turns increase clockwise. Center uses reference fractions. */
    public record Conic(float centerX, float centerY, float startAngleDeg) implements Domain {
        public Conic { finite(centerX, centerY, startAngleDeg); }
        @Override public Parameters resolve(UiRect bounds) {
            validateBounds(bounds);
            return new Parameters(2, centerX * bounds.width(), centerY * bounds.height(),
                    (float) (((double) startAngleDeg % 360.0) / 360.0), 0f, 0.0);
        }
    }

    /** Per-draw numeric domain payload. Stop table identity is independent of the reference box. */
    public record Parameters(int kind, float x, float y, float z, float w, double stopBasisPx) {
        public Parameters {
            finite(x, y, z, w);
            if (kind < 0 || kind > 2 || !Double.isFinite(stopBasisPx) || stopBasisPx < 0.0
                    || (kind == 1 && (!(z > 0f) || !(w > 0f)))
                    || (kind == 0 && x == 0f && y == 0f))
                throw new IllegalArgumentException("Unrepresentable gradient domain");
        }
        public double coordinate(double localX, double localY) {
            if (!Double.isFinite(localX) || !Double.isFinite(localY)) throw new IllegalArgumentException("Invalid gradient point");
            if (kind == 0) return localX * x + localY * y + z;
            double dx = localX - x, dy = localY - y;
            if (kind == 1) return Math.hypot(dx * z, dy * w);
            if (dx == 0.0 && dy == 0.0) return 0.0;
            double turns = Math.atan2(dx, -dy) / (2.0 * Math.PI) - z;
            return turns - Math.floor(turns);
        }
    }

    private static void validateBounds(UiRect b) {
        Objects.requireNonNull(b, "gradient reference bounds");
        finite(b.x(), b.y(), b.width(), b.height());
        if (!(b.width() > 0f) || !(b.height() > 0f)) throw new IllegalArgumentException("Positive gradient reference bounds required");
    }
    private static void finite(float... values) {
        for (float v : values) if (!Float.isFinite(v)) throw new IllegalArgumentException("Nonfinite gradient domain");
    }
}
