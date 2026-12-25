/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess.graph;

import combatant.client.render.engine.postprocess.PostProcessPass;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PostProcessGraphActiveTest {
    @Test
    void activeCheckRequiresMatchingPhaseSelectorAndOwnerState() {
        try (var graph = new PostProcessGraph()) {
            var post = new TestPass(PostProcessPass.Phase.POST_HAND, true, 0);
            var pre = new TestPass(PostProcessPass.Phase.PRE_HAND, true, 0);
            graph.add(post);
            graph.add(pre);

            assertTrue(graph.hasActivePass(PostProcessPass.Phase.POST_HAND, pass -> pass == post));
            assertFalse(graph.hasActivePass(PostProcessPass.Phase.POST_HAND, pass -> pass == pre));
            assertFalse(graph.hasActivePass(PostProcessPass.Phase.PRE_HAND, pass -> pass == post));
            assertFalse(graph.hasActivePass(PostProcessPass.Phase.POST_HAND, pass -> false));

            pre.active = false;
            assertFalse(graph.hasActivePass(PostProcessPass.Phase.PRE_HAND, pass -> pass == pre));
            post.active = false;
            assertFalse(graph.hasActivePass(PostProcessPass.Phase.POST_HAND, pass -> pass == post));
        }
    }

    @Test
    void selectorIsOnlyConsultedForTheRequestedPhase() {
        try (var graph = new PostProcessGraph()) {
            graph.add(new TestPass(PostProcessPass.Phase.PRE_HAND, true, 0));
            AtomicInteger calls = new AtomicInteger();
            assertFalse(graph.hasActivePass(PostProcessPass.Phase.POST_HAND, pass -> {
                calls.incrementAndGet();
                return true;
            }));
            assertEquals(0, calls.get());
            assertFalse(graph.hasActivePass(PostProcessPass.Phase.PRE_HAND, null));
        }
    }

    private static final class TestPass implements PostProcessPass {
        private final PostProcessPass.Phase phase;
        private final int priority;
        private boolean active;

        private TestPass(PostProcessPass.Phase phase, boolean active, int priority) {
            this.phase = phase;
            this.active = active;
            this.priority = priority;
        }

        @Override
        public boolean isActive() {
            return active;
        }

        @Override
        public Phase getPhase() {
            return phase;
        }

        @Override
        public int getPriority() {
            return priority;
        }
    }
}
