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
import combatant.client.mixininterface.IGlTextureAccess;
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

/**
 * Admission and native mip-generation helpers for standalone, single-layer sampled color images.
 * The selected plan is a capability decision, not an allocation or proof of initialized data.
 * Native work belongs to the current render device and must not interleave with another render
 * pass or callback. The caller retains resources through recording and GPU completion.
 */
final class RhiMipmapGenerator {
    /** Native generation mechanism; NONE also covers a prepared or single-level image. */
    enum Path { NONE, GL_DSA, GL_BOUND, VULKAN_BLIT }

    /**
     * Planned storage and initialization contract after the caller has successfully copied/generated data.
     * @param path generation mechanism, or NONE if no generation is required or permitted
     * @param levels number of levels to allocate, including level zero
     * @param chain resulting initialization classification, conditional on successful recording
     */
    record Plan(Path path, int levels, SamplerCache.MipChain chain) {}

    private RhiMipmapGenerator() {}

    /** Includes attachment usage because the GL copy path can use a color framebuffer. */
    static final int RESIDENT_USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC
            | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT;

    /**
     * Tests the portable numeric-format whitelist, not current device support.
     * @param format non-null candidate format
     * @return whether this format is eligible for resident-image admission
     */
    static boolean residentFormat(GpuFormat format) {
        return switch (format) {
            case R8_UNORM, RG8_UNORM, RGBA8_UNORM, R16_UNORM, RG16_UNORM, RGBA16_UNORM,
                    R16_FLOAT, RG16_FLOAT, RGBA16_FLOAT, R32_FLOAT, RG32_FLOAT, RGBA32_FLOAT,
                    RGB10A2_UNORM -> true;
            default -> false;
        };
    }

    /**
     * Queries the active backend for the resident usage and available generation path. GL uses
     * internal-format queries where available; Vulkan checks optimal-tiling features and image
     * limits for the requested usage. No GPU image is allocated and no driver failure is retried.
     * @param device active render device with the required backend accessor
     * @param format resident color format
     * @param width positive base width in texels
     * @param height positive base height in texels
     * @param preparedLevels number of supplied levels; one for generation
     * @param generate whether to generate a full pyramid from level zero
     * @param policy permitted loss of native mip generation
     * @return planned allocation and generation path
     * @throws UnsupportedOperationException if resident usage or the required mip path is unsupported
     * @throws IllegalStateException if backend access or a native capability query fails
     */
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
                if (gl.combatant$directStateAccessAvailable() && caps.glGenerateTextureMipmap != 0L) path = Path.GL_DSA;
                else if (caps.glGenerateMipmap != 0L) path = Path.GL_BOUND;
            }
        } else if (backend instanceof IVulkanBackendInfo vk) {
            if (vk.combatant$physicalDevice() == null) throw new IllegalStateException("Missing Vulkan physical device");
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var physical = vk.combatant$physicalDevice().vkPhysicalDevice();
                int vertexFormat = VulkanConst.toVk(format);
                var properties = VkFormatProperties.calloc(stack);
                vkGetPhysicalDeviceFormatProperties(physical, vertexFormat, properties);
                int features = properties.optimalTilingFeatures();
                if (!supportsVulkanResidency(features))
                    throw new UnsupportedOperationException("Vulkan resident format cannot be sampled and attached: " + format);
                var image = VkImageFormatProperties.calloc(stack);
                int result = vkGetPhysicalDeviceImageFormatProperties(physical, vertexFormat, VK_IMAGE_TYPE_2D,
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

    /**
     * Selects supplied levels or generation subject to the backend mip limit.
     * The caller validates that supplied regions form a legal destination pyramid.
     * @param width positive base width in texels
     * @param height positive base height in texels
     * @param preparedLevels number of supplied levels
     * @param generate whether only level zero is supplied and generation is requested
     * @param path queried native generation mechanism
     * @param maxLevels positive device mip limit
     * @param policy permitted generation loss
     * @return selected plan; prepared data is not discarded to satisfy device limits
     */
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

    /** Accepts full or caveated GL internal-format operation support. */
    static boolean glOperationSupported(int support) {
        return support == GL43C.GL_FULL_SUPPORT || support == GL43C.GL_CAVEAT_SUPPORT;
    }

    /** Tests required optimal-tiling sampled-image and color-attachment feature bits. */
    static boolean supportsVulkanResidency(int features) {
        int required = VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT | VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BIT;
        return (features & required) == required;
    }

    /**
     * Chooses the full destination pyramid or, only when authorized, a level-zero-only allocation.
     * A 1x1 extent requires no generation and is complete without fallback.
     * @param width positive base width in texels
     * @param height positive base height in texels
     * @param supported selected generation mechanism, or NONE
     * @param policy permitted generation loss
     * @return selected plan
     */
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

    /** Tests the blit source/destination and linear-filter features required for mip generation. */
    static boolean supportsVulkanBlit(int features) {
        int required = VK_FORMAT_FEATURE_BLIT_SRC_BIT | VK_FORMAT_FEATURE_BLIT_DST_BIT
                | VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_LINEAR_BIT;
        return (features & required) == required;
    }

    /**
     * Records native mip generation into an admitted, unpublished texture outside a render pass.
     * The caller has initialized level zero and retains the texture on failure because some work
     * may already have been recorded. NONE returns without texture validation. No GPU wait occurs.
     * Native filtering operates on stored components, not authored color or alpha semantics.
     * @param device owning current render device
     * @param texture destination texture allocated for the plan
     * @param plan previously selected generation and mip allocation plan
     * @throws IllegalStateException if the texture or encoder fails the generation checks
     */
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
                if (!(texture instanceof IGlTextureAccess gl)) throw new IllegalStateException("Expected OpenGL texture");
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

    /**
     * Generates through DSA or temporarily binds the texture on the active unit.
     * The bound path restores the actual binding in finally; renderer callbacks must not interleave.
     */
    private static void generateGl(IGlTextureAccess texture, Path path) {
        checkGlError("before mip generation");
        int glId = texture.combatant$glTextureId();
        if (path == Path.GL_DSA) {
            GL45C.glGenerateTextureMipmap(glId);
        } else {
            // Preserve the actual active-unit binding without altering RenderPearl's cached binding.
            // No game rendering or callback may interleave this temporary native binding.
            int previous = GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D);
            try {
                GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, glId);
                GL30C.glGenerateMipmap(GL11C.GL_TEXTURE_2D);
            } finally {
                GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, previous);
            }
        }
        checkGlError("after mip generation");
    }

    /** Consumes one GL error and rejects the operation if it is nonzero. */
    private static void checkGlError(String operation) {
        int error = GL11C.glGetError();
        if (error != GL11C.GL_NO_ERROR)
            throw new IllegalStateException("OpenGL error " + error + " " + operation);
    }

    /**
     * Records consecutive linear blits within the same GENERAL-layout image. The encoder barrier
     * precedes the first blit and follows each level write before another level can read it.
     * This relies on the current RenderPearl layout and barrier contract, not arbitrary external queues.
     */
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
