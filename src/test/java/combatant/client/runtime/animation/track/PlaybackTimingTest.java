/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.track;

import combatant.client.runtime.animation.clock.ClockSnapshot;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.easing.EasingCurve;
import org.junit.jupiter.api.Test;

import static combatant.client.runtime.animation.track.PlaybackTiming.Direction.*;
import static combatant.client.runtime.animation.track.PlaybackTiming.Fill.*;
import static combatant.client.runtime.animation.track.PlaybackTiming.Phase.*;
import static org.junit.jupiter.api.Assertions.*;

class PlaybackTimingTest {
    @Test void halfOpenIntervalsAndAlternateTerminalEndpoint() {
        var timing = new PlaybackTiming(10, 100, 2, ALTERNATE, BOTH);
        assertEquals(BEFORE, timing.phase(9));
        assertEquals(0.0, timing.progress(9));
        assertEquals(ACTIVE, timing.phase(10));
        assertEquals(0.0, timing.progress(10));
        assertEquals(0.5, timing.progress(60));
        assertEquals(1.0, timing.progress(110));
        assertEquals(0.5, timing.progress(160));
        assertFalse(timing.finished(209));
        assertEquals(AFTER, timing.phase(210));
        assertTrue(timing.finished(210));
        assertEquals(0.0, timing.progress(210));
        assertEquals(210, timing.endNanos());
    }

    @Test void fillAndDirectionAreIndependent() {
        for (var direction : PlaybackTiming.Direction.values()) {
            for (var fill : PlaybackTiming.Fill.values()) {
                var timing = new PlaybackTiming(10, 100, 3, direction, fill);
                double initial = direction == REVERSE || direction == ALTERNATE_REVERSE ? 1 : 0;
                assertEquals(initial, timing.initialProgress());
                assertEquals(1 - initial, timing.terminalProgress());
                assertEquals(fill.before() ? initial : Double.NaN, timing.progress(-1));
                assertEquals(fill.after() ? 1 - initial : Double.NaN, timing.progress(310));
            }
        }
        var reverseAlternate = new PlaybackTiming(0, 100, 2, ALTERNATE_REVERSE, BOTH);
        assertEquals(1.0, reverseAlternate.terminalProgress());
        assertEquals(0.0, reverseAlternate.progress(100));
    }

    @Test void zeroDurationIsAtomicAndInfiniteDoesNotOverflow() {
        var zero = new PlaybackTiming(5, 0, 2, ALTERNATE_REVERSE, BOTH);
        assertEquals(BEFORE, zero.phase(4));
        assertEquals(AFTER, zero.phase(5));
        assertEquals(1.0, zero.progress(5));
        var infinite = new PlaybackTiming(1, 2, PlaybackTiming.INFINITE, ALTERNATE, BOTH);
        assertFalse(infinite.finished(Long.MAX_VALUE));
        assertEquals(ACTIVE, infinite.phase(Long.MAX_VALUE));
        assertEquals(1.0, infinite.progress(Long.MAX_VALUE));
        assertThrows(IllegalStateException.class, infinite::endNanos);
        assertThrows(IllegalStateException.class, infinite::terminalProgress);
        assertThrows(IllegalArgumentException.class,
                () -> new PlaybackTiming(0, 0, PlaybackTiming.INFINITE, NORMAL, NONE));
    }

    @Test void rejectsInvalidIntervalsAndPreservesLongBoundary() {
        assertThrows(IllegalArgumentException.class, () -> new PlaybackTiming(-1, 1, 1, NORMAL, NONE));
        assertThrows(IllegalArgumentException.class, () -> new PlaybackTiming(0, -1, 1, NORMAL, NONE));
        assertThrows(IllegalArgumentException.class, () -> new PlaybackTiming(0, 1, 0, NORMAL, NONE));
        assertThrows(IllegalArgumentException.class, () -> new PlaybackTiming(0, 1, -2, NORMAL, NONE));
        assertThrows(IllegalArgumentException.class,
                () -> new PlaybackTiming(2, Long.MAX_VALUE / 2, 2, NORMAL, NONE));
        var edge = new PlaybackTiming(1, Long.MAX_VALUE - 1, 1, NORMAL, BOTH);
        assertEquals(ACTIVE, edge.phase(Long.MAX_VALUE - 1));
        assertEquals(AFTER, edge.phase(Long.MAX_VALUE));
        assertEquals(1.0, edge.progress(Long.MAX_VALUE));
        assertEquals(0.0, edge.progress(Long.MIN_VALUE));
    }

    @Test void elapsedSupportsReverseButNotImplicitEpochRebase() {
        var origin = new ClockSnapshot(100, 7);
        assertEquals(-20, PlaybackTiming.elapsed(origin, new ClockSnapshot(80, 7)));
        assertThrows(IllegalArgumentException.class,
                () -> PlaybackTiming.elapsed(origin, new ClockSnapshot(100, 8)));
    }

    @Test void tweenSamplingIsIndependentOfCadenceAndRetainsExactEndpoint() {
        var timing = new PlaybackTiming(0, 1_000_000_000, 1, NORMAL, BOTH);
        var tween = new ScalarTween(-5, 25, timing, Easing.LINEAR);
        for (int fps : new int[]{30, 60, 144, 240}) {
            for (int frame = 0; frame <= fps; frame++) tween.sample(1_000_000_000L * frame / fps);
            assertEquals(10f, tween.sample(500_000_000));
            assertEquals(25f, tween.sample(1_000_000_000));
        }
        assertEquals(-5f, tween.sample(-1));
        assertEquals(25f, tween.terminalValue());
        var noFill = new ScalarTween(0, 1, new PlaybackTiming(2, 3, 1, REVERSE, NONE), Easing.LINEAR);
        assertTrue(Float.isNaN(noFill.sample(1)));
        assertTrue(Float.isNaN(noFill.sample(5)));
        assertEquals(0f, noFill.terminalValue());
    }

    @Test void activeOvershootAndStepJumpDoNotChangeFillEndpoints() {
        var timing = new PlaybackTiming(10, 100, 1, NORMAL, BOTH);
        var tween = new ScalarTween(0, 1, timing, Easing.OUT_BACK);
        assertTrue(tween.sample(80) > 1f);
        assertEquals(1f, tween.sample(110));
        var step = new ScalarTween(0, 1, timing, new EasingCurve.Steps(4, EasingCurve.StepPosition.JUMP_START));
        assertEquals(0f, step.sample(9));
        assertEquals(0.25f, step.sample(10));
        assertEquals(1f, step.sample(110));
        assertThrows(IllegalArgumentException.class, () -> new ScalarTween(Float.NaN, 1, timing, Easing.LINEAR));
    }
}
