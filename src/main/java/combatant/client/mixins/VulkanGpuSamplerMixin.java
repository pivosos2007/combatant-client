/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.mojang.renderpearl.backend.vulkan.VulkanGpuSampler;
import combatant.client.render.engine.rhi.resource.RhiSamplerBackend;
import combatant.client.render.engine.rhi.resource.RhiCustomBorderBudget;
import org.lwjgl.vulkan.VkSamplerCreateInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(VulkanGpuSampler.class)
public abstract class VulkanGpuSamplerMixin {
    @Unique private RhiCustomBorderBudget combatant$customBorderBudget;

    // RenderPearl 26.3 couples mip interpolation to maxLod > 0.25 and floors maxLod
    // to 0.25. Its constructor also omits W addressing, LOD bias/minimum, border color
    // depth comparison, cubic min/mag filters, mirror clamp and reduction mode. The RHI-owned scope supplies
    // the missing native fields and optional reduction/custom-color pNext before vkCreateSampler;
    // vanilla sampler creation retains Mojang's original parameters.
    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target =
            "Lorg/lwjgl/vulkan/VK12;vkCreateSampler(Lorg/lwjgl/vulkan/VkDevice;Lorg/lwjgl/vulkan/VkSamplerCreateInfo;Lorg/lwjgl/vulkan/VkAllocationCallbacks;Ljava/nio/LongBuffer;)I",
            remap = false), index = 1, require = 1)
    private VkSamplerCreateInfo combatant$configureNativeSampler(VkSamplerCreateInfo info) {
        return RhiSamplerBackend.configureVulkanCreation(info);
    }

    // close() in RenderPearl only enqueues destruction; returning the custom-border slot there
    // could exceed maxCustomBorderColorSamplers while the previous VkSampler is still alive.
    // Transfer the reservation after successful construction and release only after vkDestroySampler.
    @Inject(method = "<init>", at = @At("RETURN"), require = 1)
    private void combatant$ownCustomBorderReservation(CallbackInfo ci) {
        combatant$customBorderBudget = RhiSamplerBackend.claimVulkanCustomBorderBudget();
    }

    @Inject(method = "destroy()V", at = @At("RETURN"), require = 1)
    private void combatant$releaseCustomBorderReservation(CallbackInfo ci) {
        var budget = combatant$customBorderBudget;
        if (budget != null) {
            combatant$customBorderBudget = null;
            budget.release();
        }
    }
}
