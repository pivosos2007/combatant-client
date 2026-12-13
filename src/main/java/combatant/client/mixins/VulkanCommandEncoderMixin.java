/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.backend.api.RenderPassBackend;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.gen.Accessor;
import combatant.client.mixininterface.IVulkanCommandEncoderAccess;
import org.lwjgl.vulkan.VkRenderingInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import combatant.client.render.engine.rhi.backend.vulkan.msaa.VulkanMsaaResolveBridge;
import combatant.client.render.engine.rhi.backend.vulkan.util.VulkanRenderStateBridge;
import combatant.client.render.engine.rhi.backend.vulkan.util.VulkanUploadAlignment;

@Mixin(VulkanCommandEncoder.class)
public abstract class VulkanCommandEncoderMixin implements IVulkanCommandEncoderAccess {
    @Unique
    private boolean combatant$renderPassActive;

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
        return combatant$renderPassActive;
    }

    @Override
    @Accessor("currentSubmitIndex")
    public abstract long combatant$currentSubmitIndex();

    @Override
    @Accessor("completedSubmitIndex")
    public abstract long combatant$completedSubmitIndex();

    @Inject(method = "createRenderPass", at = @At("HEAD"))
    private void combatant$beginVulkanRenderPassState(RenderPassDescriptor descriptor, CallbackInfoReturnable<RenderPassBackend> cir) {
        VulkanMsaaResolveBridge.beginRenderPass();
        VulkanRenderStateBridge.beginRenderPass(descriptor);
    }

    @Inject(method = "createRenderPass", at = @At("RETURN"))
    private void combatant$markRenderPassActive(RenderPassDescriptor descriptor, CallbackInfoReturnable<RenderPassBackend> cir) {
        combatant$renderPassActive = cir.getReturnValue() != null;
    }


    @Inject(
            method = "createRenderPass",
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/vulkan/KHRDynamicRendering;vkCmdBeginRenderingKHR(Lorg/lwjgl/vulkan/VkCommandBuffer;Lorg/lwjgl/vulkan/VkRenderingInfo;)V", shift = At.Shift.BEFORE)
    )
    private void combatant$configureAttachments(RenderPassDescriptor descriptor,
                                                CallbackInfoReturnable<RenderPassBackend> cir,
                                                @Local VkRenderingInfo renderingInfo) {
        try {
            VulkanMsaaResolveBridge.configure(descriptor, renderingInfo);
        } catch (Throwable t) {
            boolean snapshotResolve = VulkanMsaaResolveBridge.snapshotActive();
            VulkanMsaaResolveBridge.abortRenderPass();
            if (!snapshotResolve) {
                VulkanRenderStateBridge.disableMsaaAfterFailure("dynamic rendering resolve configuration", t);
            }
            throw t instanceof RuntimeException runtime ? runtime
                    : new IllegalStateException("Failed to configure Vulkan MSAA resolve", t);
        }
    }


    @Inject(method = "submitRenderPass", at = @At("TAIL"))
    private void combatant$endVulkanRenderPassState(CallbackInfo ci) {
        combatant$renderPassActive = false;
        VulkanMsaaResolveBridge.finishRenderPass();
        VulkanRenderStateBridge.endRenderPass();
    }
}
