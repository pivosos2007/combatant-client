/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess.graph;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class PostProcessGraphFastPathTest {
    @Test
    void inactiveGraphReturnsFalseWithoutCopyingAndSupportsDuplicateRemoval() {
        PostProcessGraph graph = new PostProcessGraph();
        AtomicInteger copies = new AtomicInteger();
        PostProcessGraph.GraphCopy copy = new PostProcessGraph.GraphCopy() {
            @Override
            public void copy(GpuTextureView src, GpuTextureView dst) {
                copies.incrementAndGet();
            }

            @Override
            public void copyRegion(GpuTextureView src, GpuTextureView dst, NativeDrawScissor region) {
                copies.incrementAndGet();
            }
        };
        assertFalse(graph.execute(PostProcessPass.Phase.PRE_HAND, 0.5f, null, copy));
        assertEquals(0, copies.get());

        PostProcessPass inactive = new StubPass(10, PostProcessPass.Phase.PRE_HAND, false);
        assertTrue(graph.add(inactive));
        assertFalse(graph.add(inactive));
        assertFalse(graph.execute(PostProcessPass.Phase.PRE_HAND, 0.5f, null, copy));
        assertFalse(graph.execute(PostProcessPass.Phase.POST_HAND, 0.5f, null, copy));
        assertEquals(0, copies.get());

        assertTrue(graph.remove(inactive));
        assertFalse(graph.remove(inactive));
        graph.close();
    }

    @Test
    void selectorFilteringRunsOnlyMatchingPassesAndHandlesNestedExecution() {
        PostProcessGraph graph = new PostProcessGraph();
        AtomicInteger calls = new AtomicInteger();
        PostProcessGraph.GraphCopy noCopy = new PostProcessGraph.GraphCopy() {
            @Override
            public void copy(GpuTextureView src, GpuTextureView dst) {
            }

            @Override
            public void copyRegion(GpuTextureView src, GpuTextureView dst, NativeDrawScissor region) {
            }
        };
        PostProcessPass reentrant = new StubPass(0, PostProcessPass.Phase.PRE_HAND, false) {
            @Override
            public boolean isActive() {
                calls.incrementAndGet();
                // Trigger nested inactive execute while outer execute holds activeScratch.
                assertFalse(graph.execute(PostProcessPass.Phase.POST_HAND, 0f, null, noCopy));
                return false;
            }
        };
        assertTrue(graph.add(reentrant));
        assertFalse(graph.execute(PostProcessPass.Phase.PRE_HAND, 0f, null, noCopy));
        assertEquals(1, calls.get());
        graph.close();
    }

    private static class StubPass implements PostProcessPass {
        private final int priority;
        private final Phase phase;
        private final boolean active;

        private StubPass(int priority, Phase phase, boolean active) {
            this.priority = priority;
            this.phase = phase;
            this.active = active;
        }

        @Override
        public boolean isActive() {
            return active;
        }

        @Override
        public int getPriority() {
            return priority;
        }

        @Override
        public Phase getPhase() {
            return phase;
        }
    }
}
