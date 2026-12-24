/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.mixins;

import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPipeline;
import combatant.client.render.engine.rhi.backend.vulkan.util.VulkanPipelineVariants;
import combatant.client.render.engine.rhi.backend.vulkan.util.VulkanRenderStateBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(VulkanRenderPipeline.class)
public abstract class VulkanRenderPipelineMixin {
    @Inject(method = "compile", at = @At("RETURN"))
    private static void combatant$rememberOriginalCreateInfo(VulkanDevice device,
                                                             CompiledRenderPipeline.CreateInfo createInfo,
                                                             CallbackInfoReturnable<VulkanRenderPipeline> cir) {
        VulkanPipelineVariants.registerBase(cir.getReturnValue(), createInfo);
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void combatant$closeVariants(CallbackInfo ci) {
        VulkanPipelineVariants.release((VulkanRenderPipeline) (Object) this);
    }

    @ModifyArg(method = "compile", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/vulkan/VkPipelineMultisampleStateCreateInfo;rasterizationSamples(I)Lorg/lwjgl/vulkan/VkPipelineMultisampleStateCreateInfo;"))
    private static int combatant$renderPassSamples(int original) {
        return VulkanPipelineVariants.compilingVariant()
                ? VulkanRenderStateBridge.currentVkSampleCount() : original;
    }

}
