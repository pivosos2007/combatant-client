/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.clock;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class AnimationClockTest {
    @Test void snapshotsAreDomainLocalAndManualSeekStartsNewEpoch() {
        var clock = new ManualAnimationClock(-10L);
        assertEquals(AnimationClock.Domain.MANUAL, clock.domain());
        var initial = clock.snapshot();
        assertSame(initial, clock.advance(0));
        assertEquals(new ClockSnapshot(5, 0), clock.advance(15));
        assertEquals(new ClockSnapshot(5, 1), clock.seek(5));
        assertEquals(new ClockSnapshot(-10, 2), clock.seek(-10));
        var before = clock.snapshot();
        assertThrows(IllegalArgumentException.class, () -> clock.advance(-1));
        assertThrows(IllegalArgumentException.class, () -> clock.seek(Long.MIN_VALUE));
        assertSame(before, clock.snapshot());
    }

    @Test void boundaryUsesActualIntervalsAndSupportsSourceWrap() {
        var clock = new BoundaryAnimationClock(AnimationClock.Domain.RENDER, Long.MAX_VALUE - 3);
        assertEquals(new ClockSnapshot(6, 0), clock.update(Long.MIN_VALUE + 2));
        assertSame(clock.snapshot(), clock.update(Long.MIN_VALUE + 2));
        var before = clock.snapshot();
        assertThrows(IllegalArgumentException.class, () -> clock.update(Long.MIN_VALUE + 1));
        assertSame(before, clock.snapshot());
        assertEquals(new ClockSnapshot(11, 0), clock.update(Long.MIN_VALUE + 7));
        assertEquals(new ClockSnapshot(0, 1), clock.reset(0, 0));
        assertEquals(new ClockSnapshot(800_000_000, 1), clock.update(800_000_000));
        assertThrows(IllegalArgumentException.class,
                () -> new BoundaryAnimationClock(AnimationClock.Domain.DERIVED, 0));
    }

    @Test void realtimeReadsSourceOncePerExplicitUpdate() {
        var now = new AtomicLong(100);
        var reads = new AtomicInteger();
        var clock = new RealtimeAnimationClock(() -> { reads.incrementAndGet(); return now.get(); });
        assertEquals(AnimationClock.Domain.REALTIME, clock.domain());
        assertEquals(1, reads.get());
        now.set(120);
        assertEquals(0, clock.snapshot().timeNanos());
        assertEquals(new ClockSnapshot(20, 0), clock.update());
        assertEquals(2, reads.get());
        for (int i = 0; i < 100; i++) assertEquals(20, clock.snapshot().timeNanos());
        assertEquals(2, reads.get());
        assertEquals(new ClockSnapshot(7, 1), clock.reset(7));
        assertEquals(3, reads.get());
    }

    @Test void ratePauseReverseAndSeekPreserveExplicitContinuity() {
        var parent = new ManualAnimationClock();
        var clock = new DerivedAnimationClock(parent, 100, 2);
        parent.advance(10);
        assertEquals(new ClockSnapshot(120, 0), clock.setRate(0.5));
        parent.advance(20);
        assertEquals(new ClockSnapshot(130, 0), clock.setPaused(true));
        parent.advance(1000);
        assertEquals(new ClockSnapshot(130, 0), clock.setRate(-2));
        assertTrue(clock.paused());
        assertEquals(new ClockSnapshot(130, 0), clock.setPaused(false));
        parent.advance(7);
        assertEquals(new ClockSnapshot(116, 0), clock.update());
        assertSame(clock.snapshot(), clock.update());
        assertEquals(new ClockSnapshot(0, 1), clock.seek(0));
        parent.advance(1);
        assertEquals(new ClockSnapshot(-2, 1), clock.update());
        clock.setRate(0);
        parent.advance(50);
        assertEquals(new ClockSnapshot(-2, 1), clock.update());
    }

    @Test void derivedDiscontinuityFreezesAndPropagatesToNestedClock() {
        var parent = new ManualAnimationClock();
        var child = new DerivedAnimationClock(parent, 0, 2);
        var grandchild = new DerivedAnimationClock(child, 0, 3);
        parent.advance(5); child.update(); grandchild.update();
        assertEquals(new ClockSnapshot(30, 0), grandchild.snapshot());
        parent.seek(1000); parent.advance(20);
        assertEquals(new ClockSnapshot(10, 1), child.update());
        assertEquals(new ClockSnapshot(30, 1), grandchild.update());
        assertSame(child.snapshot(), child.update());
        parent.advance(5); child.update(); grandchild.update();
        assertEquals(new ClockSnapshot(60, 1), grandchild.snapshot());
    }

    @Test void anchoredScalingDoesNotAccumulatePerUpdateRoundingError() {
        for (int hz : new int[]{30, 60, 144, 240}) {
            var parent = new ManualAnimationClock();
            var child = new DerivedAnimationClock(parent, 0, 0.125);
            long previous = 0;
            for (int frame = 1; frame <= hz; frame++) {
                long now = (frame * 1_000_000_000L) / hz;
                parent.advance(now - previous);
                child.update(); previous = now;
            }
            assertEquals(125_000_000L, child.snapshot().timeNanos());
        }
        var parent = new ManualAnimationClock();
        var child = new DerivedAnimationClock(parent, 0, 0.25);
        for (int i = 0; i < 4; i++) { parent.advance(1); child.update(); }
        assertEquals(1, child.snapshot().timeNanos());
    }

    @Test void invalidOperationsDoNotMutatePublishedState() {
        long limit = ClockSnapshot.MAX_ABS_NANOS;
        var manual = new ManualAnimationClock(limit);
        var before = manual.snapshot();
        assertThrows(IllegalArgumentException.class, () -> manual.advance(1));
        assertSame(before, manual.snapshot());
        var parent = new ManualAnimationClock();
        var child = new DerivedAnimationClock(parent, 0, 1);
        parent.advance(limit);
        assertEquals(limit, child.update().timeNanos());
        before = child.snapshot();
        assertThrows(IllegalArgumentException.class, () -> child.setRate(Double.NaN));
        assertSame(before, child.snapshot());
        child.seek(0); child.setRate(Double.MAX_VALUE);
        parent.seek(0); child.update(); parent.advance(2);
        before = child.snapshot();
        assertThrows(ArithmeticException.class, child::update);
        assertSame(before, child.snapshot());
        parent.seek(0);
        assertEquals(0, child.setRate(1).timeNanos());
    }
}
