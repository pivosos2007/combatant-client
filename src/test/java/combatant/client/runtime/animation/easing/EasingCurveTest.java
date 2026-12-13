/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.easing;

import org.junit.jupiter.api.Test;

import static combatant.client.runtime.animation.easing.EasingCurve.Direction.*;
import static combatant.client.runtime.animation.easing.EasingCurve.StepPosition.*;
import static org.junit.jupiter.api.Assertions.*;

class EasingCurveTest {
    @Test void nonStepDefinitionsShareEndpointAndAdmissionContract() {
        EasingCurve[] curves = {
                new EasingCurve.Back(Easing.OUT_BACK, 3f),
                new EasingCurve.Elastic(IN, 2f, 0.4f),
                new EasingCurve.Elastic(OUT, Float.MAX_VALUE / 2f, 0.0001f),
                new EasingCurve.Elastic(IN_OUT, 3f, 10_000f),
                new EasingCurve.CubicBezier(1f, -2f, 0f, 3f),
                new EasingCurve.Sampled(new float[]{0f, -2f, 3f, 1f})
        };
        for (EasingCurve curve : curves) {
            assertEquals(0f, curve.apply(-1f));
            assertEquals(0f, curve.apply(0f));
            assertEquals(1f, curve.apply(1f));
            assertEquals(1f, curve.apply(2f));
            assertThrows(IllegalArgumentException.class, () -> curve.apply(Float.NaN));
            assertThrows(IllegalArgumentException.class, () -> curve.apply(Float.NEGATIVE_INFINITY));
            assertThrows(IllegalArgumentException.class, () -> curve.apply(Float.POSITIVE_INFINITY));
            for (int i = 1; i < 1024; i++) assertTrue(Float.isFinite(curve.apply(i / 1024f)));
        }
        assertEquals(Easing.OUT_BACK.applyBack(0.75f, 3f), curves[0].apply(0.75f));
        assertThrows(IllegalArgumentException.class, () -> new EasingCurve.Back(Easing.LINEAR, 1f));
        assertThrows(IllegalArgumentException.class, () -> new EasingCurve.Back(Easing.IN_BACK, -1f));
    }

    @Test void elasticDefaultsAndParameterValidation() {
        // At t=0.15 the envelope is 2^-1.5, not a constant-amplitude oscillation.
        assertEquals((float) (1.0 + Math.pow(2.0, -1.5)), Easing.OUT_ELASTIC.apply(0.15f), 1e-6f);
        assertEquals(0.5f, Easing.IN_OUT_ELASTIC.apply(0.5f));
        assertEquals(1f - Easing.OUT_ELASTIC.apply(0.25f), Easing.IN_ELASTIC.apply(0.75f), 1e-6f);
        var custom = new EasingCurve.Elastic(OUT, 2f, 0.5f);
        assertEquals(custom, new EasingCurve.Elastic(OUT, 2f, 0.5f));
        assertNotEquals(custom, new EasingCurve.Elastic(IN, 2f, 0.5f));
        assertNotEquals(Easing.OUT_ELASTIC.apply(0.25f), custom.apply(0.25f));
        assertThrows(IllegalArgumentException.class, () -> new EasingCurve.Elastic(OUT, 0.5f, 0.3f));
        assertThrows(IllegalArgumentException.class, () -> new EasingCurve.Elastic(OUT, Float.MAX_VALUE, 0.3f));
        assertThrows(IllegalArgumentException.class, () -> new EasingCurve.Elastic(OUT, 1f, 0f));
        assertThrows(IllegalArgumentException.class, () -> new EasingCurve.Elastic(OUT, 1f, Float.NaN));
    }

