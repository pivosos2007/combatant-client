/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.shockwave;

public final class RiftGeometry {
    public static final int SEGMENTS = 12;
    public static final int MAX_BRANCHES = 16;
    public static final int VECTORS_PER_BRANCH = 8;
    private static final float TAU = (float) (2 * Math.PI);

    private RiftGeometry() {}

    public static float envelope(float progress) {
        return smooth(0, 0.12f, progress) * clamp((1 - progress) / 0.08f);
    }

    public static float extent(float radius, float chaos, float width) {
        return radius * (1.15f + 0.17f * chaos + 0.60f * width);
    }

    // 13 XZ points, pulse and phase, then bounding circle and dotness; eight vec4s.
    public static void sample(float radius, float chaos, float seed, int index, int count,
                              float progress, float time, float[] out) {
        int salt = Float.floatToIntBits(seed) ^ (index * 0x9e3779b9);
        float h1 = random(salt, 1), h2 = random(salt, 2), h3 = random(salt, 3);
        float h4 = random(salt, 4), h5 = random(salt, 5), h6 = random(salt, 6);
        float h7 = random(salt, 7), h8 = random(salt, 8), h9 = random(salt, 9);
        float h10 = random(salt, 10);
        float lag = 0.22f + 0.16f * h2;
        float start, end;
        if (progress < 0.52f) {
            float p = clamp((progress - 0.10f * h9) / 0.40f);
            start = smooth(lag, 1, p);
            end = smooth(0, 0.72f, p);
        } else {
            float p = clamp((progress - 0.52f - 0.06f * h10) / 0.36f);
            start = 1 - smooth(0, 0.72f, p);
            end = 1 - smooth(lag, 1, p);
        }
        float dotness = 1 - smooth(0, 0.22f, end - start);
        float angle = TAU * (index + 0.5f + (h1 - 0.5f) * 0.9f) / count;
        float curl = (h3 - 0.5f) * 2.4f * chaos;
        float reach = radius * (0.55f + 0.45f * h2);
        float phase = h6 * TAU;
        float t = time * (1.2f + h5) + seed;
        float wobX = dotness * radius * 0.025f * (float) Math.sin(time * 6.3 + h1 * TAU);
        float wobZ = dotness * radius * 0.025f * (float) Math.cos(time * 5.1 + h2 * TAU);
        for (int i = 0; i <= SEGMENTS; i++) {
            float s = start + (end - start) * i / SEGMENTS;
            float a = angle + curl * s * s;
            float lateral = (radius * 0.09f * chaos * (0.5f + h4)
                    * (float) Math.sin((6 + 7 * h5) * s + phase - t)
                    + radius * 0.022f * chaos * (0.5f + h7)
                    * (float) Math.sin((10 + 6 * h8) * s - phase * 2 + t * 1.7f)) * smooth(0, 0.35f, s);
            float x = (float) Math.cos(a), z = (float) Math.sin(a);
            out[i * 2] = x * reach * s - z * lateral + wobX;
            out[i * 2 + 1] = z * reach * s + x * lateral + wobZ;
        }
        out[26] = 1 + 0.35f * (float) Math.sin(time * 7 + h3 * TAU);
        out[27] = phase;
        float cx = (out[0] + out[24]) * 0.5f, cz = (out[1] + out[25]) * 0.5f;
        float bound = 0;
        for (int i = 0; i <= SEGMENTS; i++) {
            float x = out[i * 2] - cx, z = out[i * 2 + 1] - cz;
            bound = Math.max(bound, x * x + z * z);
        }
        out[28] = cx;
        out[29] = cz;
        out[30] = (float) Math.sqrt(bound);
        out[31] = dotness;
    }

    private static float random(int seed, int channel) {
        int n = seed + channel * 0x9e3779b9;
        n ^= n >>> 16;
        n *= 0x7feb352d;
        n ^= n >>> 15;
        n *= 0x846ca68b;
        n ^= n >>> 16;
        return (n >>> 8) * 0x1.0p-24f;
    }

    private static float smooth(float a, float b, float x) {
        float t = clamp((x - a) / (b - a));
        return t * t * (3 - 2 * t);
    }

    private static float clamp(float x) { return Math.max(0, Math.min(1, x)); }
}
