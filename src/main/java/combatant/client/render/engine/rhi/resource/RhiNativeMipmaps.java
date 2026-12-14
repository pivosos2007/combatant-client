/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.opengl.GlConst;
import com.mojang.renderpearl.backend.opengl.GlTexture;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanConst;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import combatant.client.mixininterface.IGlBackendInfo;
import combatant.client.mixininterface.IVulkanBackendInfo;
import combatant.client.mixininterface.IVulkanCommandEncoderAccess;
import combatant.client.mixins.accessors.FrontendGpuDeviceAccessor;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL42C;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.opengl.GL45C;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkFormatProperties;
import org.lwjgl.vulkan.VkImageBlit;
import org.lwjgl.vulkan.VkImageFormatProperties;

import static org.lwjgl.vulkan.VK10.*;

/** Native allocation admission and mip generation for standalone sampled color images. */
final class RhiNativeMipmaps {
    enum Path { NONE, GL_DSA, GL_BOUND, VULKAN_BLIT }

    record Plan(Path path, int levels, SamplerCache.MipChain chain) {}

    private RhiNativeMipmaps() {}

    static final int RESIDENT_USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC
            | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT;

    /** Formats with common floating-point sampler semantics and core desktop GL color renderability. */
    static boolean residentFormat(GpuFormat format) {
        return switch (format) {
            case R8_UNORM, RG8_UNORM, RGBA8_UNORM, R16_UNORM, RG16_UNORM, RGBA16_UNORM,
                    R16_FLOAT, RG16_FLOAT, RGBA16_FLOAT, R32_FLOAT, RG32_FLOAT, RGBA32_FLOAT,
                    RGB10A2_UNORM -> true;
            default -> false;
        };
    }

