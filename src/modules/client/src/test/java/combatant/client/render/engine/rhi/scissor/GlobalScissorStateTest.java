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
    void resolvePassScissorYPreservesBottomLeftParityAcrossOpenGlAndVulkan() {
        // RenderPearl's mainRenderTarget uses bottom-up storage on both OpenGL and Vulkan.
        assertEquals(100, GlobalScissorState.resolvePassScissorY(100, 40, 720, false));
        assertEquals(100, GlobalScissorState.resolvePassScissorY(100, 40, 720, true));
        assertEquals(0, GlobalScissorState.resolvePassScissorY(0, 720, 720, true));
        assertEquals(680, GlobalScissorState.resolvePassScissorY(680, 40, 720, true));
    }
}
