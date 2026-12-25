/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.framegraph;

import combatant.client.render.engine.core.RenderPhase;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PassSchedulerMatchTest {
    private static final FrameGraphPassContract CONTRACT =
            FrameGraphPassContract.sideEffect(RenderPhase.WORLD_POST_HAND, "pass");

    @Test
    void frameMatchSamplesEveryPredicateOnceAndAllocatesNoReplacementList() {
        PassScheduler scheduler = new PassScheduler();
        AtomicInteger first = new AtomicInteger();
        AtomicInteger second = new AtomicInteger();
        AtomicInteger third = new AtomicInteger();
        scheduler.add(node(RenderPhase.NONE, "none", () -> {
            first.incrementAndGet();
            return true;
        }));
        scheduler.add(node(RenderPhase.WORLD_POST_HAND, "world", () -> {
            second.incrementAndGet();
            return false;
        }));
        scheduler.add(node(RenderPhase.WORLD_POST_HAND, "world-2", () -> {
            third.incrementAndGet();
            return true;
        }));
        List<RenderPassNode> expected = scheduler.enabledFrameNodes();
        assertEquals(2, expected.size());
        first.set(0);
        second.set(0);
        third.set(0);

        assertTrue(scheduler.matchesEnabledFrame(expected));
        assertEquals(1, first.get());
        assertEquals(1, second.get());
        assertEquals(1, third.get());
        assertTrue(scheduler.matchesEnabledFrame(expected));
        assertEquals(2, first.get());
        assertEquals(2, second.get());
        assertEquals(2, third.get());
        assertFalse(scheduler.matchesEnabledFrame(null));
    }

    @Test
    void frameMismatchStillSamplesAllPredicatesAndDetectsChangedOrderOrMembers() {
        PassScheduler scheduler = new PassScheduler();
        AtomicInteger first = new AtomicInteger();
        AtomicInteger second = new AtomicInteger();
        AtomicInteger third = new AtomicInteger();
        AtomicBoolean thirdEnabled = new AtomicBoolean(true);
        RenderPassNode firstNode = node(RenderPhase.NONE, "first", () -> {
            first.incrementAndGet();
            return true;
        });
        RenderPassNode secondNode = node(RenderPhase.NONE, "second", () -> {
            second.incrementAndGet();
            return true;
        });
        RenderPassNode thirdNode = node(RenderPhase.NONE, "third", () -> {
            third.incrementAndGet();
            return thirdEnabled.get();
        });
        scheduler.add(firstNode);
        scheduler.add(secondNode);
        scheduler.add(thirdNode);
        List<RenderPassNode> expected = scheduler.enabledFrameNodes();
        first.set(0);
        second.set(0);
        third.set(0);

        thirdEnabled.set(false);
        assertFalse(scheduler.matchesEnabledFrame(expected));
        assertEquals(1, first.get());
        assertEquals(1, second.get());
        assertEquals(1, third.get());
        assertFalse(scheduler.matchesEnabledFrame(List.of(firstNode, thirdNode)));
        assertFalse(scheduler.matchesEnabledFrame(List.of(secondNode, firstNode)));
        List<RenderPassNode> shortened = scheduler.enabledFrameNodes();
        assertEquals(List.of(firstNode, secondNode), shortened);
        assertTrue(scheduler.matchesEnabledFrame(shortened));

        scheduler.add(node(RenderPhase.NONE, "fourth", () -> true));
        assertFalse(scheduler.matchesEnabledFrame(shortened));
    }

    @Test
    void phaseMatchSamplesOnlyRequestedPhaseAndDetectsChanges() {
        PassScheduler scheduler = new PassScheduler();
        AtomicInteger world = new AtomicInteger();
        AtomicInteger none = new AtomicInteger();
        AtomicBoolean worldEnabled = new AtomicBoolean(true);
        scheduler.add(node(RenderPhase.WORLD_POST_HAND, "world", () -> {
            world.incrementAndGet();
            return worldEnabled.get();
        }));
        scheduler.add(node(RenderPhase.NONE, "none", () -> {
            none.incrementAndGet();
            return true;
        }));
        List<RenderPassNode> worldExpected = scheduler.enabledNodes(RenderPhase.WORLD_POST_HAND);
        world.set(0);
        none.set(0);
        assertTrue(scheduler.matchesEnabledNodes(RenderPhase.WORLD_POST_HAND, worldExpected));
        assertEquals(1, world.get());
        assertEquals(0, none.get());
        assertTrue(scheduler.matchesEnabledNodes(RenderPhase.WORLD_POST_HAND, worldExpected));
        assertEquals(2, world.get());
        assertEquals(0, none.get());
        assertTrue(scheduler.matchesEnabledNodes(RenderPhase.WORLD_POST_HAND, worldExpected));

        worldEnabled.set(false);
        assertFalse(scheduler.matchesEnabledNodes(RenderPhase.WORLD_POST_HAND, worldExpected));
        assertEquals(4, world.get());
        assertEquals(0, none.get());
        assertTrue(scheduler.matchesEnabledNodes(RenderPhase.WORLD_POST_HAND, List.of()));
        assertFalse(scheduler.matchesEnabledNodes(RenderPhase.WORLD_POST_HAND, null));
        assertFalse(scheduler.matchesEnabledNodes(RenderPhase.WORLD_POST_HAND,
                scheduler.enabledNodes(RenderPhase.NONE)));
    }

    @Test
    void predicateFailurePropagatesLikeSnapshotRequests() {
        PassScheduler scheduler = new PassScheduler();
        scheduler.add(node(RenderPhase.NONE, "failing", () -> {
            throw new IllegalStateException("predicate failed");
        }));
        IllegalStateException frame = assertThrows(IllegalStateException.class,
                () -> scheduler.matchesEnabledFrame(List.of()));
        assertEquals("predicate failed", frame.getMessage());
        IllegalStateException phase = assertThrows(IllegalStateException.class,
                () -> scheduler.matchesEnabledNodes(RenderPhase.NONE, List.of()));
        assertEquals("predicate failed", phase.getMessage());
    }

    private static RenderPassNode node(RenderPhase phase, String label, java.util.function.BooleanSupplier enabled) {
        return new RenderPassNode(
                FrameGraphPassContract.sideEffect(phase, label), enabled, ignored -> { });
    }
}