    static Plan prepare(GpuDevice device, GpuFormat format, int width, int height, int preparedLevels,
                        boolean generate, RhiSamplerFallback.Policy policy) {
        if (!residentFormat(format)) throw new IllegalArgumentException("Unsupported resident color format: " + format);
        if (!(device instanceof FrontendGpuDeviceAccessor accessor))
            throw new IllegalStateException("RenderPearl backend accessor is unavailable");
        var backend = accessor.combatant$getBackend();
        boolean needsGeneration = generate && Math.max(width, height) > 1;
        Path path = Path.NONE;
        int maxLevels = Integer.MAX_VALUE;
        if (backend instanceof IGlBackendInfo gl) {
            var caps = GL.getCapabilities();
            boolean query = (caps.OpenGL43 || caps.GL_ARB_internalformat_query2) && caps.glGetInternalformativ != 0L;
            int internal = GlConst.toGlInternalId(format);
            // RenderPearl copies through color FBOs even for textures used only as sampled assets.
            if (query && (GL42C.glGetInternalformati(GL11C.GL_TEXTURE_2D, internal,
                    GL43C.GL_INTERNALFORMAT_SUPPORTED) != GL11C.GL_TRUE
                    || !glOperationSupported(GL42C.glGetInternalformati(GL11C.GL_TEXTURE_2D, internal,
                    GL43C.GL_FRAMEBUFFER_RENDERABLE))))
                throw new UnsupportedOperationException("OpenGL resident format is not framebuffer-renderable: " + format);
            boolean mipSupport = needsGeneration && (!query || glOperationSupported(GL42C.glGetInternalformati(
                    GL11C.GL_TEXTURE_2D, internal, GL43C.GL_MANUAL_GENERATE_MIPMAP)));
            if (mipSupport) {
                if (gl.combatant$nativeDirectStateAccess() && caps.glGenerateTextureMipmap != 0L) path = Path.GL_DSA;
                else if (caps.glGenerateMipmap != 0L) path = Path.GL_BOUND;
            }
        } else if (backend instanceof IVulkanBackendInfo vk) {
            if (vk.combatant$physicalDevice() == null) throw new IllegalStateException("Missing Vulkan physical device");
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var physical = vk.combatant$physicalDevice().vkPhysicalDevice();
                int nativeFormat = VulkanConst.toVk(format);
                var properties = VkFormatProperties.calloc(stack);
                vkGetPhysicalDeviceFormatProperties(physical, nativeFormat, properties);
                int features = properties.optimalTilingFeatures();
                if (!supportsVulkanResidency(features))
                    throw new UnsupportedOperationException("Vulkan resident format cannot be sampled and attached: " + format);
                var image = VkImageFormatProperties.calloc(stack);
                int result = vkGetPhysicalDeviceImageFormatProperties(physical, nativeFormat, VK_IMAGE_TYPE_2D,
                        VK_IMAGE_TILING_OPTIMAL, VulkanConst.textureUsageToVk(RESIDENT_USAGE, format), 0, image);
                if (result == VK_ERROR_FORMAT_NOT_SUPPORTED)
                    throw new UnsupportedOperationException("Vulkan resident image usage is unsupported: " + format);
                if (result != VK_SUCCESS) throw new IllegalStateException("Vulkan resident image query failed: " + result);
                if (width > image.maxExtent().width() || height > image.maxExtent().height()
                        || image.maxExtent().depth() < 1 || image.maxArrayLayers() < 1
                        || (image.sampleCounts() & VK_SAMPLE_COUNT_1_BIT) == 0 || image.maxMipLevels() < 1)
                    throw new UnsupportedOperationException("Vulkan resident image extent or sample count is unsupported: " + format);
                maxLevels = image.maxMipLevels();
                if (needsGeneration && supportsVulkanBlit(features)) path = Path.VULKAN_BLIT;
            }
        } else {
            throw new UnsupportedOperationException("Unknown native mip backend: " + backend.getClass().getName());
        }
        return selectResident(width, height, preparedLevels, generate, path, maxLevels, policy);
    }

    static Plan selectResident(int width, int height, int preparedLevels, boolean generate,
                               Path path, int maxLevels, RhiSamplerFallback.Policy policy) {
        if (maxLevels < 1 || preparedLevels < 1 || width < 1 || height < 1)
            throw new IllegalArgumentException("Invalid resident image limits");
        if (!generate) {
            if (preparedLevels > maxLevels)
                throw new UnsupportedOperationException("Prepared resident mip range exceeds device image limit");
            return new Plan(Path.NONE, preparedLevels, SamplerCache.MipChain.COMPLETE);
        }
        if (preparedLevels != 1) throw new IllegalArgumentException("Generated residency requires only level zero");
        int fullLevels = Integer.SIZE - Integer.numberOfLeadingZeros(Math.max(width, height));
        return select(width, height, fullLevels <= maxLevels ? path : Path.NONE, policy);
    }

    static boolean glOperationSupported(int support) {
        return support == GL43C.GL_FULL_SUPPORT || support == GL43C.GL_CAVEAT_SUPPORT;
    }

    static boolean supportsVulkanResidency(int features) {
        int required = VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT | VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BIT;
        return (features & required) == required;
    }

    static Plan select(int width, int height, Path supported,
                       RhiSamplerFallback.Policy policy) {
        if (width < 1 || height < 1) throw new IllegalArgumentException("Invalid mip extent");
        int levels = Integer.SIZE - Integer.numberOfLeadingZeros(Math.max(width, height));
        if (levels == 1)
            return new Plan(Path.NONE, 1, SamplerCache.MipChain.COMPLETE);
        if (supported != Path.NONE)
            return new Plan(supported, levels, SamplerCache.MipChain.COMPLETE);
        if (!policy.allowed().contains(RhiSamplerFallback.Reason.UNINITIALIZED_MIPS))
            throw new UnsupportedOperationException("Native mip generation is unavailable for the resident format or extent on the active backend");
        return new Plan(Path.NONE, 1, SamplerCache.MipChain.BASE_LEVEL_ONLY);
    }

    static boolean supportsVulkanBlit(int features) {
        int required = VK_FORMAT_FEATURE_BLIT_SRC_BIT | VK_FORMAT_FEATURE_BLIT_DST_BIT
                | VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_LINEAR_BIT;
        return (features & required) == required;
    }

    /** The caller owns a fresh standalone image, has populated level zero, and cannot publish it yet. */
    static void generate(GpuDevice device, GpuTexture texture, Plan plan) {
        RenderSystem.assertOnRenderThread();
        if (plan.path() == Path.NONE) return;
        if (device != RenderSystem.getDevice() || texture.isClosed()
                || !residentFormat(texture.getFormat()) || texture.getDepthOrLayers() != 1
                || texture.getMipLevels() != plan.levels())
            throw new IllegalStateException("Mip generation residency changed");
        if (!(device.createCommandEncoder() instanceof FrontendCommandEncoder encoder) || encoder.isInRenderPass())
            throw new IllegalStateException("Native mip generation requires the current encoder outside a render pass");
        switch (plan.path()) {
            case GL_DSA, GL_BOUND -> {
                if (!(texture instanceof GlTexture gl)) throw new IllegalStateException("Expected OpenGL texture");
                generateGl(gl, plan.path());
            }
            case VULKAN_BLIT -> {
                if (!(texture instanceof VulkanGpuTexture vk)
                        || !(encoder.backend() instanceof IVulkanCommandEncoderAccess access)
                        || access.combatant$renderPassActive())
                    throw new IllegalStateException("Expected Vulkan texture and idle render-pass state");
                generateVulkan(vk, access, plan.levels());
            }
            case NONE -> throw new AssertionError("No native mip generation required");
        }
    }

    private static void generateGl(GlTexture texture, Path path) {
        checkGlError("before mip generation");
        if (path == Path.GL_DSA) {
            GL45C.glGenerateTextureMipmap(texture.glId());
        } else {
            // Preserve the actual active-unit binding without altering RenderPearl's cached binding.
            // No game rendering or callback may interleave this temporary native binding.
            int previous = GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D);
            try {
                GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, texture.glId());
                GL30C.glGenerateMipmap(GL11C.GL_TEXTURE_2D);
            } finally {
                GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, previous);
            }
        }
        checkGlError("after mip generation");
    }

    private static void checkGlError(String operation) {
        int error = GL11C.glGetError();
        if (error != GL11C.GL_NO_ERROR)
            throw new IllegalStateException("OpenGL error " + error + " " + operation);
    }

    private static void generateVulkan(VulkanGpuTexture texture, IVulkanCommandEncoderAccess access, int levels) {
        var commands = access.combatant$commandBuffer();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var blit = VkImageBlit.calloc(1, stack);
            blit.srcSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).baseArrayLayer(0).layerCount(1);
            blit.dstSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).baseArrayLayer(0).layerCount(1);
            // RenderPearl initializes all image levels in GENERAL. Keep that layout and use its
            // existing ALL_COMMANDS memory barrier between writes and subsequent reads of each level.
            VulkanCommandEncoder.memoryBarrier(commands, stack);
            for (int level = 1; level < levels; level++) {
                blit.srcSubresource().mipLevel(level - 1);
                blit.dstSubresource().mipLevel(level);
                blit.srcOffsets(0).set(0, 0, 0);
                blit.srcOffsets(1).set(texture.getWidth(level - 1), texture.getHeight(level - 1), 1);
                blit.dstOffsets(0).set(0, 0, 0);
                blit.dstOffsets(1).set(texture.getWidth(level), texture.getHeight(level), 1);
                vkCmdBlitImage(commands, texture.vkImage(), VK_IMAGE_LAYOUT_GENERAL,
                        texture.vkImage(), VK_IMAGE_LAYOUT_GENERAL, blit, VK_FILTER_LINEAR);
                VulkanCommandEncoder.memoryBarrier(commands, stack);
            }
        }
    }
}
