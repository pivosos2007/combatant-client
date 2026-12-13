/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.interpolation;

import combatant.client.runtime.animation.AnimationValueType;

import java.util.Objects;

/** Component-wise float interpolation into caller-owned storage. Overlapping slices are supported. */
public final class VectorInterpolation {
    private VectorInterpolation() { }

    public static void lerpClamped(AnimationValueType type, float[] from, int fromOffset,
                                   float[] to, int toOffset, double progress, float[] out, int outOffset) {
        lerp(type, from, fromOffset, to, toOffset, ScalarInterpolation.clampProgress(progress), out, outOffset);
    }

    /** Invalid layout, input or result leaves the output slice unchanged. */
    public static void lerp(AnimationValueType type, float[] from, int fromOffset,
                            float[] to, int toOffset, double progress, float[] out, int outOffset) {
        int lanes = switch (type) {
            case VECTOR2 -> 2;
            case VECTOR3 -> 3;
            case VECTOR4 -> 4;
            default -> throw new IllegalArgumentException("Not a vector layout: " + type);
        };
        Objects.checkFromIndexSize(fromOffset, lanes, from.length);
        Objects.checkFromIndexSize(toOffset, lanes, to.length);
        Objects.checkFromIndexSize(outOffset, lanes, out.length);
        float x = ScalarInterpolation.lerp(from[fromOffset], to[toOffset], progress);
        float y = ScalarInterpolation.lerp(from[fromOffset + 1], to[toOffset + 1], progress);
        float z = lanes >= 3 ? ScalarInterpolation.lerp(from[fromOffset + 2], to[toOffset + 2], progress) : 0f;
        float w = lanes == 4 ? ScalarInterpolation.lerp(from[fromOffset + 3], to[toOffset + 3], progress) : 0f;
        out[outOffset] = x;
        out[outOffset + 1] = y;
        if (lanes >= 3) out[outOffset + 2] = z;
        if (lanes == 4) out[outOffset + 3] = w;
    }
}
