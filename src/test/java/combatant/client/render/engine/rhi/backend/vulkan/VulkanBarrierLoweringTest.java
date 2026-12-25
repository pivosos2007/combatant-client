/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.backend.vulkan;

import combatant.client.render.engine.rhi.shader.RhiResourceBarrier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.vulkan.VK12.*;

class VulkanBarrierLoweringTest {
    @Test
    void stageAndTypedAccessMasksAreExact() {
        assertEquals(VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT, VulkanAdvancedShaderBackend.stageMask(RhiResourceBarrier.Stage.COMPUTE));
        assertEquals(VK_PIPELINE_STAGE_VERTEX_SHADER_BIT, VulkanAdvancedShaderBackend.stageMask(RhiResourceBarrier.Stage.VERTEX));
        assertEquals(VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT, VulkanAdvancedShaderBackend.stageMask(RhiResourceBarrier.Stage.FRAGMENT));
        assertEquals(VK_PIPELINE_STAGE_ALL_GRAPHICS_BIT, VulkanAdvancedShaderBackend.stageMask(RhiResourceBarrier.Stage.GRAPHICS));
        assertEquals(VK_PIPELINE_STAGE_DRAW_INDIRECT_BIT, VulkanAdvancedShaderBackend.stageMask(RhiResourceBarrier.Stage.INDIRECT));
        assertEquals(VK_PIPELINE_STAGE_TRANSFER_BIT, VulkanAdvancedShaderBackend.stageMask(RhiResourceBarrier.Stage.TRANSFER));
        assertEquals(VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VulkanAdvancedShaderBackend.stageMask(RhiResourceBarrier.Stage.ALL));

        RhiResourceBarrier.Stage stage = RhiResourceBarrier.Stage.COMPUTE;
        assertEquals(VK_ACCESS_INDIRECT_COMMAND_READ_BIT, access(stage, RhiResourceBarrier.Access.INDIRECT_READ));
        assertEquals(VK_ACCESS_VERTEX_ATTRIBUTE_READ_BIT, access(RhiResourceBarrier.Stage.VERTEX, RhiResourceBarrier.Access.VERTEX_READ));
        assertEquals(VK_ACCESS_INDEX_READ_BIT, access(RhiResourceBarrier.Stage.VERTEX, RhiResourceBarrier.Access.INDEX_READ));
        assertEquals(VK_ACCESS_UNIFORM_READ_BIT, access(stage, RhiResourceBarrier.Access.UNIFORM_READ));
        assertEquals(VK_ACCESS_SHADER_READ_BIT, access(stage, RhiResourceBarrier.Access.SAMPLED_READ));
        assertEquals(VK_ACCESS_SHADER_READ_BIT, access(stage, RhiResourceBarrier.Access.STORAGE_READ));
        assertEquals(VK_ACCESS_SHADER_WRITE_BIT, access(stage, RhiResourceBarrier.Access.STORAGE_WRITE));
        assertEquals(VK_ACCESS_SHADER_READ_BIT | VK_ACCESS_SHADER_WRITE_BIT,
                access(stage, RhiResourceBarrier.Access.STORAGE_READ_WRITE));
        assertEquals(VK_ACCESS_COLOR_ATTACHMENT_READ_BIT, access(stage, RhiResourceBarrier.Access.ATTACHMENT_READ));
        assertEquals(VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT, access(stage, RhiResourceBarrier.Access.ATTACHMENT_WRITE));
        assertEquals(VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_READ_BIT, access(stage, RhiResourceBarrier.Access.DEPTH_READ));
        assertEquals(VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT, access(stage, RhiResourceBarrier.Access.DEPTH_WRITE));
        assertEquals(VK_ACCESS_TRANSFER_READ_BIT, access(stage, RhiResourceBarrier.Access.TRANSFER_READ));
        assertEquals(VK_ACCESS_TRANSFER_WRITE_BIT, access(stage, RhiResourceBarrier.Access.TRANSFER_WRITE));
    }

    @Test
    void coarseAccessStillMapsByStageScope() {
        assertEquals(VK_ACCESS_SHADER_READ_BIT | VK_ACCESS_SHADER_WRITE_BIT,
                access(RhiResourceBarrier.Stage.COMPUTE, RhiResourceBarrier.Access.READ_WRITE));
        assertEquals(VK_ACCESS_MEMORY_READ_BIT | VK_ACCESS_MEMORY_WRITE_BIT,
                access(RhiResourceBarrier.Stage.ALL, RhiResourceBarrier.Access.READ_WRITE));
        assertEquals(VK_ACCESS_TRANSFER_READ_BIT | VK_ACCESS_TRANSFER_WRITE_BIT,
                access(RhiResourceBarrier.Stage.TRANSFER, RhiResourceBarrier.Access.READ_WRITE));
        assertEquals(VK_ACCESS_SHADER_READ_BIT | VK_ACCESS_COLOR_ATTACHMENT_READ_BIT
                        | VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_READ_BIT,
                access(RhiResourceBarrier.Stage.GRAPHICS, RhiResourceBarrier.Access.READ));
        assertEquals(VK_ACCESS_INDIRECT_COMMAND_READ_BIT,
                access(RhiResourceBarrier.Stage.INDIRECT, RhiResourceBarrier.Access.WRITE));
    }

    private static int access(RhiResourceBarrier.Stage stage, RhiResourceBarrier.Access access) {
        return VulkanAdvancedShaderBackend.accessMask(stage, access);
    }
}