    @Test void bezierInvertsXAndRetainsOvershoot() {
        var linear = new EasingCurve.CubicBezier(0f, 0f, 1f, 1f);
        assertEquals(0.3f, linear.apply(0.3f));
        // X(t)=t^3; at t=1/2, X=1/8 and Y=1/2.
        var flatStart = new EasingCurve.CubicBezier(0f, 0f, 0f, 1f);
        assertEquals(0.5f, flatStart.apply(0.125f), 1e-6f);
        assertTrue(flatStart.apply(Float.MIN_VALUE) > Float.MIN_VALUE);
        var flatMiddle = new EasingCurve.CubicBezier(1f, 0f, 0f, 1f);
        assertEquals(0.5f, flatMiddle.apply(0.5f), 1e-6f);
        assertTrue(flatMiddle.apply(Math.nextDown(0.5f)) < 0.5f);
        assertTrue(flatMiddle.apply(Math.nextUp(0.5f)) > 0.5f);
        assertEquals(0.8024034f, new EasingCurve.CubicBezier(0.25f, 0.1f, 0.25f, 1f).apply(0.5f), 1e-6f);
        assertTrue(new EasingCurve.CubicBezier(0.3f, 2f, 0.7f, 2f).apply(0.5f) > 1f);
        assertThrows(IllegalArgumentException.class, () -> new EasingCurve.CubicBezier(-0.1f, 0f, 1f, 1f));
        assertThrows(IllegalArgumentException.class, () -> new EasingCurve.CubicBezier(0f, Float.NaN, 1f, 1f));
        assertThrows(IllegalArgumentException.class, () -> new EasingCurve.CubicBezier(0f, 0f, 1.1f, 1f));
    }

    @Test void stepPositionsHaveExplicitForwardBoundarySemantics() {
        var start = new EasingCurve.Steps(4, JUMP_START);
        var end = new EasingCurve.Steps(4, JUMP_END);
        var none = new EasingCurve.Steps(4, JUMP_NONE);
        var both = new EasingCurve.Steps(4, JUMP_BOTH);
        assertEquals(0.25f, start.apply(0f));
        assertEquals(0f, end.apply(0f));
        assertEquals(0f, none.apply(0f));
        assertEquals(0.2f, both.apply(0f));
        assertEquals(0.25f, start.apply(Math.nextDown(0.25f)));
        assertEquals(0.5f, start.apply(0.25f));
        assertEquals(0f, end.apply(Math.nextDown(0.25f)));
        assertEquals(0.25f, end.apply(0.25f));
        assertEquals(1f / 3f, none.apply(0.25f));
        assertEquals(0.4f, both.apply(0.25f));
        for (EasingCurve curve : new EasingCurve[]{start, end, none, both}) {
            assertEquals(curve.apply(0f), curve.apply(-1f));
            assertEquals(1f, curve.apply(1f));
            assertEquals(1f, curve.apply(2f));
            assertThrows(IllegalArgumentException.class, () -> curve.apply(Float.NaN));
        }
        assertEquals(1f, new EasingCurve.Steps(Integer.MAX_VALUE, JUMP_BOTH).apply(1f));
        assertThrows(IllegalArgumentException.class, () -> new EasingCurve.Steps(1, JUMP_NONE));
        assertThrows(IllegalArgumentException.class, () -> new EasingCurve.Steps(0, JUMP_END));
    }

    @Test void sampledDefinitionIsDetachedAndInterpolatesWithoutFloatOverflow() {
        float[] input = {0f, -2f, 3f, 1f};
        var curve = new EasingCurve.Sampled(input);
        input[1] = 100f;
        curve.copySamples()[2] = 100f;
        assertEquals(-1f, curve.apply(1f / 6f), 1e-6f);
        assertEquals(0.5f, curve.apply(0.5f));
        assertEquals(4, curve.size());
        var equal = new EasingCurve.Sampled(new float[]{0f, -2f, 3f, 1f});
        assertEquals(equal, curve);
        assertEquals(equal.hashCode(), curve.hashCode());
        assertEquals(0f, new EasingCurve.Sampled(new float[]{0f, -Float.MAX_VALUE, Float.MAX_VALUE, 1f}).apply(0.5f));
        assertThrows(IllegalArgumentException.class, () -> new EasingCurve.Sampled(new float[]{0f}));
        assertThrows(IllegalArgumentException.class, () -> new EasingCurve.Sampled(new float[]{0f, 0f}));
        assertThrows(IllegalArgumentException.class, () -> new EasingCurve.Sampled(new float[]{0f, Float.NaN, 1f}));
        assertThrows(IllegalArgumentException.class, () -> new EasingCurve.Sampled(new float[EasingCurve.Sampled.MAX_SAMPLES + 1]));
    }
}
