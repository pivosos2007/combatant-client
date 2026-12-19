/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.opengl.GlConst;
import com.mojang.renderpearl.backend.vulkan.VulkanConst;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView;
import combatant.client.mixininterface.IGlBackendInfo;
import combatant.client.mixininterface.IVulkanBackendInfo;
import combatant.client.mixins.accessors.FrontendGpuDeviceAccessor;
import org.lwjgl.opengl.ARBTextureFilterMinmax;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL13C;
import org.lwjgl.opengl.GL14C;
import org.lwjgl.opengl.GL42C;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkFormatProperties;
import org.lwjgl.vulkan.VkFilterCubicImageViewImageFormatPropertiesEXT;
import org.lwjgl.vulkan.VkImageFormatProperties2;
import org.lwjgl.vulkan.VkPhysicalDeviceImageFormatInfo2;
import org.lwjgl.vulkan.VkPhysicalDeviceImageViewImageFormatInfoEXT;

import java.util.Objects;

import static org.lwjgl.vulkan.VK10.*;
import static org.lwjgl.vulkan.VK12.VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_MINMAX_BIT;
import static org.lwjgl.vulkan.EXTFilterCubic.VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_CUBIC_BIT_EXT;
import static org.lwjgl.vulkan.VK11.vkGetPhysicalDeviceImageFormatProperties2;

/**
 * Snapshot of sampler limits and feature admission for the active device and sampled view.
 * This is neither a sampler allocation nor a reservation of native custom-border capacity.
 * Requery after device or view changes; the value carries no device identity.
 * @param maxAnisotropy maximum admitted anisotropy factor, at least one
 * @param maxLodBias finite nonnegative absolute LOD bias limit in mip levels
 * @param linearFiltering whether the sampled format admits linear filtering
 * @param depthComparison whether the format admits depth-only comparison
 * @param reductionSupport device and format admission for MIN/MAX reduction
 * @param cubicSupport device, format and view admission for cubic filtering
 * @param mirrorClamp whether mirror-clamp addressing is enabled
 * @param customBorderSupport device, format and view admission, not remaining budget
 * @param selectableCubicWeights whether nondefault cubic weights are admitted
 */
