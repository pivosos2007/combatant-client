/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.interpolation;

import combatant.client.runtime.animation.AnimationValueType;
import org.junit.jupiter.api.Test;

import static combatant.client.runtime.animation.AnimationValueType.*;
import static combatant.client.runtime.animation.interpolation.ColorInterpolation.Alpha.*;
import static combatant.client.runtime.animation.interpolation.ColorInterpolation.Space.*;
import static combatant.client.runtime.animation.interpolation.QuaternionInterpolation.Mode.*;
import static org.junit.jupiter.api.Assertions.*;

class InterpolationTest {
    @Test void layoutsExposePrimitiveLaneCountsWithoutConflatingTypes() {
        assertEquals(AnimationValueType.Storage.FLOAT32, FLOAT.storage());
        assertEquals(AnimationValueType.Storage.FLOAT64, DOUBLE.storage());
        assertEquals(AnimationValueType.Storage.FLOAT64, ANGLE_RADIANS.storage());
        assertEquals(AnimationValueType.Storage.INT32, ARGB8.storage());
        assertEquals(1, FLOAT.lanes());
        assertEquals(2, VECTOR2.lanes());
        assertEquals(3, VECTOR3.lanes());
        assertEquals(4, VECTOR4.lanes());
        assertEquals(4, QUATERNION.lanes());
        assertNotEquals(VECTOR4, QUATERNION);
    }

    @Test void scalarEndpointsExtrapolationAndLargeFiniteValues() {
        assertEquals(2f, ScalarInterpolation.lerpClamped(2f, 4f, -1.0));
        assertEquals(4f, ScalarInterpolation.lerpClamped(2f, 4f, 2.0));
        assertEquals(6f, ScalarInterpolation.lerp(2f, 4f, 2.0));
        assertEquals(0.0, ScalarInterpolation.lerp(-Double.MAX_VALUE, Double.MAX_VALUE, 0.5));
        assertEquals(0f, ScalarInterpolation.lerp(-Float.MAX_VALUE, Float.MAX_VALUE, 0.5));
        assertEquals(Double.MAX_VALUE, ScalarInterpolation.lerp(Double.MAX_VALUE, Double.MAX_VALUE, 1e100));
        assertEquals(1.0, ScalarInterpolation.lerp(Double.MAX_VALUE, 1.0, 1.0));
        assertEquals(Float.floatToRawIntBits(-0f), Float.floatToRawIntBits(ScalarInterpolation.lerp(-0f, 1f, 0.0)));
        assertThrows(IllegalArgumentException.class, () -> ScalarInterpolation.lerp(Float.MAX_VALUE, -Float.MAX_VALUE, 2.0));
        assertThrows(IllegalArgumentException.class, () -> ScalarInterpolation.lerp(Double.MAX_VALUE, -Double.MAX_VALUE, 2.0));
        assertThrows(IllegalArgumentException.class, () -> ScalarInterpolation.lerp(1.0, Double.NaN, 0.0));
        assertThrows(IllegalArgumentException.class, () -> ScalarInterpolation.lerpClamped(0f, 1f, Double.POSITIVE_INFINITY));
    }

    @Test void nativePrecisionCoefficientPreservesExistingFrameArithmetic() {
        float[] inputs = {-Float.MAX_VALUE, -20.25f, -0f, 0f, 0.3f, 1f, Float.MAX_VALUE};
        float[] factors = {-1f, -0f, 0f, 0.125f, 0.6f, 1f, 2f, Float.NaN, Float.POSITIVE_INFINITY};
        for (float from : inputs) for (float to : inputs) for (float t : factors) {
            float expected = from + (to - from) * Math.max(0f, Math.min(1f, t));
            assertEquals(Float.floatToIntBits(expected), Float.floatToIntBits(
                    ScalarInterpolation.lerpClampedNativePrecision(from, to, t)));
        }
        assertEquals(0.0, ScalarInterpolation.lerpClampedNativePrecision(-1.0, 1.0, 0.5));
        assertTrue(Double.isNaN(ScalarInterpolation.lerpClampedNativePrecision(
                -Double.MAX_VALUE, Double.MAX_VALUE, 0.0)));
    }

