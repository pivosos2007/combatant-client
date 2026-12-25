/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.storage;

import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.animation.clock.ManualAnimationClock;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.easing.EasingCurve;
import combatant.client.runtime.animation.track.PlaybackTiming;
import combatant.client.runtime.animation.track.ScalarTween;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AnimationMemoryBudgetTest {
    private static OwnerScope owner() {
        return new OwnerScope(AnimationMemoryBudgetTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
    }

    private static ScalarTween tween(EasingCurve curve) {
        return new ScalarTween(0f, 10f, new PlaybackTiming(0, 10, 1,
                PlaybackTiming.Direction.NORMAL, PlaybackTiming.Fill.BOTH), curve);
    }

    @Test void reservationsRejectWithoutMutationAndCloseIdempotently() {
        var budget = new AnimationMemoryBudget(100);
        var a = budget.reserve(40);
        try (var b = budget.reserve(60)) {
            assertEquals(100L, budget.used());
            assertThrows(AnimationMemoryBudget.Exhausted.class, () -> a.grow(1));
            assertEquals(40L, a.bytes());
            a.shrink(10);
            b.grow(10);
            assertThrows(IllegalArgumentException.class, () -> a.shrink(31));
            a.close();
            a.close();
            assertEquals(70L, budget.used());
        }
        assertEquals(0L, budget.used());
    }

    @Test void twoOwnersShareFixedCapacityAndReleaseOnClose() {
        long fixed = AnimationMemoryBudget.storeBytes(2);
        var budget = new AnimationMemoryBudget(fixed);
        var clock = new ManualAnimationClock();
        try (var first = owner(); var second = owner()) {
            var store = ScalarAnimationStore.open(first, clock, 2, budget);
            assertEquals(fixed, budget.used());
            assertThrows(AnimationMemoryBudget.Exhausted.class,
                    () -> ScalarAnimationStore.open(second, clock, 2, budget));
            store.close();
            store.close();
            assertEquals(0L, budget.used());
            ScalarAnimationStore.open(second, clock, 2, budget);
            assertEquals(fixed, budget.used());
        }
        assertEquals(0L, budget.used());
    }

    @Test void failedTimedRestartKeepsActivationAndReleaseReturnsCharge() {
        var definition = tween(new EasingCurve.Sampled(new float[]{0f, .5f, 1f}));
        long fixed = AnimationMemoryBudget.storeBytes(2), cost = AnimationMemoryBudget.timedBytes(definition);
        var budget = new AnimationMemoryBudget(fixed + cost);
        var clock = new ManualAnimationClock();
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, clock, 2, budget);
            var handle = store.start(definition);
            assertEquals(fixed + cost, budget.used());
            assertThrows(AnimationMemoryBudget.Exhausted.class, () -> store.start(tween(Easing.LINEAR)));
            assertThrows(AnimationMemoryBudget.Exhausted.class, () -> store.restart(handle, tween(Easing.LINEAR)));
            assertEquals(1L, store.activationRevision(handle));
            clock.advance(5);
            store.advance();
            assertEquals(5f, store.value(handle));
            assertEquals(1, store.liveCount());
            assertTrue(store.release(handle));
            assertEquals(fixed, budget.used());
            store.start(tween(Easing.LINEAR));
        }
        assertEquals(0L, budget.used());
    }
    @Test void statisticsPreservePeakAndCountOnlyExhaustion() {
        var budget = new AnimationMemoryBudget(100);
        var stats = new AnimationMemoryBudget.Statistics();
        var a = budget.reserve(40);
        try (a; var b = budget.reserve(50)) {
            assertThrows(AnimationMemoryBudget.Exhausted.class, () -> a.grow(11));
            assertThrows(IllegalArgumentException.class, () -> b.grow(-1));
            budget.copyStatistics(stats);
            assertEquals(100L, stats.limit());
            assertEquals(90L, stats.used());
            assertEquals(90L, stats.peakUsed());
            assertEquals(1L, stats.rejectedReservations());
            a.shrink(30);
            assertEquals(40L, a.peakBytes());
            b.grow(40);
            budget.copyStatistics(stats);
            assertEquals(100L, stats.used());
            assertEquals(100L, stats.peakUsed());
        }
        budget.copyStatistics(stats);
        assertEquals(0L, stats.used());
        assertEquals(100L, stats.peakUsed());
        assertEquals(1L, stats.rejectedReservations());
    }

    @Test void storeStatisticsDistinguishSlotCapacityFromBudgetExhaustion() {
        var track = tween(Easing.LINEAR);
        long fixed = AnimationMemoryBudget.storeBytes(1), charge = AnimationMemoryBudget.timedBytes(track);
        var budget = new AnimationMemoryBudget(fixed + charge);
        try (var owner = owner()) {
            var store = ScalarAnimationStore.open(owner, new ManualAnimationClock(), 1, budget);
            var h = store.start(track);
            assertThrows(IllegalStateException.class, () -> store.start(track));
            assertThrows(AnimationMemoryBudget.Exhausted.class, () -> store.restart(h, track));
            var stats = new ScalarAnimationStore.Statistics();
            store.copyStatistics(stats);
            assertEquals(1, stats.live());
            assertEquals(1L, stats.admissions());
            assertEquals(1L, stats.capacityRejections());
            assertEquals(1L, stats.budgetRejections());
            assertEquals(0L, stats.replacements());
            assertEquals(fixed + charge, stats.peakReservedBytes());
            assertTrue(store.release(h));
            store.copyStatistics(stats);
            assertEquals(fixed, stats.reservedBytes());
            assertEquals(fixed + charge, stats.peakReservedBytes());
            assertEquals(1L, stats.releases());
        }
    }

}
