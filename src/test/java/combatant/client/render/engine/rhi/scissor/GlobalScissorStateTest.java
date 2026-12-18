/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.scissor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class GlobalScissorStateTest {
    @Test
    void resolvePassScissorYPreservesGlBottomLeftAndFlipsVulkanTopLeft() {
        // Bottom-left rect at y=100, height=40 inside a 720px-tall render area:
        // OpenGL keeps bottom-left y=100; Vulkan converts to top-left 720 - 100 - 40 = 580.
        assertEquals(100, GlobalScissorState.resolvePassScissorY(100, 40, 720, false));
        assertEquals(580, GlobalScissorState.resolvePassScissorY(100, 40, 720, true));

        // Full-height and top-edge cases.
        assertEquals(0, GlobalScissorState.resolvePassScissorY(0, 720, 720, true));
        assertEquals(0, GlobalScissorState.resolvePassScissorY(680, 40, 720, true));
        assertEquals(680, GlobalScissorState.resolvePassScissorY(0, 40, 720, true));
    }
}
