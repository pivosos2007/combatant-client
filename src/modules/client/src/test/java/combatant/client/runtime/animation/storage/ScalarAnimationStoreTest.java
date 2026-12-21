/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.storage;

import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.animation.clock.ClockSnapshot;
import combatant.client.runtime.animation.clock.ManualAnimationClock;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.driver.SpringDriver;
import combatant.client.runtime.animation.driver.ExponentialDriver;
import combatant.client.runtime.animation.track.ScalarExponential;
import combatant.client.runtime.animation.track.ScalarSpring;
import combatant.client.runtime.animation.track.ScalarPlayback;
import combatant.client.runtime.animation.track.ScalarRetarget;
import combatant.client.runtime.animation.easing.EasingCurve;
import combatant.client.runtime.animation.track.PlaybackTiming;
import combatant.client.runtime.animation.track.ScalarTween;
import combatant.client.runtime.animation.track.ScalarKeyframe;
import combatant.client.runtime.animation.track.ScalarKeyframeClip;
import org.junit.jupiter.api.Test;

import static combatant.client.runtime.animation.storage.ScalarAnimationStore.Status.*;
import static combatant.client.runtime.animation.track.PlaybackTiming.Direction.NORMAL;
import static combatant.client.runtime.animation.track.PlaybackTiming.Fill.*;
import static org.junit.jupiter.api.Assertions.*;

