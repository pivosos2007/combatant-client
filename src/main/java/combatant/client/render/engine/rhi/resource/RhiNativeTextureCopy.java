/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import combatant.client.mixininterface.IGlTextureAccess;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import combatant.client.mixininterface.IVulkanCommandEncoderAccess;
import combatant.client.util.logging.DebugLog;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkImageCopy;

import static org.lwjgl.vulkan.VK10.*;

/**
 * Records equal-format region copies into unpublished standalone storage on the active encoder.
 * Admission of bounds, usages, initialized source contents and lifetime belongs to the resident
 * texture owner. Failure can leave a partially recorded destination; no path waits for completion.
 */
final class RhiNativeTextureCopy {
    /** Copy-image operation or same-format framebuffer blit for a nonzero source base mip. */
    enum GlPath { COPY_IMAGE, FRAMEBUFFER }

    private RhiNativeTextureCopy() {}

    /**
     * Checks the underlying view range and the requested prefix without overflowing an end index.
     * @param base zero-based mip in the underlying source texture
     * @param viewLevels number of levels exposed by the view
     * @param textureLevels number of levels in the underlying texture
     * @param requestedLevels number of levels selected from the start of the view
     * @return whether both ranges are nonempty and fit
     */
    static boolean validRange(int base, int viewLevels, int textureLevels, int requestedLevels) {
        return base >= 0 && base < textureLevels && viewLevels > 0
                && viewLevels <= textureLevels - base && requestedLevels > 0 && requestedLevels <= viewLevels;
    }

    /**
     * Selects copy-image only when a core or extension capability and the entry point are present.
     * Selection does not establish format-specific copy success.
     */
    static GlPath glPath(boolean core43, boolean arbCopyImage, long copyImageAddress) {
        return (core43 || arbCopyImage) && copyImageAddress != 0L ? GlPath.COPY_IMAGE : GlPath.FRAMEBUFFER;
    }

    /**
     * Copies the selected source-view prefix to consecutive destination mips starting at zero.
     * A zero source base delegates to the frontend encoder; a nonzero base requires a native
     * cross-mip path. The source and destination have already been admitted and retained by
     * the caller. This method neither consumes a pin nor closes either texture.
     * @param encoder current encoder outside a render pass
     * @param source admitted source texture
     * @param destination fresh destination texture of the same format
     * @param sourceBase first underlying source mip
     * @param plan source-view-relative regions in texels
     * @throws IllegalStateException if recording state is invalid or native operation checks fail
     * @throws UnsupportedOperationException if no cross-mip path is available
     */
    static void copy(FrontendCommandEncoder encoder, GpuTexture source, GpuTexture destination,
                     int sourceBase, RhiTextureCopyPlan plan) {
        if (encoder.isInRenderPass()) throw new IllegalStateException("Resident copy inside render pass");
        if (sourceBase == 0) {
            for (int mip = 0; mip < plan.mipLevels(); mip++) {
                var region = plan.levels().get(mip);
                encoder.copyTextureToTexture(source, destination, mip, 0, 0, region.x(), region.y(),
                        region.width(), region.height());
            }
        } else if (source instanceof IGlTextureAccess glSource && destination instanceof IGlTextureAccess glDestination) {
            copyGl(glSource, glDestination, sourceBase, plan);
        } else if (source instanceof VulkanGpuTexture vkSource && destination instanceof VulkanGpuTexture vkDestination
                && encoder.backend() instanceof IVulkanCommandEncoderAccess access && !access.combatant$renderPassActive()) {
            copyVulkan(vkSource, vkDestination, access, sourceBase, plan);
        } else {
            throw new UnsupportedOperationException("Cross-mip texture copy is unavailable on the active backend");
        }
    }

    /**
     * Uses copy-image where available, otherwise a same-format framebuffer blit.
     * A driver error does not trigger a retry with a different path.
     */
    private static void copyGl(IGlTextureAccess source, IGlTextureAccess destination, int sourceBase, RhiTextureCopyPlan plan) {
        checkGlError("before cross-mip copy");
        var caps = GL.getCapabilities();
        if (glPath(caps.OpenGL43, caps.GL_ARB_copy_image, caps.glCopyImageSubData) == GlPath.COPY_IMAGE) {
            for (int mip = 0; mip < plan.mipLevels(); mip++) {
                var r = plan.levels().get(mip);
                GL43C.glCopyImageSubData(source.combatant$glTextureId(), GL11C.GL_TEXTURE_2D, sourceBase + mip, r.x(), r.y(), 0,
                        destination.combatant$glTextureId(), GL11C.GL_TEXTURE_2D, mip, 0, 0, 0, r.width(), r.height(), 1);
            }
        } else {
            DebugLog.warnOnce("rhi.resident.copy-image.fbo",
                    "[RHI] GL copy-image unavailable; using same-format framebuffer blit for cross-mip copy");
            copyGlFramebuffer(source, destination, sourceBase, plan);
        }
        checkGlError("after cross-mip copy");
    }

