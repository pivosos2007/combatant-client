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

import combatant.client.render.helpers.ScissorFunction.ScissorRect;
import static org.junit.jupiter.api.Assertions.*;

final class ScissorReplayInheritanceTest {
    @BeforeEach
    @AfterEach
    void reset() {
        ScissorFunction.resetForNewFrame();
        GlobalScissorState.resetForNewFrame();
    }

    @Test
    void schedulerOwnedRectangleIsVisibleAndRestrictsFirstLocalChild() {
        // The scheduler installs this state through IGpuDevice, which delegates to GlobalScissorState.
        GlobalScissorState.push(40, 50, 100, 80);
        var captured = ScissorFunction.currentSnapshot();
        assertTrue(captured.active());
        assertArrayEquals(new int[]{40, 50, 100, 80}, captured.framebufferRect());
        assertSame(captured, ScissorFunction.currentSnapshot());
        assertEquals(new ScissorRect(40, 50, 100, 80),
                ScissorFunction.intersectParent(new ScissorRect(0, 0, 200, 200)));
        assertEquals(new ScissorRect(120, 100, 20, 30),
                ScissorFunction.intersectParent(new ScissorRect(120, 100, 50, 50)));
        assertTrue(ScissorFunction.intersectParent(new ScissorRect(0, 0, 10, 10)).isEmpty());
        ScissorFunction.pop(); // No local scope: must not remove the scheduler's rectangle.
        assertSame(captured, ScissorFunction.currentSnapshot());
        GlobalScissorState.pop();
        assertSame(UiScissorSnapshot.NONE, ScissorFunction.currentSnapshot());
    }

    @Test
    void offscreenSuspensionMasksGpuOnlyAndSupportsNestedScopes() {
        GlobalScissorState.push(7, 11, 90, 60);
        var captured = ScissorFunction.currentSnapshot();
        boolean outer = ScissorFunction.suspendAppliedGpuScissor();
        assertTrue(outer);
        try {
            assertNull(GlobalScissorState.snapshot());
            assertSame(captured, ScissorFunction.currentSnapshot());
            boolean inner = ScissorFunction.suspendAppliedGpuScissor();
            assertTrue(inner);
            try {
                assertNull(GlobalScissorState.snapshot());
            } finally {
                ScissorFunction.restoreAppliedGpuScissor(inner);
            }
            assertNull(GlobalScissorState.snapshot());
        } finally {
            ScissorFunction.restoreAppliedGpuScissor(outer);
        }
        assertEquals(new GlobalScissorState.Snapshot(7, 11, 90, 60), GlobalScissorState.snapshot());
        assertSame(captured, ScissorFunction.currentSnapshot());
        GlobalScissorState.replace(10, 20, 30, 40);
        var changed = ScissorFunction.currentSnapshot();
        assertNotEquals(captured.id(), changed.id());
        assertArrayEquals(new int[]{10, 20, 30, 40}, changed.framebufferRect());
        assertArrayEquals(new int[]{7, 11, 90, 60}, captured.framebufferRect());
        GlobalScissorState.pop();
        assertFalse(ScissorFunction.suspendAppliedGpuScissor());
    }
}
