/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.driver;

import combatant.client.runtime.animation.track.ScalarExponential;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ExponentialDriverTest {
    @Test void halfLifeAndTinyDelta() {
        var driver = ExponentialDriver.fromHalfLife(0.5);
        assertEquals(0.5, driver.remaining(500_000_000L), 1e-15);
        assertEquals(0.5, driver.travelled(500_000_000L), 1e-15);
        assertEquals(1e-15, new ExponentialDriver(1e-6).travelled(1L), 1e-28);
        assertEquals(0.0, driver.remaining(Long.MAX_VALUE));
        assertEquals(1.0, driver.travelled(Long.MAX_VALUE));
    }

    @Test void analyticDecayIntegratesSignedVelocity() {
        var driver = new ExponentialDriver(2);
        var decay = ScalarExponential.decay(driver, 10, -8);
        var out = new double[4];
        decay.sample(0, out, 1);
        assertEquals(10, out[1]);
        assertEquals(-8, out[2]);
        decay.sample(500_000_000L, out, 1);
        assertEquals(6 + 4 * Math.exp(-1), out[1], 1e-14);
        assertEquals(-8 * Math.exp(-1), out[2], 1e-14);
        decay.sample(Long.MAX_VALUE, out, 1);
        assertEquals(6, out[1]);
        assertEquals(0, out[2], 0.0);
    }

    @Test void smoothingUsesBothSettlingBounds() {
        var smoothing = ScalarExponential.smoothing(new ExponentialDriver(10), 0, 1);
        assertFalse(smoothing.canSettle(0, 2, 1));
        assertFalse(smoothing.canSettle(0, 0.5, 20));
        assertTrue(smoothing.canSettle(2_000_000_000L, 1e-6, 1e-6));
        var out = new double[2];
        smoothing.sample(100_000_000L, out, 0);
        assertEquals(1 - Math.exp(-1), out[0], 1e-14);
        assertEquals(10 * Math.exp(-1), out[1], 1e-14);
    }

    @Test void visualResponsePreservesNativeFloatArithmetic() {
        float[] rates = {-10f, -0f, 0f, Float.MIN_VALUE, 0.01f, 1f, 10f, 1000f,
                Float.MAX_VALUE, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NaN};
        float[] steps = {-1f, -0f, 0f, Float.MIN_VALUE, 1e-8f, 1f / 60f, 0.25f, 1f,
                Float.MAX_VALUE, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NaN};
        for (float rate : rates) for (float step : steps) {
            float expected = Math.max(0f, Math.min(1f,
                    1f - (float) Math.exp(-Math.max(0f, rate) * Math.max(0f, step))));
            assertEquals(Float.floatToIntBits(expected),
                    Float.floatToIntBits(ExponentialDriver.travelledVisualIeee(rate, step)));
        }
    }

    @Test void visualResponseDoesNotChangeRetainedPrecisionOrAdmission() {
        assertEquals(0f, ExponentialDriver.travelledVisualIeee(1e-6f, 1e-9f));
        assertTrue(new ExponentialDriver(1e-6).travelled(1L) > 0.0);
        assertThrows(IllegalArgumentException.class, () -> new ExponentialDriver(0));
    }

    @Test void invalidInputsFailBeforeOutputWrites() {
        assertThrows(IllegalArgumentException.class, () -> new ExponentialDriver(0));
        assertThrows(IllegalArgumentException.class, () -> new ExponentialDriver(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> ExponentialDriver.fromHalfLife(Double.POSITIVE_INFINITY));
        var driver = new ExponentialDriver(2);
        assertThrows(IllegalArgumentException.class, () -> ScalarExponential.smoothing(driver, -Double.MAX_VALUE, Double.MAX_VALUE));
        var decay = ScalarExponential.decay(driver, 0, 1);
        var out = new double[]{7, 8};
        assertThrows(IllegalArgumentException.class, () -> decay.sample(-1, out, 0));
        assertArrayEquals(new double[]{7, 8}, out);
        assertThrows(IllegalArgumentException.class, () -> decay.canSettle(0, Double.NaN, 1));
    }
}
