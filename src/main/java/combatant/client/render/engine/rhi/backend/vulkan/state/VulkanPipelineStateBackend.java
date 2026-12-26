/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend.vulkan.state;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import combatant.client.render.engine.rhi.state.PipelineStateBackend;

/**
 * Vulkan pipeline state bridge. Fixed Vulkan state is injected while pipelines are compiled.
 */
public final class VulkanPipelineStateBackend implements PipelineStateBackend {
    @Override
    public void applyPipelineState(RenderPipeline pipeline) {
    }

    @Override
    public void resetRenderPassState() {
    }
}