    @Test void coefficientRateAndSnapPreserveExistingFloatPolicy() {
        float[] inputs = {-20f, -0f, 0f, 1f, 100f, Float.NaN, Float.POSITIVE_INFINITY};
        for (float from : inputs) for (float to : inputs) for (float dt : inputs) for (float rate : inputs) {
            float expected = from + (to - from) * Math.max(0f, Math.min(1f, dt * rate));
            assertEquals(Float.floatToIntBits(expected), Float.floatToIntBits(
                    ScalarInterpolation.stepByRateIeee(from, to, dt, rate)));
        }
        assertEquals(1f, ScalarInterpolation.snapWithinIeee(.75f, 1f, .25f));
        assertEquals(.75f, ScalarInterpolation.snapWithinIeee(.75f, 1f, -.25f));
        assertEquals(.75f, ScalarInterpolation.snapWithinIeee(.75f, 1f, Float.NaN));
    }

    @Test void vectorSlicesAllowOverlapAndRejectInvalidInputAtomically() {
        float[] values = {1, 2, 3, 5, 6, 7, 99};
        VectorInterpolation.lerp(VECTOR3, values, 0, values, 3, 0.5, values, 1);
        assertArrayEquals(new float[]{1, 3, 4, 5, 6, 7, 99}, values, 0f);
        float[] out = {9, 9, 9, 9};
        VectorInterpolation.lerpClamped(VECTOR2, new float[]{1, 2}, 0, new float[]{4, 8}, 0, 2, out, 1);
        assertArrayEquals(new float[]{9, 4, 8, 9}, out, 0f);
        VectorInterpolation.lerp(VECTOR4, new float[]{1, 2, 3, 4}, 0, new float[]{2, 3, 4, 5}, 0, 2, out, 0);
        assertArrayEquals(new float[]{3, 4, 5, 6}, out, 0f);
        assertThrows(IllegalArgumentException.class, () -> VectorInterpolation.lerp(VECTOR3,
                new float[]{1, 2, Float.NaN}, 0, new float[]{3, 4, 5}, 0, 0.5, out, 0));
        assertThrows(IllegalArgumentException.class, () -> VectorInterpolation.lerp(QUATERNION, out, 0, out, 0, 0.5, out, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> VectorInterpolation.lerp(VECTOR4, out, 0, out, 0, 0.5, out, 1));
        assertArrayEquals(new float[]{3, 4, 5, 6}, out, 0f);
    }

    @Test void anglesCrossTheSeamAndChooseDeterministicHalfTurn() {
        double from = Math.toRadians(170), to = Math.toRadians(-170);
        assertEquals(Math.toRadians(20), AngleInterpolation.shortestDelta(from, to), 1e-14);
        assertEquals(Math.PI, Math.abs(AngleInterpolation.lerp(from, to, 0.5)), 1e-14);
        assertEquals(-Math.PI, AngleInterpolation.normalize(Math.PI));
        assertEquals(-Math.PI, AngleInterpolation.shortestDelta(0, Math.PI));
        assertEquals(-Math.PI / 2, AngleInterpolation.lerp(0, Math.PI, 0.5), 1e-14);
        assertEquals(-Math.PI / 2, AngleInterpolation.lerp(0, Math.PI / 2, 3), 1e-14);
        assertEquals(to, AngleInterpolation.lerpClamped(from, to, 2));
        assertTrue(Double.isFinite(AngleInterpolation.shortestDelta(-Double.MAX_VALUE, Double.MAX_VALUE)));
        assertThrows(IllegalArgumentException.class, () -> AngleInterpolation.normalize(Double.POSITIVE_INFINITY));
    }

    @Test void colorSpaceAndAlphaPoliciesAreExplicit() {
        assertEquals(0xFF808080, ColorInterpolation.lerpClamped(0xFF000000, 0xFFFFFFFF, 0.5, SRGB, STRAIGHT));
        assertEquals(0xFFBCBCBC, ColorInterpolation.lerpClamped(0xFF000000, 0xFFFFFFFF, 0.5, LINEAR_SRGB, STRAIGHT));
        assertEquals(0x80800080, ColorInterpolation.lerpClamped(0x00FF0000, 0xFF0000FF, 0.5, SRGB, STRAIGHT));
        assertEquals(0x800000FF, ColorInterpolation.lerpClamped(0x00FF0000, 0xFF0000FF, 0.5, SRGB, PREMULTIPLIED));
        assertEquals(0x800000FF, ColorInterpolation.lerpClamped(0x00FF0000, 0xFF0000FF, 0.5, LINEAR_SRGB, PREMULTIPLIED));
        assertEquals(0, ColorInterpolation.lerpClamped(0x00FF0000, 0x0000FF00, 0.5, LINEAR_SRGB, PREMULTIPLIED));
        assertEquals(0, ColorInterpolation.lerpClamped(0x00FF0000, 0x010000FF, 0.1, SRGB, PREMULTIPLIED));
        assertEquals(0x00FF0000, ColorInterpolation.lerpClamped(0x00FF0000, 0xFF0000FF, -1, SRGB, PREMULTIPLIED));
        assertEquals(0xFF0000FF, ColorInterpolation.lerpClamped(0x00FF0000, 0xFF0000FF, 2, SRGB, PREMULTIPLIED));
        assertThrows(IllegalArgumentException.class, () -> ColorInterpolation.lerpClamped(0, -1, Double.NaN, SRGB, STRAIGHT));
    }

    @Test void quaternionNormalizationShortestArcAndAliasing() {
        float[] from = {0, 0, 0, 2};
        float[] to = {0, 0, 3, 0};
        float[] out = new float[4];
        QuaternionInterpolation.lerpClamped(SLERP, from, 0, to, 0, 0.25, out, 0);
        assertArrayEquals(new float[]{0, 0, (float) Math.sin(Math.PI / 8), (float) Math.cos(Math.PI / 8)}, out, 1e-6f);
        QuaternionInterpolation.lerpClamped(NLERP, from, 0, to, 0, 0.25, out, 0);
        assertEquals((float) (0.25 / Math.hypot(0.25, 0.75)), out[2], 1e-6f);
        QuaternionInterpolation.lerpClamped(SLERP, from, 0, new float[]{0, 0, 0, -3}, 0, 0.5, out, 0);
        assertArrayEquals(new float[]{0, 0, 0, 1}, out, 1e-6f);
        QuaternionInterpolation.lerpClamped(SLERP, new float[]{0, 0, 0, Float.MIN_VALUE}, 0,
                new float[]{0, 0, 0, Float.MAX_VALUE}, 0, 0.5, out, 0);
        assertArrayEquals(new float[]{0, 0, 0, 1}, out, 1e-6f);
        float[] alias = {0, 0, 0, 1, 0, 0, 1, 0, 77};
        QuaternionInterpolation.lerpClamped(SLERP, alias, 0, alias, 4, 0.5, alias, 2);
        assertArrayEquals(new float[]{0, 0, 0, 0, (float) Math.sqrt(0.5), (float) Math.sqrt(0.5), 1, 0, 77}, alias, 1e-6f);
        assertThrows(IllegalArgumentException.class, () -> QuaternionInterpolation.lerpClamped(SLERP, from, 0, new float[4], 0, 0.5, out, 0));
        assertThrows(IllegalArgumentException.class, () -> QuaternionInterpolation.lerpClamped(NLERP, from, 0, new float[]{0, 0, Float.NaN, 1}, 0, 0.5, out, 0));
        assertArrayEquals(new float[]{0, 0, 0, 1}, out, 1e-6f);
    }
}
