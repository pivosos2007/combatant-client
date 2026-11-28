/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.trail;

final class EnergyTrailMath {
    private EnergyTrailMath() {}

    static float clamp(float x) { return Math.max(0f, Math.min(1f, x)); }

    static float smooth(float x) {
        float t = clamp(x);
        return t * t * (3f - 2f * t);
    }

    static float power(float current, float speed, double seconds) {
        float target = clamp(speed / 0.25f);
        return current + (target - current) * (float) -Math.expm1(-Math.max(0, seconds) / 0.19);
    }

    static float opacity(float age, float seconds, float interval, float power, float brightness) {
        if (age < 0 || age >= 1) return 0;
        float remaining = 1 - age;
        return 0.0375f * power * brightness * smooth(seconds / (2 * interval)) * remaining * remaining;
    }

    static float width(float age, float shrink) { return 1 - clamp(age) * clamp(shrink); }

    static float drift(float age) {
        float t = clamp(age);
        return t * (float) Math.sqrt(t);
    }

    static float hash(int index, int salt) {
        int n = index * 0x9e3779b9 + salt * 0x85ebca6b;
        n ^= n >>> 16;
        n *= 0x7feb352d;
        n ^= n >>> 15;
        n *= 0x846ca68b;
        n ^= n >>> 16;
        return (n >>> 8) * 0x1.0p-24f;
    }
}
