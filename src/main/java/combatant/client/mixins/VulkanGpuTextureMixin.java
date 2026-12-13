/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import combatant.client.mixininterface.IMsaaTexture;
import combatant.client.render.engine.rhi.backend.vulkan.util.VulkanRenderStateBridge;
import combatant.client.render.engine.rhi.shader.RhiTextureUsage;

import static org.lwjgl.vulkan.VK12.*;

@Mixin(VulkanGpuTexture.class)
public abstract class VulkanGpuTextureMixin implements IMsaaTexture {
    @Unique
    private int combatant$samples = 1;

    /**
     * Preserve Combatant's explicit storage-image usage in RenderPearl texture creation.
     */
    @Redirect(
            method = "<init>",
            at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanConst;textureUsageToVk(ILcom/mojang/renderpearl/api/GpuFormat;)I")
    )
    private int combatant$storageImageUsage(int usage, GpuFormat format) {
        int vkUsage = com.mojang.renderpearl.backend.vulkan.VulkanConst.textureUsageToVk(usage, format);
        if ((usage & RhiTextureUsage.STORAGE_IMAGE) != 0) {
            vkUsage |= VK_IMAGE_USAGE_STORAGE_BIT;
        }
        return vkUsage;
    }

    @ModifyArg(
            method = "<init>",
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/vulkan/VkImageCreateInfo;samples(I)Lorg/lwjgl/vulkan/VkImageCreateInfo;"),
            index = 0
    )
    private int combatant$useRequestedMsaaSamples(int original) {
        return VulkanRenderStateBridge.requestedTextureSamples();
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void combatant$rememberSamples(VulkanDevice device,
                                           int usage,
                                           String label,
                                           GpuFormat format,
                                           int width,
                                           int height,
                                           int depthOrLayers,
                                           int mipLevels,
                                           CallbackInfo ci) {
        combatant$samples = VulkanRenderStateBridge.requestedTextureSamples();
    }

    @Override
    public void combatant$setSamples(int samples) {
        combatant$samples = VulkanRenderStateBridge.normalizeSamples(samples);
    }

    @Override
    public int combatant$getSamples() {
        return combatant$samples;
    }

    @Override
    public boolean combatant$isMsaa() {
        return combatant$samples > 1;
    }

    @Override
    public int combatant$getGlId() {
        return 0;
    }
}
