/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.easing;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EasingTest {
    @Test void exactEndpointsAndFiniteProgressAdmission() {
        for (Easing easing : Easing.values()) {
            assertEquals(0f, easing.apply(-1f), easing.name());
            assertEquals(0f, easing.apply(0f), easing.name());
            assertEquals(1f, easing.apply(1f), easing.name());
            assertEquals(1f, easing.apply(2f), easing.name());
            assertThrows(IllegalArgumentException.class, () -> easing.apply(Float.NaN));
            assertThrows(IllegalArgumentException.class, () -> easing.apply(Float.POSITIVE_INFINITY));
            assertThrows(IllegalArgumentException.class, () -> easing.apply(Float.NEGATIVE_INFINITY));
            for (int i = 1; i < 1024; i++) {
                assertTrue(Float.isFinite(easing.apply(i / 1024f)), easing.name());
            }
        }
    }

    @Test void legacyCurveSamples() {
        assertEquals(0.25f, Easing.LINEAR.apply(0.25f));
        assertEquals(0.15625f, Easing.SMOOTHSTEP.apply(0.25f));
        assertEquals(0.103515625f, Easing.SMOOTHERSTEP.apply(0.25f));
        assertEquals(0.07612047f, Easing.IN_SINE.apply(0.25f), 1e-6f);
        assertEquals(0.38268343f, Easing.OUT_SINE.apply(0.25f), 1e-6f);
        assertEquals(0.14644661f, Easing.IN_OUT_SINE.apply(0.25f), 1e-6f);
        assertEquals(0.0625f, Easing.IN_QUAD.apply(0.25f));
        assertEquals(0.4375f, Easing.OUT_QUAD.apply(0.25f));
        assertEquals(0.125f, Easing.IN_OUT_QUAD.apply(0.25f));
        assertEquals(0.015625f, Easing.IN_CUBIC.apply(0.25f));
        assertEquals(0.578125f, Easing.OUT_CUBIC.apply(0.25f));
        assertEquals(0.0625f, Easing.IN_OUT_CUBIC.apply(0.25f));
        assertEquals(0.00390625f, Easing.IN_QUART.apply(0.25f));
        assertEquals(0.68359375f, Easing.OUT_QUART.apply(0.25f));
        assertEquals(0.03125f, Easing.IN_OUT_QUART.apply(0.25f));
        assertEquals(0.0009765625f, Easing.IN_QUINT.apply(0.25f));
        assertEquals(0.7626953125f, Easing.OUT_QUINT.apply(0.25f));
        assertEquals(0.015625f, Easing.IN_OUT_QUINT.apply(0.25f));
        assertEquals(0.005524272f, Easing.IN_EXPO.apply(0.25f), 1e-6f);
        assertEquals(0.8232233f, Easing.OUT_EXPO.apply(0.25f), 1e-6f);
        assertEquals(0.015625f, Easing.IN_OUT_EXPO.apply(0.25f));
        assertEquals(0.03175416f, Easing.IN_CIRC.apply(0.25f), 1e-6f);
        assertEquals(0.66143783f, Easing.OUT_CIRC.apply(0.25f), 1e-6f);
        assertEquals(0.0669873f, Easing.IN_OUT_CIRC.apply(0.25f), 1e-6f);
        assertEquals(-0.06413656f, Easing.IN_BACK.apply(0.25f), 1e-6f);
        assertEquals(0.8174097f, Easing.OUT_BACK.apply(0.25f), 1e-6f);
        assertEquals(-0.09968184f, Easing.IN_OUT_BACK.apply(0.25f), 1e-6f);
        assertEquals(0.47265625f, Easing.OUT_BOUNCE.apply(0.25f));
        assertEquals(0.02734375f, Easing.IN_BOUNCE.apply(0.25f), 1e-6f);
        assertEquals(0.1171875f, Easing.IN_OUT_BOUNCE.apply(0.25f), 1e-6f);
    }

    @Test void backOvershootIsNotClampedAndParametersAreValidated() {
        assertTrue(Easing.IN_BACK.apply(0.25f) < 0f);
        assertTrue(Easing.OUT_BACK.apply(0.75f) > 1f);
        for (Easing easing : new Easing[]{Easing.IN_BACK, Easing.OUT_BACK, Easing.IN_OUT_BACK}) {
            assertEquals(easing.apply(0.25f), easing.applyBack(0.25f, 1.70158f));
            assertEquals(0f, easing.applyBack(0f, Float.MAX_VALUE));
            assertEquals(1f, easing.applyBack(1f, Float.MAX_VALUE));
            for (int i = 1; i < 1024; i++) {
                assertTrue(Float.isFinite(easing.applyBack(i / 1024f, Float.MAX_VALUE)), easing.name());
            }
            assertThrows(IllegalArgumentException.class, () -> easing.applyBack(0.5f, -1f));
            assertThrows(IllegalArgumentException.class, () -> easing.applyBack(0.5f, Float.NaN));
            assertThrows(IllegalArgumentException.class, () -> easing.applyBack(0.5f, Float.POSITIVE_INFINITY));
        }
        assertEquals(0.015625f, Easing.IN_BACK.applyBack(0.25f, 0f));
        assertThrows(IllegalArgumentException.class, () -> Easing.LINEAR.applyBack(0.5f, 1f));
    }

    @Test void ieeeSamplingIsExplicitAndMatchesFiniteCurves() {
        for (Easing easing : Easing.values()) {
            assertEquals(0f, easing.applyClampedIeee(Float.NEGATIVE_INFINITY));
            assertEquals(1f, easing.applyClampedIeee(Float.POSITIVE_INFINITY));
            assertTrue(Float.isNaN(easing.applyClampedIeee(Float.NaN)));
            for (int i = -32; i <= 1056; i++) {
                float progress = i / 1024f;
                assertEquals(Float.floatToIntBits(easing.apply(progress)),
                        Float.floatToIntBits(easing.applyClampedIeee(progress)));
            }
        }
    }

    @Test void ieeeBackSamplingPreservesOvershootAndNonfinitePolicy() {
        var easing = Easing.OUT_BACK;
        assertEquals(0f, easing.applyBackClampedIeee(Float.NEGATIVE_INFINITY, 1.25f));
        assertEquals(1f, easing.applyBackClampedIeee(Float.POSITIVE_INFINITY, 1.25f));
        assertEquals(easing.applyBack(0.75f, 1.25f), easing.applyBackClampedIeee(0.75f, 1.25f));
        assertTrue(easing.applyBackClampedIeee(0.75f, 1.25f) > 1f);
        assertEquals(easing.applyBack(0.5f, 0f), easing.applyBackClampedIeee(0.5f, Float.NEGATIVE_INFINITY));
        assertTrue(Float.isNaN(easing.applyBackClampedIeee(Float.NaN, 1.25f)));
        assertTrue(Float.isNaN(easing.applyBackClampedIeee(0.5f, Float.POSITIVE_INFINITY)));
        assertTrue(Float.isNaN(easing.applyBackClampedIeee(0.5f, Float.NaN)));
    }

}