public record RhiSamplerCapabilities(int maxAnisotropy, float maxLodBias, boolean linearFiltering,
                                     boolean depthComparison, ReductionSupport reductionSupport, CubicSupport cubicSupport,
                                     boolean mirrorClamp, CustomBorderSupport customBorderSupport, boolean selectableCubicWeights) {
    public enum ReductionSupport { SUPPORTED, DEVICE_UNAVAILABLE, FORMAT_UNSUPPORTED }
    public enum CubicSupport { SUPPORTED, DEVICE_UNAVAILABLE, FORMAT_OR_VIEW_UNSUPPORTED }
    enum VulkanCubicPath { NONE, IMG, EXT }
    public enum CustomBorderSupport { SUPPORTED, DEVICE_UNAVAILABLE, FORMAT_OR_VIEW_UNSUPPORTED }
    public RhiSamplerCapabilities {
        Objects.requireNonNull(customBorderSupport, "customBorderSupport");
        Objects.requireNonNull(cubicSupport, "cubicSupport");
        Objects.requireNonNull(reductionSupport, "reductionSupport");
        if (selectableCubicWeights && cubicSupport != CubicSupport.SUPPORTED)
            throw new IllegalArgumentException("Selectable weights require an admitted cubic view");
        if (maxAnisotropy < 1 || !Float.isFinite(maxLodBias) || maxLodBias < 0f)
            throw new IllegalArgumentException("Invalid native sampler capabilities");
    }

    public RhiSamplerCapabilities(int maxAnisotropy, float maxLodBias, boolean linearFiltering,
                                  boolean depthComparison, ReductionSupport reductionSupport, CubicSupport cubicSupport,
                                  boolean mirrorClamp, CustomBorderSupport customBorderSupport) {
        this(maxAnisotropy, maxLodBias, linearFiltering, depthComparison, reductionSupport, cubicSupport,
                mirrorClamp, customBorderSupport, false);
    }

    public RhiSamplerCapabilities(int maxAnisotropy, float maxLodBias, boolean linearFiltering,
                                  boolean depthComparison, ReductionSupport reductionSupport, CubicSupport cubicSupport) {
        this(maxAnisotropy, maxLodBias, linearFiltering, depthComparison, reductionSupport, cubicSupport,
                false, CustomBorderSupport.DEVICE_UNAVAILABLE);
    }

    public RhiSamplerCapabilities(int maxAnisotropy, float maxLodBias, boolean linearFiltering,
                                  boolean depthComparison, ReductionSupport reductionSupport) {
        this(maxAnisotropy, maxLodBias, linearFiltering, depthComparison, reductionSupport, CubicSupport.DEVICE_UNAVAILABLE);
    }

    public RhiSamplerCapabilities(int maxAnisotropy, float maxLodBias, boolean linearFiltering,
                                  boolean depthComparison) {
        this(maxAnisotropy, maxLodBias, linearFiltering, depthComparison, ReductionSupport.DEVICE_UNAVAILABLE);
    }

    /**
     * Queries the current backend during resource preparation. The caller supplies a live,
     * already validated sampled view belonging to the active device and render thread.
     * Vulkan uses optimal-tiling features and enabled logical-device capabilities; GL uses
     * internal-format queries where available and conservative format rules otherwise.
     * No ownership is transferred and no native sampler is created.
     * @param device active device
     * @param sampledView validated sampled view
     * @return view-specific capability snapshot
     * @throws IllegalStateException if required backend access or a Vulkan query fails
     * @throws UnsupportedOperationException if Vulkan sampling or the backend is unsupported
     */
    static RhiSamplerCapabilities query(GpuDevice device, GpuTextureView sampledView) {
        GpuTexture texture = sampledView.texture();
        if (!(device instanceof FrontendGpuDeviceAccessor accessor))
            throw new IllegalStateException("RenderPearl backend accessor is unavailable");
        var backend = accessor.combatant$getBackend();
        int maximum = device.getDeviceInfo().limits().maxAnisotropy();
        GpuFormat format = texture.getFormat();
        if (backend instanceof IVulkanBackendInfo vk) {
            if (vk.combatant$physicalDevice() == null) throw new IllegalStateException("Missing Vulkan physical device");
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var properties = VkFormatProperties.calloc(stack);
                vkGetPhysicalDeviceFormatProperties(vk.combatant$physicalDevice().vkPhysicalDevice(),
                        VulkanConst.toVk(format), properties);
                // RenderPearl creates these images with optimal tiling; buffer/linear-tiling features are not relevant.
                int features = properties.optimalTilingFeatures();
                if ((features & VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT) == 0)
                    throw new UnsupportedOperationException("Format cannot be sampled on Vulkan: " + format);
                var cubicPath = vkCubicPath(vk.combatant$filterCubicEnabled(), vk.combatant$filterCubicImgEnabled());
                var cubicSupport = queryVkCubic(vk, cubicPath, sampledView, texture, features, stack);
                // Vulkan requires comparison support for sampled formats with a depth component.
                return new RhiSamplerCapabilities(vk.combatant$samplerAnisotropyEnabled() ? maximum : 1,
                        vk.combatant$maxSamplerLodBias(),
                        !format.hasStencilAspect() && (features & VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_LINEAR_BIT) != 0,
                        depthComparisonFormat(format),
                        vkReductionSupport(vk.combatant$samplerFilterMinmaxEnabled(), features, format),
                        cubicSupport,
                        vk.combatant$mirrorClampEnabled(),
                        customBorderSupport(vk.combatant$customBorderBudget().limit() > 0,
                                format, sampledView.getClass() == VulkanGpuTextureView.class
                                        && texture.getClass() == VulkanGpuTexture.class && ordinary2D(texture)),
                        cubicSupport == CubicSupport.SUPPORTED && cubicPath == VulkanCubicPath.EXT
                                && vk.combatant$selectableCubicWeightsEnabled());
            }
        }
        if (backend instanceof IGlBackendInfo) {
            var caps = GL.getCapabilities();
            boolean linear = glCoreLinear(format);
            boolean cube = (texture.usage() & GpuTexture.USAGE_CUBEMAP_COMPATIBLE) != 0;
            int target = cube ? GL13C.GL_TEXTURE_CUBE_MAP : GL11C.GL_TEXTURE_2D;
            boolean internalQuery = (caps.OpenGL43 || caps.GL_ARB_internalformat_query2) && caps.glGetInternalformativ != 0L;
            if (linear && internalQuery) {
                int support = GL42C.glGetInternalformati(target, GlConst.toGlInternalId(format), GL43C.GL_FILTER);
                linear = glSupportedOperation(support);
            }
            // EXT alone does not define the ARB internal-format reduction query.
            boolean reductionQuery = caps.GL_ARB_texture_filter_minmax && internalQuery && !format.hasStencilAspect();
            int reduction = reductionQuery ? GL42C.glGetInternalformati(target, GlConst.toGlInternalId(format),
                    ARBTextureFilterMinmax.GL_TEXTURE_REDUCTION_MODE_ARB) : GL11C.GL_NONE;
            // FrontendGpuDevice validates this exact advertised anisotropy limit before constructing GlSampler.
            return new RhiSamplerCapabilities(caps.GL_EXT_texture_filter_anisotropic ? maximum : 1,
                    GL11C.glGetFloat(GL14C.GL_MAX_TEXTURE_LOD_BIAS), linear, depthComparisonFormat(format),
                    glReductionSupport(caps.GL_ARB_texture_filter_minmax || caps.GL_EXT_texture_filter_minmax,
                            reductionQuery, reduction, format, cube), CubicSupport.DEVICE_UNAVAILABLE,
                    glMirrorClampSupported(), customBorderSupport(true, format, ordinary2D(texture)));
        }
        throw new UnsupportedOperationException("Unknown native sampler backend: " + backend.getClass().getName());
    }

    static boolean glMirrorClampSupported() {
        var caps = GL.getCapabilities();
        return caps.OpenGL44 || caps.GL_ARB_texture_mirror_clamp_to_edge || caps.GL_EXT_texture_mirror_clamp;
    }

    private static boolean ordinary2D(GpuTexture texture) {
        return texture.getDepthOrLayers() == 1 && (texture.usage() & GpuTexture.USAGE_CUBEMAP_COMPATIBLE) == 0;
    }

    /** Admits custom borders only for enabled RGBA8_UNORM ordinary 2D views; no budget is reserved. */
    static CustomBorderSupport customBorderSupport(boolean enabled, GpuFormat format, boolean view2D) {
        if (!enabled) return CustomBorderSupport.DEVICE_UNAVAILABLE;
        return format == GpuFormat.RGBA8_UNORM && view2D
                ? CustomBorderSupport.SUPPORTED : CustomBorderSupport.FORMAT_OR_VIEW_UNSUPPORTED;
    }

    /** Prefers EXT over IMG when both are enabled; EXT view restrictions then apply. */
    static VulkanCubicPath vkCubicPath(boolean extEnabled, boolean imgEnabled) {
        if (extEnabled) return VulkanCubicPath.EXT;
        if (imgEnabled) return VulkanCubicPath.IMG;
        return VulkanCubicPath.NONE;
    }

    /**
     * For EXT, checks the actual image usage and 2D view type in addition to the format bit.
     * The query assumes the inspected RenderPearl image creation parameters. A format rejection
     * is a capability result; other Vulkan errors propagate instead of selecting a fallback.
     */
    private static CubicSupport queryVkCubic(IVulkanBackendInfo vk, VulkanCubicPath path,
                                              GpuTextureView sampledView, GpuTexture texture,
                                              int features, MemoryStack stack) {
        GpuFormat format = texture.getFormat();
        boolean view2D = sampledView.getClass() == VulkanGpuTextureView.class
                && texture.getClass() == VulkanGpuTexture.class && ordinary2D(texture);
        // IMG shares the cubic format bit/filter enum, but has no EXT image-view query.
        // When EXT is enabled its additional view-specific requirements apply even if IMG is also enabled.
        if (path != VulkanCubicPath.EXT || !view2D || !format.hasColorAspect() || format.hasStencilAspect()
                || (features & VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_CUBIC_BIT_EXT) == 0)
            return vkCubicSupport(path, features, view2D, format, false);
        // Matches the inspected RenderPearl VulkanGpuTexture (2D, optimal, actual usage, flags 0)
        // and VulkanGpuTextureView (2D, identity mapping). The format bit alone is insufficient.
        var view = VkPhysicalDeviceImageViewImageFormatInfoEXT.calloc(stack).sType$Default()
                .imageViewType(VK_IMAGE_VIEW_TYPE_2D);
        var input = VkPhysicalDeviceImageFormatInfo2.calloc(stack).sType$Default()
                .format(VulkanConst.toVk(format)).type(VK_IMAGE_TYPE_2D).tiling(VK_IMAGE_TILING_OPTIMAL)
                .usage(VulkanConst.textureUsageToVk(texture.usage(), format)).flags(0).pNext(view.address());
        var cubic = VkFilterCubicImageViewImageFormatPropertiesEXT.calloc(stack).sType$Default();
        var output = VkImageFormatProperties2.calloc(stack).sType$Default().pNext(cubic.address());
        int result = vkGetPhysicalDeviceImageFormatProperties2(vk.combatant$physicalDevice().vkPhysicalDevice(), input, output);
        if (result != VK_SUCCESS && result != VK_ERROR_FORMAT_NOT_SUPPORTED)
            throw new IllegalStateException("Vulkan cubic image format query failed: " + result);
        return vkCubicSupport(path, features, view2D, format, result == VK_SUCCESS && cubic.filterCubic());
    }

    static CubicSupport vkCubicSupport(VulkanCubicPath path, int features, boolean view2D, GpuFormat format,
                                       boolean filterCubic) {
        if (path == VulkanCubicPath.NONE) return CubicSupport.DEVICE_UNAVAILABLE;
        return view2D && format.hasColorAspect() && !format.hasStencilAspect()
                && (features & VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_CUBIC_BIT_EXT) != 0
                && (path == VulkanCubicPath.IMG || filterCubic)
                ? CubicSupport.SUPPORTED : CubicSupport.FORMAT_OR_VIEW_UNSUPPORTED;
    }

    /** Requires enabled MIN/MAX support and its own format feature, independently of linear filtering. */
    static ReductionSupport vkReductionSupport(boolean enabled, int features, GpuFormat format) {
        if (!enabled) return ReductionSupport.DEVICE_UNAVAILABLE;
        // MIN/MAX needs its own format feature, not SAMPLED_IMAGE_FILTER_LINEAR_BIT.
        return !format.hasStencilAspect() && (features & VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_MINMAX_BIT) != 0
                ? ReductionSupport.SUPPORTED : ReductionSupport.FORMAT_UNSUPPORTED;
    }

    /**
     * Distinguishes missing extension from unsupported format. Without the ARB query,
     * only the conservative single-channel filterable 2D color subset is admitted.
     */
    static ReductionSupport glReductionSupport(boolean extension, boolean queried, int support,
                                                GpuFormat format, boolean cube) {
        if (!extension) return ReductionSupport.DEVICE_UNAVAILABLE;
        if (format.hasStencilAspect()) return ReductionSupport.FORMAT_UNSUPPORTED;
        // Without an ARB query, only admit the conservative common 2D single-channel
        // fixed/float color subset; other formats require a positive driver response.
        boolean supported = queried ? glSupportedOperation(support)
                : !cube && format.hasColorAspect() && format.componentCount() == 1 && glCoreLinear(format);
        return supported ? ReductionSupport.SUPPORTED : ReductionSupport.FORMAT_UNSUPPORTED;
    }

    private static boolean glSupportedOperation(int support) {
        return support == GL43C.GL_FULL_SUPPORT || support == GL43C.GL_CAVEAT_SUPPORT;
    }

    /** RenderPearl exposes no independent stencil-aspect selection for sampled views. */
    static boolean depthComparisonFormat(GpuFormat format) {
        return format.hasDepthAspect() && !format.hasStencilAspect();
    }

    static boolean glCoreLinear(GpuFormat format) {
        if (format.hasStencilAspect()) return false;
        if (format.hasDepthAspect()) return true;
        // Packed normalized/float formats have opaque storage component types; their numeric format is filterable.
        if (format == GpuFormat.RGB10A2_UNORM || format == GpuFormat.RG11B10_FLOAT) return true;
        return switch (format.componentType()) {
            case UNORM_8, SNORM_8, UNORM_16, SNORM_16, FLOAT_16, FLOAT_32 -> true;
            default -> false;
        };
    }
}
