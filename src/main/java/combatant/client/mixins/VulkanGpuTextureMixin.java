/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import combatant.client.render.engine.rhi.shader.RhiTextureUsage;

import static org.lwjgl.vulkan.VK12.*;

@Mixin(VulkanGpuTexture.class)
public abstract class VulkanGpuTextureMixin {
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
}
