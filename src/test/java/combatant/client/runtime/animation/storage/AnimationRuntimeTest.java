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
import combatant.client.runtime.animation.track.PlaybackTiming;
import combatant.client.runtime.animation.track.ScalarTween;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static combatant.client.runtime.animation.clock.AnimationClock.Domain.*;
import static org.junit.jupiter.api.Assertions.*;

class AnimationRuntimeTest {
    private static OwnerScope owner() {
        return new OwnerScope(AnimationRuntimeTest.class, OwnerScope.Lifetime.FEATURE, () -> true);
    }

    private static ScalarTween tween() {
        return new ScalarTween(0f, 10f, new PlaybackTiming(0, 100, 1,
                PlaybackTiming.Direction.NORMAL, PlaybackTiming.Fill.BOTH), Easing.LINEAR);
    }

    @Test void managedDomainsUseIndependentExplicitBoundaries() {
        try (var owner = owner()) {
            var runtime = AnimationRuntime.open(owner);
            var render = runtime.openBoundary(RENDER, 1000, 2);
            var game = runtime.openBoundary(GAME, 9000, 2);
            var r = render.start(tween());
            var g = game.start(tween());
            assertSame(render, runtime.store(RENDER));
            assertNull(runtime.store(REALTIME));
            assertEquals(1, runtime.advanceBoundary(RENDER, 1050));
            assertEquals(5f, render.value(r));
            assertEquals(0f, game.value(g));
            assertEquals(0, runtime.advanceBoundary(RENDER, 1050));
            assertEquals(1, runtime.advanceBoundary(GAME, 9025));
            assertEquals(2.5f, game.value(g));
            assertThrows(IllegalArgumentException.class, () -> runtime.advanceBoundary(RENDER, 1049));
            assertEquals(50L, runtime.snapshot(RENDER).timeNanos());
            assertThrows(IllegalStateException.class, () -> runtime.openBoundary(RENDER, 0, 2));
            assertThrows(IllegalStateException.class, () -> runtime.advancePublished(RENDER));
        }
    }

    @Test void externalManualClockRequiresExplicitReanchorAfterSeek() {
        try (var owner = owner()) {
            var runtime = AnimationRuntime.open(owner);
            var clock = new ManualAnimationClock();
            var store = runtime.register(clock, 1);
            var handle = store.start(tween());
            clock.advance(40);
            runtime.advancePublished(MANUAL);
            assertEquals(4f, store.value(handle));
            clock.seek(1000);
            assertThrows(IllegalStateException.class, () -> runtime.advancePublished(MANUAL));
            runtime.reanchorPublished(MANUAL);
            assertEquals(4f, store.value(handle));
            clock.advance(10);
            runtime.advancePublished(MANUAL);
            assertEquals(5f, store.value(handle));
            assertThrows(IllegalStateException.class, () -> runtime.advanceBoundary(MANUAL, 10));
        }
    }

    @Test void resetRejectsScheduledTracksAndPreservesTerminalOutputs() {
        try (var owner = owner()) {
            var runtime = AnimationRuntime.open(owner);
            var store = runtime.openBoundary(RENDER, 0, 2);
            var handle = store.start(tween());
            assertThrows(IllegalStateException.class, () -> runtime.resetBoundary(RENDER, 99, 1000));
            assertEquals(0L, runtime.snapshot(RENDER).epoch());
            runtime.advanceBoundary(RENDER, 100);
            runtime.resetBoundary(RENDER, 500, 7);
            assertEquals(1L, runtime.snapshot(RENDER).epoch());
            assertEquals(7L, runtime.snapshot(RENDER).timeNanos());
            assertEquals(10f, store.value(handle));
            var next = store.start(tween());
            runtime.advanceBoundary(RENDER, 550);
            assertEquals(5f, store.value(next));
        }
    }

    @Test void domainCloseReclaimsBudgetAndReopenDoesNotReviveHandles() {
        long fixed = AnimationRuntime.REGISTRY_BYTES + AnimationMemoryBudget.storeBytes(1);
        var budget = new AnimationMemoryBudget(fixed + AnimationMemoryBudget.timedBytes(tween()));
        try (var owner = owner()) {
            var runtime = AnimationRuntime.open(owner, budget);
            var old = runtime.openBoundary(RENDER, 0, 1);
            var handle = old.start(tween());
            long used = budget.used();
            assertThrows(AnimationMemoryBudget.Exhausted.class, () -> runtime.openBoundary(GAME, 0, 1));
            assertEquals(used, budget.used());
            assertNull(runtime.store(GAME));
            assertTrue(runtime.closeDomain(RENDER));
            assertFalse(runtime.closeDomain(RENDER));
            assertEquals(AnimationRuntime.REGISTRY_BYTES, budget.used());
            assertThrows(IllegalStateException.class, () -> old.value(handle));
            var replacement = runtime.openBoundary(RENDER, 0, 1);
            var next = replacement.start(tween());
            assertFalse(replacement.isCurrent(handle));
            assertTrue(replacement.isCurrent(next));
        }
        assertEquals(0L, budget.used());
    }

    @Test void inactiveOwnerSkipsSamplingAndResumesAtPublishedTime() {
        var active = new AtomicBoolean(true);
        try (var owner = new OwnerScope(AnimationRuntimeTest.class, OwnerScope.Lifetime.FEATURE, active::get)) {
            var runtime = AnimationRuntime.open(owner);
            var store = runtime.openBoundary(GAME, 0, 1);
            var handle = store.start(tween());
            active.set(false);
            assertEquals(0, runtime.advanceBoundary(GAME, 30));
            assertEquals(0f, store.value(handle));
            assertEquals(30L, runtime.snapshot(GAME).timeNanos());
            active.set(true);
            assertEquals(1, runtime.advanceBoundary(GAME, 50));
            assertEquals(5f, store.value(handle));
        }
    }

    @Test void registryRejectsForeignThreadAndExplicitCloseIsIdempotent() throws InterruptedException {
        var budget = new AnimationMemoryBudget(100_000);
        try (var owner = owner()) {
            var runtime = AnimationRuntime.open(owner, budget);
            runtime.openBoundary(RENDER, 0, 1);
            var failure = new AtomicReference<Throwable>();
            var thread = new Thread(() -> {
                try { runtime.advanceBoundary(RENDER, 10); }
                catch (Throwable ex) { failure.set(ex); }
            });
            thread.start();
            thread.join();
            assertInstanceOf(IllegalStateException.class, failure.get());
            assertEquals(0L, runtime.snapshot(RENDER).timeNanos());
            runtime.close();
            runtime.close();
            assertEquals(0L, budget.used());
            assertThrows(IllegalStateException.class, () -> runtime.store(RENDER));
        }
        assertEquals(0L, budget.used());
    }
}