    /**
     * Copies each region without scaling through temporary read/draw framebuffer names.
     * Actual framebuffer bindings and the affected scissor enable are restored on exit under
     * normal native calls. No callback may interleave; this is not a general GL state scope.
     * If cleanup itself throws, subsequent cleanup operations are not guaranteed to execute.
     */
    private static void copyGlFramebuffer(IGlTextureAccess source, IGlTextureAccess destination,
                                          int sourceBase, RhiTextureCopyPlan plan) {
        int oldRead = GL11C.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING);
        int oldDraw = GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
        // Blits use scissor index zero. Preserve other viewport indices on array-capable contexts.
        var caps = GL.getCapabilities();
        boolean indexed = caps.OpenGL41 || caps.GL_ARB_viewport_array;
        boolean scissor = indexed ? GL30C.glIsEnabledi(GL11C.GL_SCISSOR_TEST, 0)
                : GL11C.glIsEnabled(GL11C.GL_SCISSOR_TEST);
        int read = 0, draw = 0;
        try {
            read = GL30C.glGenFramebuffers();
            draw = GL30C.glGenFramebuffers();
            if (read == 0 || draw == 0) throw new IllegalStateException("Cross-mip copy framebuffer allocation failed");
            GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, read);
            GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, draw);
            GL11C.glReadBuffer(GL30C.GL_COLOR_ATTACHMENT0);
            GL11C.glDrawBuffer(GL30C.GL_COLOR_ATTACHMENT0);
            if (scissor) setScissor(indexed, false);
            for (int mip = 0; mip < plan.mipLevels(); mip++) {
                var r = plan.levels().get(mip);
                GL30C.glFramebufferTexture2D(GL30C.GL_READ_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT0,
                        GL11C.GL_TEXTURE_2D, source.combatant$glTextureId(), sourceBase + mip);
                GL30C.glFramebufferTexture2D(GL30C.GL_DRAW_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT0,
                        GL11C.GL_TEXTURE_2D, destination.combatant$glTextureId(), mip);
                if (GL30C.glCheckFramebufferStatus(GL30C.GL_READ_FRAMEBUFFER) != GL30C.GL_FRAMEBUFFER_COMPLETE
                        || GL30C.glCheckFramebufferStatus(GL30C.GL_DRAW_FRAMEBUFFER) != GL30C.GL_FRAMEBUFFER_COMPLETE)
                    throw new IllegalStateException("Incomplete cross-mip copy framebuffer at level " + mip);
                GL30C.glBlitFramebuffer(r.x(), r.y(), r.x() + r.width(), r.y() + r.height(),
                        0, 0, r.width(), r.height(), GL11C.GL_COLOR_BUFFER_BIT, GL11C.GL_NEAREST);
            }
        } finally {
            // Restore actual state without changing RenderPearl's cached state; no callback may interleave.
            GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, oldRead);
            GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, oldDraw);
            if (scissor) setScissor(indexed, true);
            if (read != 0) GL30C.glDeleteFramebuffers(read);
            if (draw != 0) GL30C.glDeleteFramebuffers(draw);
        }
    }

    /** Changes scissor index zero on indexed contexts, otherwise the nonindexed enable. */
    private static void setScissor(boolean indexed, boolean enabled) {
        if (indexed) {
            if (enabled) GL30C.glEnablei(GL11C.GL_SCISSOR_TEST, 0);
            else GL30C.glDisablei(GL11C.GL_SCISSOR_TEST, 0);
        } else {
            if (enabled) GL11C.glEnable(GL11C.GL_SCISSOR_TEST);
            else GL11C.glDisable(GL11C.GL_SCISSOR_TEST);
        }
    }

    /** Consumes one GL error and rejects the operation if it is nonzero. */
    private static void checkGlError(String operation) {
        int error = GL11C.glGetError();
        if (error != GL11C.GL_NO_ERROR) throw new IllegalStateException("OpenGL error " + error + " " + operation);
    }

    /**
     * Records one color-copy region per mip for array layer zero, using GENERAL for both images.
     * The existing encoder barrier surrounds the copy; ordering assumes the current RenderPearl
     * layout and submission contract. This method does not handle queue-family transfers.
     */
    private static void copyVulkan(VulkanGpuTexture source, VulkanGpuTexture destination,
                                   IVulkanCommandEncoderAccess access, int sourceBase, RhiTextureCopyPlan plan) {
        var commands = access.combatant$commandBuffer();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var copy = VkImageCopy.calloc(plan.mipLevels(), stack);
            for (int mip = 0; mip < plan.mipLevels(); mip++) {
                var region = plan.levels().get(mip);
                var r = copy.get(mip);
                r.srcSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).mipLevel(sourceBase + mip)
                        .baseArrayLayer(0).layerCount(1);
                r.dstSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).mipLevel(mip)
                        .baseArrayLayer(0).layerCount(1);
                r.srcOffset().set(region.x(), region.y(), 0);
                r.dstOffset().set(0, 0, 0);
                r.extent().set(region.width(), region.height(), 1);
            }
            // RenderPearl keeps both images in GENERAL; use its existing barrier on this encoder.
            VulkanCommandEncoder.memoryBarrier(commands, stack);
            vkCmdCopyImage(commands, source.vkImage(), VK_IMAGE_LAYOUT_GENERAL,
                    destination.vkImage(), VK_IMAGE_LAYOUT_GENERAL, copy);
            VulkanCommandEncoder.memoryBarrier(commands, stack);
        }
    }
}
