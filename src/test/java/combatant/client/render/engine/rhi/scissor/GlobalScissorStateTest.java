/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.scissor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class GlobalScissorStateTest {
    @Test
    void resolvePassScissorYPreservesBottomLeftParityAcrossOpenGlAndVulkan() {
        // RenderPearl's mainRenderTarget uses bottom-up storage on both OpenGL and Vulkan.
        assertEquals(100, GlobalScissorState.resolvePassScissorY(100, 40, 720, false));
        assertEquals(100, GlobalScissorState.resolvePassScissorY(100, 40, 720, true));
        assertEquals(0, GlobalScissorState.resolvePassScissorY(0, 720, 720, true));
        assertEquals(680, GlobalScissorState.resolvePassScissorY(680, 40, 720, true));
    }

    @Test
    void withRestoredStateRecoversAbandonedNestedClipAndSuspensionAfterFailure() {
        GlobalScissorState.resetForNewFrame();
        try {
            GlobalScissorState.push(10, 20, 100, 50);
            assertThrows(IllegalStateException.class, () -> GlobalScissorState.withRestoredState(() -> {
                GlobalScissorState.push(1, 2, 3, 4);
                GlobalScissorState.suspend();
                throw new IllegalStateException("abandoned callback");
            }));
            assertEquals(new GlobalScissorState.Snapshot(10, 20, 100, 50),
                    GlobalScissorState.snapshot());
        } finally {
            GlobalScissorState.resetForNewFrame();
        }
    }

    @Test
    void resetForNewFrameDiscardsAbandonedScopesAndMasks() {
        GlobalScissorState.resetForNewFrame();
        GlobalScissorState.push(10, 20, 100, 50);
        GlobalScissorState.push(1, 2, 30, 40);
        GlobalScissorState.suspend();
        assertNull(GlobalScissorState.snapshot());
        assertEquals(new GlobalScissorState.Snapshot(1, 2, 30, 40),
                GlobalScissorState.logicalSnapshot());
        GlobalScissorState.resetForNewFrame();
        assertFalse(GlobalScissorState.isSet());
        assertNull(GlobalScissorState.snapshot());
        assertNull(GlobalScissorState.logicalSnapshot());
        assertThrows(IllegalStateException.class, GlobalScissorState::pop);
        GlobalScissorState.push(5, 6, 7, 8);
        GlobalScissorState.pop();
        assertFalse(GlobalScissorState.isSet());
    }
}
