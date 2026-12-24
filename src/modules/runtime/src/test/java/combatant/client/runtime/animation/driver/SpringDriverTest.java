/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.driver;

import combatant.client.runtime.animation.track.ScalarSpring;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SpringDriverTest {
    private static final long SECOND = 1_000_000_000L;

    private static double[] sample(ScalarSpring spring, long t) {
        double[] output = new double[2];
        spring.sample(t, output, 0);
        return output;
    }

    @Test void undampedOscillatorAndExactInitialState() {
        var spring = new ScalarSpring(new SpringDriver(Math.PI * 2, 0), 5, 3, 0);
        assertArrayEquals(new double[]{5, 0}, sample(spring, 0));
        assertArrayEquals(new double[]{3, -4 * Math.PI}, sample(spring, SECOND / 4), 1e-12);
        assertArrayEquals(new double[]{1, 0}, sample(spring, SECOND / 2), 1e-12);
        assertFalse(spring.canSettle(100 * SECOND, 0.01, 0.01));
    }

    @Test void criticalSolutionAndContinuityAcrossRegimes() {
        double omega = 10.0, t = 0.2;
        double x = 2.0, v = -3.0, c = v + omega * x;
        var critical = new ScalarSpring(new SpringDriver(omega, 1), x, 0, v);
        double[] expected = {Math.exp(-omega * t) * (x + c * t),
                Math.exp(-omega * t) * (v - omega * c * t)};
        assertArrayEquals(expected, sample(critical, SECOND / 5), 1e-12);
        for (double z : new double[]{Math.nextDown(1.0), Math.nextUp(1.0), 0.999999, 1.000001}) {
            var spring = new ScalarSpring(new SpringDriver(omega, z), x, 0, v);
            assertArrayEquals(expected, sample(spring, SECOND / 5), 1e-5);
        }
    }

    @Test void overdampedRealRootsAndExtremeDamping() {
        var spring = new ScalarSpring(new SpringDriver(2, 1.25), 1, 0, 0);
        // Roots -1 and -4: x = 4/3 exp(-t) - 1/3 exp(-4t).
        assertArrayEquals(new double[]{(4 * Math.exp(-1) - Math.exp(-4)) / 3,
                4 * (Math.exp(-4) - Math.exp(-1)) / 3}, sample(spring, SECOND), 1e-12);
        var extreme = new ScalarSpring(new SpringDriver(1e6, 1e6), 1, 0, 0);
        assertEquals(Math.exp(-0.5), sample(extreme, SECOND)[0], 1e-10);
        assertArrayEquals(new double[]{0, 0}, sample(extreme, Long.MAX_VALUE), 1e-12);
    }

    @Test void analyticSamplingDoesNotDependOnFrameSchedule() {
        var spring = new ScalarSpring(new SpringDriver(12, 0.45), 0, 1, 2);
        double[] expected = sample(spring, 3 * SECOND);
        for (int fps : new int[]{30, 60, 144, 240}) {
            double[] result = new double[2];
            for (int frame = 0; frame <= 3 * fps; frame++) {
                spring.sample((long) frame * SECOND / fps, result, 0);
            }
            assertArrayEquals(expected, result);
        }
        assertArrayEquals(sample(spring, SECOND / 3), sample(spring, SECOND / 3));
    }

    @Test void retargetPreservesPositionAndVelocityEvenAcrossDriverChange() {
        var spring = new ScalarSpring(new SpringDriver(9, 0.4), 0, 10, 0);
        long interruption = 170_000_000L;
        double[] expected = sample(spring, interruption);
        assertNotEquals(0.0, expected[1]);
        var next = spring.retarget(interruption, new SpringDriver(20, 1.2), -4, new double[4], 1);
        assertArrayEquals(expected, sample(next, 0));
        assertEquals(-4, next.target());
        assertEquals(20, next.driver().angularFrequency());
        assertArrayEquals(expected, sample(spring, interruption));
    }

    @Test void settlingEnvelopeCannotMistakeCrossingForRest() {
        var crossing = new ScalarSpring(new SpringDriver(10, 0.2), 0, 0, 10);
        assertFalse(crossing.canSettle(0, 0.01, 0.01));
        for (double z : new double[]{0.2, 1.0, 1.5, 20.0}) {
            var spring = new ScalarSpring(new SpringDriver(10, z), 5, 2, -3);
            long at = 200 * SECOND;
            assertTrue(spring.canSettle(at, 1e-3, 1e-3));
            for (int i = 0; i < 10; i++) {
                double[] value = sample(spring, at + i * SECOND);
                assertEquals(2, value[0], 1e-3);
                assertEquals(0, value[1], 1e-3);
            }
        }
        assertTrue(new ScalarSpring(new SpringDriver(1, 0), 2, 2, 0).canSettle(0, 0.01, 0.01));
        var huge = new ScalarSpring(new SpringDriver(1, 1), 1e300, 0, 0);
        assertFalse(huge.canSettle(1500 * SECOND, 1e-320, 1e-320));
        assertTrue(huge.canSettle(4000 * SECOND, 1e-320, 1e-320));
    }

    @Test void invalidInputsLeaveOutputUntouched() {
        assertThrows(IllegalArgumentException.class, () -> new SpringDriver(0, 1));
        assertThrows(IllegalArgumentException.class, () -> new SpringDriver(1, -1));
        assertThrows(IllegalArgumentException.class, () -> new SpringDriver(1, Double.NaN));
        var driver = new SpringDriver(1, 1);
        assertThrows(IllegalArgumentException.class, () -> new ScalarSpring(driver, Double.MAX_VALUE, -Double.MAX_VALUE, 0));
        double[] output = {7, 8, 9};
        assertThrows(IllegalArgumentException.class, () -> driver.sample(0, 1, 0, -1, output, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> driver.sample(0, 1, 0, 0, output, 2));
        assertThrows(IllegalArgumentException.class, () -> driver.sample(0, 1, Double.NaN, 0, output, 1));
        assertArrayEquals(new double[]{7, 8, 9}, output);
        assertThrows(IllegalArgumentException.class, () -> driver.canSettle(0, 1, 0, 0, 0, 1));
    }
}
