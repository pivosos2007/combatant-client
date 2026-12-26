/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPipeline;
import combatant.client.render.engine.rhi.backend.vulkan.VulkanShaderCache;
import org.lwjgl.vulkan.VkAllocationCallbacks;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkGraphicsPipelineCreateInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.nio.LongBuffer;

@Mixin(value = VulkanRenderPipeline.class, remap = false)
public abstract class VulkanRenderPipelineMixin {
    @WrapOperation(
            method = "compile",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/lwjgl/vulkan/VK12;vkCreateGraphicsPipelines(Lorg/lwjgl/vulkan/VkDevice;JLorg/lwjgl/vulkan/VkGraphicsPipelineCreateInfo$Buffer;Lorg/lwjgl/vulkan/VkAllocationCallbacks;Ljava/nio/LongBuffer;)I"
            ),
            require = 1,
            allow = 1,
            remap = false
    )
    private static int combatant$usePersistentPipelineCache(VkDevice device,
                                                             long ignoredCache,
                                                             VkGraphicsPipelineCreateInfo.Buffer createInfos,
                                                             VkAllocationCallbacks allocator,
                                                             LongBuffer pipelines,
                                                             Operation<Integer> original,
                                                             @Local(argsOnly = true) VulkanDevice owner) {
        long cache = VulkanShaderCache.pipelineCache(owner);
        if (cache == 0L) return original.call(device, ignoredCache, createInfos, allocator, pipelines);
        synchronized (VulkanShaderCache.lock(owner)) {
            return original.call(device, cache, createInfos, allocator, pipelines);
        }
    }
}