class ScalarAnimationStoreTest {
    private static OwnerScope owner() {
        return new OwnerScope(ScalarAnimationStoreTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
    }

    private static ScalarTween tween(long delay, long duration, PlaybackTiming.Fill fill) {
        return new ScalarTween(0f, 10f, new PlaybackTiming(delay, duration, 1, NORMAL, fill), Easing.LINEAR);
    }

    @Test void completionCompactsDenseSlotsAndRetainsTerminalOutput() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 3);
            var a = store.start(tween(0, 10, NONE));
            var b = store.start(tween(0, 20, BOTH));
            var c = store.start(tween(0, 40, BOTH));
            clock.advance(10);
            assertEquals(3, store.advance());
            assertEquals(FINISHED, store.status(a));
            assertEquals(10f, store.value(a));
            assertFalse(store.contributes(a));
            assertEquals(5f, store.value(b));
            assertEquals(2.5f, store.value(c));
            assertEquals(2, store.scheduledCount());
            assertEquals(3, store.liveCount());
            assertEquals(0, store.advance());
            clock.advance(10);
            assertEquals(2, store.advance());
            assertEquals(FINISHED, store.status(b));
            assertTrue(store.contributes(b));
            assertEquals(5f, store.value(c));
            clock.advance(20);
            assertEquals(1, store.advance());
            assertEquals(FINISHED, store.status(c));
            clock.advance(1);
            assertEquals(0, store.advance());
        }
    }

    @Test void releaseReusesSlotsWithoutRevivingStaleOrForeignHandles() {
        var clock = new ManualAnimationClock();
        try (var first = owner(); var second = owner()) {
            var a = ScalarAnimationStore.open(first, clock, 1);
            var b = ScalarAnimationStore.open(second, clock, 1);
            var definition = tween(0, 10, BOTH);
            var old = a.start(definition);
            var foreign = b.start(definition);
            assertEquals(old.token(), foreign.token());
            assertFalse(a.isCurrent(foreign));
            assertThrows(IllegalArgumentException.class, () -> a.value(foreign));
            assertFalse(a.release(foreign));
            assertThrows(IllegalStateException.class, () -> a.start(definition));
            assertEquals(1, a.scheduledCount());
            assertTrue(a.release(old));
            assertFalse(a.release(old));
            var replacement = a.start(definition);
            assertEquals((int) old.token(), (int) replacement.token());
            assertNotEquals(old.token(), replacement.token());
            assertFalse(a.isCurrent(old));
            assertTrue(a.isCurrent(replacement));
            assertTrue(b.isCurrent(foreign));
        }
    }

    @Test void delayAndZeroDurationPreserveContributionPolicy() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 3);
            var delayed = store.start(tween(5, 0, NONE));
            var immediate = store.start(tween(0, 0, FORWARDS));
            var backward = store.start(tween(10, 5, BACKWARDS));
            assertEquals(SCHEDULED, store.status(delayed));
            assertTrue(Float.isNaN(store.value(delayed)));
            assertFalse(store.contributes(delayed));
            assertEquals(FINISHED, store.status(immediate));
            assertTrue(store.contributes(immediate));
            assertEquals(10f, store.value(immediate));
            assertEquals(0f, store.value(backward));
            assertTrue(store.contributes(backward));
            clock.advance(5);
            assertEquals(1, store.advance());
            assertEquals(FINISHED, store.status(delayed));
            assertEquals(10f, store.value(delayed));
            assertFalse(store.contributes(delayed));
            assertEquals(1, store.scheduledCount());
        }
    }

    @Test void epochDiscontinuityRejectsBeforeMutationUntilScheduledTracksAreReleased() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 1);
            var handle = store.start(tween(0, 10, BOTH));
            clock.advance(5);
            store.advance();
            clock.seek(100);
            assertThrows(IllegalStateException.class, store::advance);
            assertEquals(5f, store.value(handle));
            assertTrue(store.release(handle));
            assertEquals(0, store.advance());
            var replacement = store.start(tween(0, 10, BOTH));
            clock.advance(5);
            store.advance();
            assertEquals(5f, store.value(replacement));
        }
    }

    @Test void overshootFailureRetiresOnlyTheFailedTrack() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 2);
            var overflowing = store.start(new ScalarTween(0f, Float.MAX_VALUE,
                    new PlaybackTiming(0, 10, 1, NORMAL, BOTH), Easing.OUT_BACK));
            var ordinary = store.start(tween(0, 10, BOTH));
            clock.advance(7);
            assertEquals(2, store.advance());
            assertEquals(FAILED, store.status(overflowing));
            assertFalse(store.contributes(overflowing));
            assertTrue(Float.isNaN(store.value(overflowing)));
            assertEquals(7f, store.value(ordinary), 0.00001f);
            assertEquals(1, store.scheduledCount());
        }
    }

    @Test void ownerCloseRevokesStoreAndExplicitCloseIsIdempotent() {
        var clock = new ManualAnimationClock();
        var owner = owner();
        var store = ScalarAnimationStore.open(owner, clock, 1);
        var handle = store.start(tween(0, 10, BOTH));
        owner.close();
        assertThrows(IllegalStateException.class, () -> store.value(handle));
        assertThrows(IllegalStateException.class, store::advance);
        store.close();
    }

    @Test void dormantHeapSkipsFutureTracksAndWakesAtCurrentBoundary() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 5);
            var late = store.start(tween(100, 10, BOTH));
            var first = store.start(tween(10, 10, BOTH));
            var removed = store.start(tween(30, 10, BOTH));
            var tied = store.start(tween(10, 0, BOTH));
            var early = store.start(tween(5, 2, BOTH));
            assertEquals(5, store.dormantCount());
            assertTrue(store.release(removed));
            clock.advance(4);
            assertEquals(0, store.advance());
            clock.advance(8);
            assertEquals(3, store.advance());
            assertEquals(2f, store.value(first));
            assertEquals(FINISHED, store.status(early));
            assertEquals(FINISHED, store.status(tied));
            assertEquals(early.token(), store.pollTerminalToken());
            assertEquals(tied.token(), store.pollTerminalToken());
            assertEquals(0L, store.pollTerminalToken());
            assertEquals(1, store.activeCount());
            assertEquals(1, store.dormantCount());
            clock.advance(93);
            assertEquals(2, store.advance());
            assertEquals(FINISHED, store.status(first));
            assertEquals(5f, store.value(late));
        }
    }

    @Test void dirtyCoalescesAndTerminalIsDeliveredOnce() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 2);
            var a = store.start(tween(0, 10, BOTH));
            var b = store.start(tween(5, 10, NONE));
            assertEquals(a.token(), store.pollDirtyToken());
            assertEquals(b.token(), store.pollDirtyToken());
            clock.advance(2);
            store.advance();
            clock.advance(2);
            store.advance();
            assertEquals(a.token(), store.pollDirtyToken());
            assertEquals(4f, store.value(a));
            assertEquals(0L, store.pollDirtyToken());
            clock.advance(6);
            store.advance();
            assertEquals(a.token(), store.pollTerminalToken());
            assertEquals(0L, store.pollTerminalToken());
            assertEquals(a.token(), store.pollDirtyToken());
            assertEquals(b.token(), store.pollDirtyToken());
            clock.advance(5);
            store.advance();
            assertEquals(b.token(), store.pollTerminalToken());
            assertEquals(b.token(), store.pollDirtyToken());
            assertFalse(store.contributes(b));
            clock.advance(1);
            assertEquals(0, store.advance());
            assertEquals(0L, store.pollTerminalToken());
            assertEquals(0L, store.pollDirtyToken());
        }
    }

    @Test void releaseRevokesQueuedEdgesBeforeSlotReuse() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 1);
            var old = store.start(tween(0, 0, BOTH));
            assertTrue(store.release(old));
            var replacement = store.start(tween(0, 10, BOTH));
            assertNotEquals(old.token(), replacement.token());
            assertEquals(0L, store.pollTerminalToken());
            assertEquals(replacement.token(), store.pollDirtyToken());
            assertEquals(0L, store.pollDirtyToken());
            clock.advance(10);
            store.advance();
            assertEquals(replacement.token(), store.pollTerminalToken());
            assertEquals(0L, store.pollTerminalToken());
        }
    }

    @Test void unreachableDeadlineDoesNotWrapIntoPast() {
        var clock = new ManualAnimationClock(100);
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 1);
            var delayed = store.start(tween(Long.MAX_VALUE, 0, BOTH));
            clock.advance(100);
            assertEquals(0, store.advance());
            assertEquals(1, store.dormantCount());
            assertEquals(SCHEDULED, store.status(delayed));
            clock.seek(300);
            assertThrows(IllegalStateException.class, store::advance);
            assertTrue(store.release(delayed));
            assertEquals(0, store.advance());
        }
    }

    @Test void unchangedContributingValueDoesNotPublishEveryFrame() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 1);
            var handle = store.start(new ScalarTween(3f, 3f,
                    new PlaybackTiming(0, 10, 1, NORMAL, BOTH), Easing.LINEAR));
            assertEquals(handle.token(), store.pollDirtyToken());
            clock.advance(5);
            assertEquals(1, store.advance());
            assertEquals(0L, store.pollDirtyToken());
            clock.advance(5);
            assertEquals(1, store.advance());
            assertEquals(0L, store.pollDirtyToken());
            assertEquals(handle.token(), store.pollTerminalToken());
        }
    }
    @Test void retargetKeepsHandleAndAcceptedValueWithoutPublishingFalseDirtyEdge() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 1);
            var handle = store.start(tween(0, 20, BOTH));
            long token = handle.token();
            long first = store.activationRevision(handle);
            assertEquals(token, store.pollDirtyToken());
            clock.advance(10);
            store.advance();
            assertEquals(5f, store.value(handle));
            assertEquals(token, store.pollDirtyToken());
            // An unaccepted clock snapshot must not affect the interruption value.
            clock.advance(5);
            long second = store.retarget(handle, 25f, 20, Easing.LINEAR);
            assertEquals(first + 1, second);
            assertEquals(token, handle.token());
            assertFalse(store.isCurrent(handle, first));
            assertTrue(store.isCurrent(handle, second));
            assertEquals(5f, store.value(handle));
            assertEquals(1, store.liveCount());
            assertEquals(1, store.activeCount());
            assertEquals(0L, store.pollDirtyToken());
            assertEquals(1, store.advance());
            assertEquals(10f, store.value(handle));
            clock.advance(15);
            store.advance();
            assertEquals(25f, store.value(handle));
            assertEquals(FINISHED, store.status(handle));
            assertEquals(token, store.pollTerminalToken());
            assertEquals(0L, store.pollTerminalToken());
        }
    }

    @Test void restartRevokesOldTerminalAndReusesFinishedSlot() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 1);
            var handle = store.start(tween(0, 0, BOTH));
            long first = store.activationRevision(handle);
            assertEquals(FINISHED, store.status(handle));
            long second = store.restart(handle, tween(10, 10, NONE));
            assertEquals(0L, store.pollTerminalToken());
            assertFalse(store.isCurrent(handle, first));
            assertEquals(1, store.dormantCount());
            assertEquals(0, store.activeCount());
            assertFalse(store.contributes(handle));
            assertEquals(handle.token(), store.pollDirtyToken());
            clock.advance(20);
            store.advance();
            assertEquals(handle.token(), store.pollTerminalToken());
            assertEquals(FINISHED, store.status(handle));
            long third = store.restart(handle, tween(0, 0, BOTH));
            assertFalse(store.isCurrent(handle, second));
            assertTrue(store.isCurrent(handle, third));
            assertEquals(handle.token(), store.pollTerminalToken());
            assertEquals(0L, store.pollTerminalToken());
            assertTrue(store.release(handle));
            var replacement = store.start(tween(0, 10, BOTH));
            assertFalse(store.isCurrent(handle, third));
            assertNotEquals(handle.token(), replacement.token());
        }
    }

    @Test void dormantRetargetRemovesHeapEntryAndZeroDurationSnaps() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 2);
            var dormant = store.start(tween(100, 10, BOTH));
            var other = store.start(tween(50, 10, BOTH));
            store.retarget(dormant, 9f, 0L, Easing.LINEAR);
            assertEquals(FINISHED, store.status(dormant));
            assertEquals(9f, store.value(dormant));
            assertEquals(1, store.dormantCount());
            assertEquals(dormant.token(), store.pollTerminalToken());
            clock.advance(55);
            assertEquals(1, store.advance());
            assertEquals(5f, store.value(other));
            clock.advance(55);
            assertEquals(1, store.advance());
            assertEquals(other.token(), store.pollTerminalToken());
            assertEquals(0L, store.pollTerminalToken());
        }
    }

    @Test void invalidReplacementLeavesPreviousActivationAndQueuesIntact() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 2);
            var handle = store.start(tween(0, 20, BOTH));
            var absent = store.start(tween(20, 10, NONE));
            long rev = store.activationRevision(handle);
            var jumping = new EasingCurve.Steps(2, EasingCurve.StepPosition.JUMP_START);
            assertThrows(IllegalArgumentException.class, () -> store.retarget(handle, 20f, 10, jumping));
            assertThrows(IllegalArgumentException.class, () -> store.retarget(handle, Float.NaN, 10, Easing.LINEAR));
            assertThrows(IllegalArgumentException.class, () -> store.retarget(handle, 20f, -1, Easing.LINEAR));
            assertThrows(IllegalStateException.class, () -> store.retarget(absent, 20f, 10, Easing.LINEAR));
            assertThrows(NullPointerException.class, () -> store.restart(handle, null));
            assertTrue(store.isCurrent(handle, rev));
            assertEquals(1, store.activeCount());
            assertEquals(1, store.dormantCount());
            assertEquals(handle.token(), store.pollDirtyToken());
            assertEquals(absent.token(), store.pollDirtyToken());
            clock.advance(10);
            assertEquals(1, store.advance());
            assertEquals(5f, store.value(handle));
        }
    }

    @Test void reanchorPreservesActiveProgressAndDormantRemainingDelay() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 2);
            var active = store.start(tween(0, 20, BOTH));
            var dormant = store.start(tween(10, 10, BOTH));
            clock.advance(4);
            assertEquals(1, store.advance());
            assertEquals(2f, store.value(active));
            assertEquals(active.token(), store.pollDirtyToken());
            assertEquals(dormant.token(), store.pollDirtyToken());
            long rev = store.activationRevision(active);
            clock.seek(-20);
            assertThrows(IllegalStateException.class, store::advance);
            store.reanchor();
            assertEquals(2f, store.value(active));
            assertTrue(store.isCurrent(active, rev));
            assertEquals(0, store.advance());
            assertEquals(0L, store.pollDirtyToken());
            assertEquals(0L, store.pollTerminalToken());
            clock.advance(5);
            assertEquals(1, store.advance());
            assertEquals(4.5f, store.value(active));
            assertEquals(1, store.dormantCount());
            clock.advance(1);
            assertEquals(2, store.advance());
            assertEquals(0, store.dormantCount());
            assertEquals(0f, store.value(dormant));
            clock.advance(10);
            assertEquals(2, store.advance());
            assertEquals(FINISHED, store.status(active));
            assertEquals(FINISHED, store.status(dormant));
        }
    }

    @Test void impossibleReanchorRejectsAtomicallyBeforeChangingAnyOrigin() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 2);
            var first = store.start(tween(0, 20, BOTH));
            clock.advance(10);
            store.advance();
            var second = store.start(tween(0, 20, BOTH));
            clock.seek(-ClockSnapshot.MAX_ABS_NANOS);
            assertThrows(IllegalArgumentException.class, store::reanchor);
            assertThrows(IllegalStateException.class, store::advance);
            assertEquals(5f, store.value(first));
            assertEquals(0f, store.value(second));
            clock.seek(100);
            store.reanchor();
            clock.advance(5);
            store.advance();
            assertEquals(7.5f, store.value(first));
            assertEquals(2.5f, store.value(second));
        }
    }

    @Test void springAndTweenShareCapacityAndTerminalQueue() {
        var clock = new ManualAnimationClock();
        var driver = new SpringDriver(12, 1);
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 2);
            var tween = store.start(tween(0, 100_000_000L, BOTH));
            var spring = store.startSpring(new ScalarSpring(driver, 0, 1, 0), 1e-4, 1e-4);
            assertEquals(2, store.activeCount());
            assertThrows(IllegalStateException.class, () -> store.start(tween(0, 1, BOTH)));
            assertEquals(tween.token(), store.pollDirtyToken());
            assertEquals(spring.token(), store.pollDirtyToken());
            clock.advance(100_000_000L);
            assertEquals(2, store.advance());
            assertEquals(FINISHED, store.status(tween));
            assertEquals(tween.token(), store.pollTerminalToken());
            assertEquals(SCHEDULED, store.status(spring));
            assertTrue(store.springVelocity(spring) > 0);
            clock.advance(10_000_000_000L);
            assertEquals(1, store.advance());
            assertEquals(FINISHED, store.status(spring));
            assertEquals(1f, store.value(spring));
            assertEquals(0.0, store.springVelocity(spring));
            assertEquals(spring.token(), store.pollTerminalToken());
            assertEquals(0L, store.pollTerminalToken());
            assertEquals(0, store.scheduledCount());
        }
    }

    @Test void springRetargetPreservesAnalyticStateAndHandle() {
        var clock = new ManualAnimationClock();
        var driver = new SpringDriver(9, 0.4);
        var definition = new ScalarSpring(driver, 0, 2, 0.5);
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 1);
            var handle = store.startSpring(definition, 1e-8, 1e-8);
            clock.advance(130_000_000L);
            store.advance();
            float value = store.value(handle);
            double velocity = store.springVelocity(handle);
            long previous = store.activationRevision(handle);
            var nextDriver = new SpringDriver(7, 0.7);
            assertEquals(previous + 1, store.retargetSpring(handle, nextDriver, -1, 1e-8, 1e-8));
            assertEquals(value, store.value(handle));
            assertEquals(velocity, store.springVelocity(handle));
            assertFalse(store.isCurrent(handle, previous));
            var expected = new double[2];
            var next = definition.retarget(130_000_000L, nextDriver, -1, expected, 0);
            next.sample(77_000_000L, expected, 0);
            clock.advance(77_000_000L);
            assertEquals(1, store.advance());
            assertEquals((float) expected[0], store.value(handle));
            assertEquals(expected[1], store.springVelocity(handle));
        }
    }

    @Test void mixedRestartAndReleaseRevokeOldActivationAndCompactSpringBucket() {
        var clock = new ManualAnimationClock();
        var driver = new SpringDriver(5, 0);
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 2);
            var a = store.startSpring(new ScalarSpring(driver, 0, 1, 0), 1e-6, 1e-6);
            var b = store.startSpring(new ScalarSpring(driver, 1, 3, 0), 1e-6, 1e-6);
            store.restart(a, tween(50, 50, BOTH));
            assertEquals(1, store.activeCount());
            assertEquals(1, store.dormantCount());
            assertThrows(IllegalStateException.class, () -> store.springVelocity(a));
            store.restartSpring(a, new ScalarSpring(driver, 4, 4, 0), 1e-6, 1e-6);
            assertEquals(FINISHED, store.status(a));
            assertEquals(0, store.dormantCount());
            assertTrue(store.release(a));
            assertEquals(0L, store.pollTerminalToken());
            var replacement = store.start(tween(0, 100, BOTH));
            assertFalse(store.isCurrent(a));
            assertNotEquals(a.token(), replacement.token());
            clock.advance(100_000_000L);
            assertEquals(2, store.advance());
            assertEquals(SCHEDULED, store.status(b));
            assertTrue(store.springVelocity(b) > 0);
        }
    }

    @Test void springReanchorAndInvalidRestartPreserveProgress() {
        var clock = new ManualAnimationClock();
        var driver = new SpringDriver(8, 0.6);
        var definition = new ScalarSpring(driver, 0, 1, 0);
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 1);
            var handle = store.startSpring(definition, 1e-6, 1e-6);
            clock.advance(200_000_000L);
            store.advance();
            long rev = store.activationRevision(handle);
            float value = store.value(handle);
            assertThrows(IllegalArgumentException.class, () -> store.restartSpring(handle, definition, 0, 1e-6));
            assertTrue(store.isCurrent(handle, rev));
            clock.seek(-100);
            assertThrows(IllegalStateException.class, store::advance);
            store.reanchor();
            assertEquals(value, store.value(handle));
            clock.advance(100_000_000L);
            assertEquals(1, store.advance());
            var expected = new double[2];
            definition.sample(300_000_000L, expected, 0);
            assertEquals((float) expected[0], store.value(handle));
            assertEquals(expected[1], store.springVelocity(handle));
        }
    }

    @Test void floatOutputOverflowFailsOnlyTheSpringTrack() {
        var clock = new ManualAnimationClock();
        var driver = new SpringDriver(1, 0);
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 2);
            var bad = store.startSpring(new ScalarSpring(driver, 0, 0, 1e40), 1e-6, 1e-6);
            var good = store.startSpring(new ScalarSpring(driver, 0, 1, 0), 1e-6, 1e-6);
            clock.advance(1_000_000_000L);
            assertEquals(2, store.advance());
            assertEquals(FAILED, store.status(bad));
            assertFalse(store.contributes(bad));
            assertEquals(bad.token(), store.pollTerminalToken());
            assertEquals(SCHEDULED, store.status(good));
            assertEquals(1, store.activeCount());
        }
    }

    @Test void exponentialSharesCapacityAndCompletesOnce() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 3);
            var tween = store.start(tween(0, 100, BOTH));
            var spring = store.startSpring(new ScalarSpring(new SpringDriver(12, 1), 0, 1, 0), 1e-6, 1e-6);
            var track = ScalarExponential.smoothing(new ExponentialDriver(10), 0, 2);
            var exponential = store.startExponential(track, 1e-5, 1e-5);
            assertEquals(3, store.activeCount());
            assertThrows(IllegalStateException.class, () -> store.startExponential(track, 1e-5, 1e-5));
            clock.advance(10_000_000_000L);
            assertEquals(3, store.advance());
            assertEquals(tween.token(), store.pollTerminalToken());
            assertEquals(spring.token(), store.pollTerminalToken());
            assertEquals(exponential.token(), store.pollTerminalToken());
            assertEquals(0L, store.pollTerminalToken());
            assertEquals(FINISHED, store.status(exponential));
            assertEquals(2f, store.value(exponential));
            assertEquals(0.0, store.exponentialVelocity(exponential));
            assertEquals(0, store.activeCount());
        }
    }

    @Test void decayRetargetKeepsDoublePositionAndVelocity() {
        var clock = new ManualAnimationClock();
        var initial = ScalarExponential.decay(new ExponentialDriver(3), 1, 4);
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 1);
            var handle = store.startExponential(initial, 1e-9, 1e-9);
            clock.advance(100_000_000L);
            store.advance();
            var expected = new double[2];
            initial.sample(100_000_000L, expected, 0);
            var nextDriver = new ExponentialDriver(7);
            var next = ScalarExponential.decay(nextDriver, expected[0], expected[1]);
            long rev = store.activationRevision(handle);
            assertEquals(rev + 1, store.retargetDecay(handle, nextDriver, 1e-9, 1e-9));
            assertFalse(store.isCurrent(handle, rev));
            assertEquals((float) expected[0], store.value(handle));
            assertEquals(expected[1], store.exponentialVelocity(handle));
            clock.advance(200_000_000L);
            store.advance();
            next.sample(200_000_000L, expected, 0);
            assertEquals((float) expected[0], store.value(handle));
            assertEquals(expected[1], store.exponentialVelocity(handle));
        }
    }

    @Test void smoothingRetargetAndReanchorPreservePosition() {
        var clock = new ManualAnimationClock();
        var driver = new ExponentialDriver(2);
        var initial = ScalarExponential.smoothing(driver, 0, 10);
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 1);
            var handle = store.startExponential(initial, 1e-9, 1e-9);
            clock.advance(100_000_000L);
            store.advance();
            var expected = new double[2];
            initial.sample(100_000_000L, expected, 0);
            float previous = store.value(handle);
            var next = ScalarExponential.smoothing(driver, expected[0], -2);
            store.retargetSmoothing(handle, driver, -2, 1e-9, 1e-9);
            assertEquals(previous, store.value(handle));
            assertEquals(next.initialVelocity(), store.exponentialVelocity(handle));
            clock.seek(-10);
            assertThrows(IllegalStateException.class, store::advance);
            store.reanchor();
            clock.advance(100_000_000L);
            store.advance();
            next.sample(100_000_000L, expected, 0);
            assertEquals((float) expected[0], store.value(handle));
            assertEquals(expected[1], store.exponentialVelocity(handle));
        }
    }

    @Test void exponentialSwitchAndReleaseCompactWithoutLeakingEvents() {
        var clock = new ManualAnimationClock();
        var track = ScalarExponential.decay(new ExponentialDriver(2), 0, 4);
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 2);
            var a = store.startExponential(track, 1e-9, 1e-9);
            var b = store.startExponential(track, 1e-9, 1e-9);
            var revision = store.activationRevision(a);
            assertThrows(IllegalArgumentException.class, () -> store.restartExponential(a, track, 0, 1));
            assertTrue(store.isCurrent(a, revision));
            store.restart(a, tween(0, 0, BOTH));
            assertThrows(IllegalStateException.class, () -> store.exponentialVelocity(a));
            store.restartExponential(a, track, 1e-9, 1e-9);
            assertEquals(0L, store.pollTerminalToken());
            assertTrue(store.release(a));
            assertEquals(1, store.activeCount());
            clock.advance(500_000_000L);
            assertEquals(1, store.advance());
            var expected = new double[2];
            track.sample(500_000_000L, expected, 0);
            assertEquals((float) expected[0], store.value(b));
            assertEquals(expected[1], store.exponentialVelocity(b));
        }
    }
    private static ScalarKeyframe keyframe(long delay) {
        var clip = new ScalarKeyframeClip(new long[]{0, 10, 20, 30}, new float[]{0, 10, 20, 30},
                new ScalarKeyframeClip.Mode[]{ScalarKeyframeClip.Mode.STEP, ScalarKeyframeClip.Mode.LINEAR,
                        ScalarKeyframeClip.Mode.LINEAR},
                new EasingCurve[]{Easing.LINEAR, Easing.LINEAR, Easing.LINEAR}, null, null);
        return new ScalarKeyframe(clip, new PlaybackTiming(delay, 30, 1, NORMAL, BOTH));
    }

    @Test void keyframesReuseTimedLifecycleAcrossDelayCompactionAndRestart() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 3);
            var tween = store.start(tween(0, 5, BOTH));
            var first = store.start(keyframe(0));
            var delayed = store.start(keyframe(10));
            assertEquals(2, store.activeCount());
            assertEquals(1, store.dormantCount());
            clock.advance(5);
            assertEquals(2, store.advance());
            assertEquals(tween.token(), store.pollTerminalToken());
            assertEquals(0f, store.value(first));
            clock.advance(10);
            assertEquals(2, store.advance());
            assertEquals(15f, store.value(first));
            assertEquals(0f, store.value(delayed));
            assertEquals(0, store.dormantCount());
            assertTrue(store.release(first));
            clock.advance(10);
            store.advance();
            assertEquals(15f, store.value(delayed));
            long revision = store.activationRevision(delayed);
            assertEquals(revision + 1, store.retarget(delayed, 25f, 10, Easing.LINEAR));
            assertEquals(15f, store.value(delayed));
            clock.advance(10);
            store.advance();
            assertEquals(FINISHED, store.status(delayed));
            assertEquals(25f, store.value(delayed));
            store.restart(delayed, keyframe(0));
            assertEquals(0L, store.pollTerminalToken());
            clock.advance(30);
            store.advance();
            assertEquals(FINISHED, store.status(delayed));
            assertEquals(30f, store.value(delayed));
            assertEquals(delayed.token(), store.pollTerminalToken());
            assertEquals(0L, store.pollTerminalToken());
        }
    }

    @Test void invalidKeyframeOutputFailsOnlyItsOwnActivation() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 2);
            var clip = new ScalarKeyframeClip(new long[]{0, 100_000_000_000L}, new float[]{0, 1},
                    new ScalarKeyframeClip.Mode[]{ScalarKeyframeClip.Mode.CUBIC_HERMITE},
                    new EasingCurve[]{Easing.LINEAR}, new float[]{0, 0}, new float[]{Float.MAX_VALUE, 0});
            var bad = store.start(new ScalarKeyframe(clip, new PlaybackTiming(0, clip.durationNanos(), 1, NORMAL, BOTH)));
            var good = store.start(tween(0, clip.durationNanos(), BOTH));
            clock.advance(50_000_000_000L);
            assertEquals(2, store.advance());
            assertEquals(FAILED, store.status(bad));
            assertFalse(store.contributes(bad));
            assertEquals(SCHEDULED, store.status(good));
            assertEquals(5f, store.value(good));
            assertEquals(bad.token(), store.pollTerminalToken());
        }
    }
    @Test void commonPlaybackAdmissionReusesHandleAcrossSpecializedBuckets() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 1);
            var handle = store.startPlayback(new ScalarPlayback.Timed(tween(0, 100, BOTH)));
            long first = store.activationRevision(handle);
            var spring = new ScalarSpring(new SpringDriver(8, 1), 1, 2, 0);
            long second = store.restartPlayback(handle, new ScalarPlayback.Spring(spring, 0.001, 0.001));
            assertEquals(first + 1, second);
            assertEquals(1f, store.value(handle));
            assertFalse(store.isCurrent(handle, first));
            assertTrue(store.isCurrent(handle, second));
            var decay = ScalarExponential.decay(new ExponentialDriver(2), 3, 4);
            long third = store.restartPlayback(handle, new ScalarPlayback.Exponential(decay, 0.001, 0.001));
            assertEquals(second + 1, third);
            assertEquals(3f, store.value(handle));
            assertEquals(4.0, store.exponentialVelocity(handle));
            assertEquals(1, store.liveCount());
            assertEquals(1, store.activeCount());
            assertThrows(IllegalArgumentException.class,
                    () -> new ScalarPlayback.Spring(spring, 0, 1));
            assertTrue(store.isCurrent(handle, third));
            assertEquals(3f, store.value(handle));
        }
    }

    @Test void sharedDecayRetargetReportsNewAsymptoteAndPreservesVelocity() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 1);
            var decay = ScalarExponential.decay(new ExponentialDriver(2), 0, 2);
            var handle = store.startPlayback(new ScalarPlayback.Exponential(decay, 1e-8, 1e-8));
            clock.advance(250_000_000L); store.advance();
            double[] expected = new double[2];
            decay.sample(250_000_000L, expected, 0);
            var next = new ExponentialDriver(4);
            float endpoint = store.retargetPlayback(handle, new ScalarRetarget.Decay(next, 1e-8, 1e-8));
            assertEquals((float) (expected[0] + expected[1] / 4), endpoint, 1e-6f);
            assertEquals((float) expected[0], store.value(handle), 1e-6f);
            assertEquals(expected[1], store.exponentialVelocity(handle), 1e-12);
            clock.advance(20_000_000_000L); store.advance();
            assertEquals(FINISHED, store.status(handle));
            assertEquals(endpoint, store.value(handle));
        }
    }
    @Test void statisticsAreDetachedAndObserveOnlyExistingStoreBoundaries() {
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 4);
            var first = store.start(tween(0, 10, BOTH));
            var delayed = store.start(tween(20, 10, BOTH));
            var spring = store.startSpring(new ScalarSpring(new SpringDriver(12, 1), 0, 1, 0), 1e-6, 1e-6);
            var exp = store.startExponential(ScalarExponential.smoothing(new ExponentialDriver(10), 0, 2), 1e-6, 1e-6);
            var stats = new ScalarAnimationStore.Statistics();
            store.copyStatistics(stats);
            assertEquals(4, stats.peakLive());
            assertEquals(1, stats.activeTimed());
            assertEquals(1, stats.activeSpring());
            assertEquals(1, stats.activeExponential());
            assertEquals(1, stats.dormantTimed());
            assertEquals(4, stats.pendingDirty());
            assertEquals(4L, stats.admissions());
            clock.advance(10);
            store.copyStatistics(stats);
            assertEquals(0L, stats.boundaryNanos());
            assertEquals(0L, stats.visited());
            assertEquals(3, store.advance());
            assertEquals(0L, stats.visited()); // unchanged until explicitly copied
            store.copyStatistics(stats);
            assertEquals(3, stats.lastVisited());
            assertEquals(3L, stats.visited());
            assertEquals(1L, stats.acceptedBoundaries());
            assertEquals(1L, stats.finished());
            assertEquals(1, stats.pendingTerminal());
            assertEquals(first.token(), store.pollTerminalToken());
            assertEquals(first.token(), store.pollDirtyToken());
            assertTrue(store.release(spring));
            assertTrue(store.release(exp));
            clock.advance(10);
            assertEquals(1, store.advance());
            assertEquals(0, store.advance());
            store.copyStatistics(stats);
            assertEquals(0, stats.lastVisited());
            assertEquals(4L, stats.visited());
            assertEquals(1L, stats.awakened());
            assertEquals(0, stats.dormantTimed());
            assertEquals(0, stats.pendingTerminal());
            assertEquals(2L, stats.releases());
            store.restart(delayed, tween(0, 0, BOTH));
            store.copyStatistics(stats);
            assertEquals(1L, stats.replacements());
            assertEquals(2L, stats.finished());
            assertEquals(1, stats.pendingTerminal());
        }
    }

}
