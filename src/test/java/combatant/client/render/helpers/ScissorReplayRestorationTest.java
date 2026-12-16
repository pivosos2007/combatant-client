/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.helpers;

import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class ScissorReplayRestorationTest {
    @BeforeEach
    @AfterEach
    void reset() {
        ScissorFunction.resetForNewFrame();
        GlobalScissorState.resetForNewFrame();
    }

    @Test
    void failedCallbackRestoresSchedulerRectAndAncestorsEvenAfterUnbalancedMasks() {
        GlobalScissorState.push(0, 0, 200, 200);
        GlobalScissorState.push(10, 20, 100, 80);
        var parent = ScissorFunction.currentSnapshot();
        var failure = new IllegalStateException("callback failed");
        assertSame(failure, assertThrows(IllegalStateException.class, () ->
                ScissorFunction.withReplayScope(() -> {
                    assertArrayEquals(parent.framebufferRect(), ScissorFunction.currentFramebufferScissor());
                    ScissorFunction.pop(); // Borrowed parent is not a local push.
                    GlobalScissorState.pop(); // Simulate a misbehaving raw RHI consumer.
                    GlobalScissorState.replace(1, 2, 3, 4);
                    for (int i = 0; i < 32; i++) GlobalScissorState.push(i, i, 5, 6);
                    assertTrue(ScissorFunction.suspendAppliedGpuScissor());
                    assertTrue(ScissorFunction.suspendAppliedGpuScissor());
                    throw failure;
                })));
        assertSame(parent, ScissorFunction.currentSnapshot());
        assertEquals(new GlobalScissorState.Snapshot(10, 20, 100, 80), GlobalScissorState.snapshot());
        GlobalScissorState.pop(); // scheduler cleanup must pop its own scope
        assertEquals(new GlobalScissorState.Snapshot(0, 0, 200, 200), GlobalScissorState.snapshot());
        GlobalScissorState.pop();
        assertSame(UiScissorSnapshot.NONE, ScissorFunction.currentSnapshot());
    }

    @Test
    void nestedReplayPreservesOuterMaskAndClearsUnbalancedSuccessfulCallback() {
        GlobalScissorState.push(4, 5, 60, 70);
        var parent = ScissorFunction.currentSnapshot();
        ScissorFunction.withReplayScope(() -> {
            assertTrue(ScissorFunction.suspendAppliedGpuScissor());
            ScissorFunction.withReplayScope(() -> {
                GlobalScissorState.resume();
                GlobalScissorState.push(7, 8, 9, 10);
            });
            assertNull(GlobalScissorState.snapshot());
            assertEquals(new GlobalScissorState.Snapshot(4, 5, 60, 70), GlobalScissorState.logicalSnapshot());
            // Deliberately leave the outer mask active.
        });
        assertSame(parent, ScissorFunction.currentSnapshot());
        assertEquals(new GlobalScissorState.Snapshot(4, 5, 60, 70), GlobalScissorState.snapshot());
        GlobalScissorState.pop();
    }

    @Test
    void initiallyUnclippedCallbackCannotLeakRectangleOrMask() {
        ScissorFunction.withReplayScope(() -> {
            GlobalScissorState.push(1, 2, 3, 4);
            assertTrue(ScissorFunction.suspendAppliedGpuScissor());
        });
        assertFalse(GlobalScissorState.isSet());
        assertNull(GlobalScissorState.logicalSnapshot());
        assertSame(UiScissorSnapshot.NONE, ScissorFunction.currentSnapshot());
        assertThrows(IllegalStateException.class, GlobalScissorState::resume);
    }
}
