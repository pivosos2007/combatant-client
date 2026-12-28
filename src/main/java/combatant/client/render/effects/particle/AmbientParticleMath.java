/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.particle;

import org.joml.Vector3f;

public final class AmbientParticleMath {
    private static final double NORMALIZE_EPSILON = 9.999999747378752E-6;

    private AmbientParticleMath() {}

    /** Writes the normalized vector into {@code out[0..2]} with Minecraft's zero-length cutoff. */
    public static void normalize(double x, double y, double z, double[] out) {
        double length = Math.sqrt(x * x + y * y + z * z);
        if (length < NORMALIZE_EPSILON) {
            out[0] = 0.0;
            out[1] = 0.0;
            out[2] = 0.0;
            return;
        }
        out[0] = x / length;
        out[1] = y / length;
        out[2] = z / length;
    }

    /** Writes the cross product into {@code out[0..2]}. */
    public static void cross(double ax, double ay, double az,
                             double bx, double by, double bz, double[] out) {
        out[0] = ay * bz - az * by;
        out[1] = az * bx - ax * bz;
        out[2] = ax * by - ay * bx;
    }

    /** Age is normalized to one fade interval; the full lifetime spans two intervals. */
    public static float spriteAlpha(double age) {
        return (float) Math.max(0, Math.min(age, 2 - age));
    }

    static SpriteGradient spriteGradient(float angle) {
        double radians = Math.toRadians(angle);
        double x = Math.cos(radians);
        double y = Math.sin(radians);
        double extent = Math.abs(x) + Math.abs(y);
        return new SpriteGradient((float) (0.5 + 0.5 * (-x - y) / extent),
                (float) (0.5 + 0.5 * (x - y) / extent),
                (float) (0.5 + 0.5 * (x + y) / extent),
                (float) (0.5 + 0.5 * (-x + y) / extent));
    }

    record SpriteGradient(float bottomLeft, float bottomRight, float topRight, float topLeft) {}

    static void spriteBasis(Vector3f cameraRight, Vector3f cameraUp, float cosine, float sine,
                            float half, Vector3f right, Vector3f up) {
        right.set(cameraRight).mul(cosine).fma(sine, cameraUp).mul(half);
        up.set(cameraRight).mul(-sine).fma(cosine, cameraUp).mul(half);
    }

    /** Age and lifetime are in seconds. */
    public static float dashAlpha(double age, double life) {
        if (life <= 0 || age <= 0 || age >= life) return 0;
        return smooth(age / 0.1) * smooth((1 - age / life) / 0.38);
    }

    public static float dashWidth(float t, float belly) {
        float remaining = 1 - t;
        return smooth(t / Math.max(0.02f, belly)) * (0.16f + 0.84f * remaining * remaining);
    }

    public static float headGlow(float t) {
        float x = Math.max(0, 1 - t / 0.55f);
        return x * x;
    }

    private static float smooth(double t) {
        float x = (float) Math.max(0, Math.min(1, t));
        return x * x * (3 - 2 * x);
    }
}
