/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess.graph;

import combatant.client.render.engine.postprocess.PostProcessPass;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

final class PostProcessGraphScratchTest {
    @Test
    void activePassScratchIsReusedAndClearedBetweenExecutions() {
        var scratch = new PostProcessGraph.ExecutionScratch();
        var first = new TestPass(PostProcessPass.Phase.PRE_HAND, true);
        var inactive = new TestPass(PostProcessPass.Phase.PRE_HAND, false);
        var otherPhase = new TestPass(PostProcessPass.Phase.POST_HAND, true);
        var second = new TestPass(PostProcessPass.Phase.PRE_HAND, true);
        AtomicInteger selectorCalls = new AtomicInteger();

        var active = scratch.activePasses;
        PostProcessGraph.collectActivePasses(
                List.of(first, inactive, otherPhase, second),
                PostProcessPass.Phase.PRE_HAND,
                pass -> {
                    selectorCalls.incrementAndGet();
                    return true;
                },
                active
        );

        assertEquals(List.of(first, second), active);
        assertEquals(3, selectorCalls.get(), "selector must not run for other phases");
        assertSame(active, scratch.activePasses);

        PostProcessGraph.collectActivePasses(
                List.of(otherPhase),
                PostProcessPass.Phase.POST_HAND,
                pass -> true,
                active
        );
        assertEquals(List.of(otherPhase), active);
        assertSame(active, scratch.activePasses);
    }

    @Test
    void storageOutputScratchGrowsOnlyWhenCapacityIsExceeded() {
        var scratch = new PostProcessGraph.ExecutionScratch();
        boolean[] initial = scratch.storageOutputs(3);
        assertSame(initial, scratch.storageOutputs(8));
        initial[2] = true;
        assertSame(initial, scratch.storageOutputs(5));
        assertEquals(true, initial[2]);

        boolean[] grown = scratch.storageOutputs(20);
        assertEquals(true, grown.length >= 20);
        assertSame(grown, scratch.storageOutputs(4));
        assertEquals(false, grown[2]);
    }

    private static final class TestPass implements PostProcessPass {
        private final PostProcessPass.Phase phase;
        private final boolean active;

        private TestPass(PostProcessPass.Phase phase, boolean active) {
            this.phase = phase;
            this.active = active;
        }

        @Override
        public boolean isActive() {
            return active;
        }

        @Override
        public Phase getPhase() {
            return phase;
        }
    }
}
