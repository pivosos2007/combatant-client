/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.mojang.renderpearl.backend.api.BackendRenderPipeline;
import combatant.client.render.engine.rhi.backend.vulkan.util.VulkanPipelineVariants;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(VulkanRenderPass.class)
public abstract class VulkanRenderPassMixin {
    @ModifyVariable(method = "setPipeline", at = @At("HEAD"), argsOnly = true)
    private BackendRenderPipeline combatant$selectVariant(BackendRenderPipeline pipeline) {
        return VulkanPipelineVariants.select(pipeline);
    }

}
