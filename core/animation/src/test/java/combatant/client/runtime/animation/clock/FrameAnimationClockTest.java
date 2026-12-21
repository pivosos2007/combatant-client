/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.clock;

import org.junit.jupiter.api.Test;

import static combatant.client.runtime.animation.clock.FrameAnimationClock.VisualSource.*;
import static org.junit.jupiter.api.Assertions.*;

class FrameAnimationClockTest {
    @Test void firstPresentationDoesNotInventRetainedElapsedTime() {
        var clock = new FrameAnimationClock();
        var view = clock.view();
        assertFalse(view.hasFrame());
        assertEquals(0.0, view.visualTimelineMillis(WALL));
        assertEquals(0.0, view.visualTimelineMillis(MONOTONIC));
        clock.publish(1000, 0);
        assertTrue(view.hasFrame());
        assertEquals(AnimationClock.Domain.RENDER, view.domain());
        assertEquals(new ClockSnapshot(0, 0), view.snapshot());
        assertEquals(0, view.actualDeltaNanos());
        assertEquals(1f / 60f, view.frameDeltaSeconds());
        clock.publish(1010, 10_000_000);
        assertEquals(new ClockSnapshot(10_000_000, 0), view.snapshot());
        assertEquals(10_000_000, view.actualDeltaNanos());
        assertEquals(.01f, view.frameDeltaSeconds());
        assertEquals(100, view.fps());
    }

    @Test void longPauseAffectsActualClockButNotTheVisualStepPolicy() {
        var clock = new FrameAnimationClock();
        var view = clock.view();
        clock.publish(1000, 100_000_000);
        clock.publish(1010, 110_000_000);
        double phase = view.visualTimelineMillis(FRAME);
        clock.publish(1810, 910_000_000);
        assertEquals(810_000_000, view.snapshot().timeNanos());
        assertEquals(800_000_000, view.actualDeltaNanos());
        for (var source : FrameAnimationClock.VisualSource.values())
            assertEquals(1f / 60f, view.visualDeltaSeconds(source));
        assertEquals(phase + (1f / 60f) * 1000.0, view.visualTimelineMillis(FRAME));
        assertEquals(100, view.fps());
        clock.publish(1830, 930_000_000);
        assertEquals(50, view.fps());
    }

    @Test void wallAdjustmentAndNanosecondWrapDoNotCorruptElapsedTime() {
        var clock = new FrameAnimationClock();
        var view = clock.view();
        clock.publish(1000, Long.MAX_VALUE - 3);
        clock.publish(950, Long.MIN_VALUE + 2);
        assertEquals(6, view.actualDeltaNanos());
        assertEquals(new ClockSnapshot(6, 0), view.snapshot());
        assertEquals(1f / 60f, view.visualDeltaSeconds(WALL));
        assertEquals(950.0, view.visualTimelineMillis(WALL));
        var before = view.snapshot();
        clock.publish(950, Long.MIN_VALUE + 2);
        assertSame(before, view.snapshot());
        assertEquals(0, view.actualDeltaNanos());
    }

    @Test void sourceDiscontinuityAndResetChangeEpochWithoutFabricatedTime() {
        var clock = new FrameAnimationClock();
        var view = clock.view();
        clock.publish(10, 100);
        clock.publish(20, 200);
        clock.publish(25, 50);
        assertEquals(new ClockSnapshot(0, 1), view.snapshot());
        assertEquals(0, view.actualDeltaNanos());
        clock.reset();
        assertFalse(view.hasFrame());
        assertEquals(new ClockSnapshot(0, 2), view.snapshot());
        assertEquals(0.0, view.visualTimelineMillis(FRAME));
        clock.publish(100, 1000);
        assertEquals(new ClockSnapshot(0, 2), view.snapshot());
    }

    @Test void phaseAndBlinkReadsNeverAdvanceThePublishedClock() {
        var clock = new FrameAnimationClock();
        var view = clock.view();
        clock.publish(1_000_750, 123_000_000);
        assertEquals(375f, view.phase(.5f, WALL));
        assertFalse(view.blink(500, WALL));
        assertTrue(view.blink(0, WALL));
        var before = view.snapshot();
        for (int i = 0; i < 50; i++) {
            assertEquals(123.0, view.visualTimelineMillis(MONOTONIC));
            assertSame(before, view.snapshot());
        }
    }
}
