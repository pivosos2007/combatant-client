/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPass;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.gen.Accessor;
import combatant.client.mixininterface.IVulkanCommandEncoderAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import combatant.client.render.engine.rhi.backend.vulkan.util.VulkanUploadAlignment;

@Mixin(VulkanCommandEncoder.class)
public abstract class VulkanCommandEncoderMixin implements IVulkanCommandEncoderAccess {
    @Shadow
    private VulkanRenderPass currentRenderPass;

    @ModifyArg(
            method = "writeToTexture",
            at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanTransientMemory;uploadStaging(Ljava/nio/ByteBuffer;JI)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"),
            index = 1
    )
    private long combatant$alignTextureUpload(long alignment, @Local(argsOnly = true) GpuTexture destination) {
        return VulkanUploadAlignment.staging(destination.getFormat().blockSize());
    }

    @Override
    @Invoker("commandBuffer")
    public abstract VkCommandBuffer combatant$commandBuffer();

    @Override
    public boolean combatant$renderPassActive() {
        return currentRenderPass != null;
    }

    @Override
    @Accessor("currentSubmitIndex")
    public abstract long combatant$currentSubmitIndex();

    @Override
    @Accessor("completedSubmitIndex")
    public abstract long combatant$completedSubmitIndex();
}
