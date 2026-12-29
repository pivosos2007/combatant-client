/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuSampler;
import combatant.client.mixininterface.IGlBackendInfo;
import combatant.client.mixininterface.IGlSamplerAccess;
import combatant.client.mixininterface.IVulkanBackendInfo;
import combatant.client.mixins.accessors.FrontendGpuDeviceAccessor;
import org.lwjgl.opengl.ARBTextureFilterMinmax;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL13C;
import org.lwjgl.opengl.GL14C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.opengl.GL44C;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkBaseInStructure;
import org.lwjgl.vulkan.VkSamplerCreateInfo;
import org.lwjgl.vulkan.VkSamplerReductionModeCreateInfo;
import org.lwjgl.vulkan.VkSamplerCustomBorderColorCreateInfoEXT;
import org.lwjgl.vulkan.VkSamplerCubicWeightsCreateInfoQCOM;

import java.util.Objects;
import java.util.OptionalDouble;

import static org.lwjgl.vulkan.VK10.*;
import static org.lwjgl.vulkan.EXTFilterCubic.VK_FILTER_CUBIC_EXT;
import static org.lwjgl.vulkan.QCOMFilterCubicWeights.*;
import static org.lwjgl.vulkan.EXTCustomBorderColor.VK_BORDER_COLOR_FLOAT_CUSTOM_EXT;
import static org.lwjgl.vulkan.EXTCustomBorderColor.VK_STRUCTURE_TYPE_SAMPLER_CUSTOM_BORDER_COLOR_CREATE_INFO_EXT;
import static org.lwjgl.vulkan.VK12.VK_SAMPLER_ADDRESS_MODE_MIRROR_CLAMP_TO_EDGE;
import static org.lwjgl.vulkan.VK12.VK_SAMPLER_REDUCTION_MODE_WEIGHTED_AVERAGE;
import static org.lwjgl.vulkan.VK12.VK_SAMPLER_REDUCTION_MODE_MIN;
import static org.lwjgl.vulkan.VK12.VK_SAMPLER_REDUCTION_MODE_MAX;
import static org.lwjgl.vulkan.VK12.VK_STRUCTURE_TYPE_SAMPLER_REDUCTION_MODE_CREATE_INFO;

/**
 * Creates independently owned native samplers through RenderPearl without mutating borrowed
 * vanilla samplers. The caller negotiates effective state against the sampled view first.
 * Creation is render-thread/device confined by the caller; this class does not wait for GPU
 * completion or own the returned handle's retirement.
 */
public final class RhiSamplerBackend {
    private RhiSamplerBackend() {}

    // RenderPearl's Vulkan constructor has no extended-parameter argument. This scope lives
    // only across its synchronous vkCreateSampler call; no draw or resource is retained here.
    private static final ThreadLocal<Creation> VULKAN_CREATION = new ThreadLocal<>();

    private static final class Creation {
        final RhiSamplerSpec spec;
        final BorderType borderType;
        final RhiCustomBorderBudget budget;
        boolean consumed;
        boolean transferred;
        Creation(RhiSamplerSpec spec, BorderType borderType, RhiCustomBorderBudget budget) {
            this.spec = spec;
            this.borderType = borderType;
            this.budget = budget;
        }
    }

    /**
     * Allocates one sampler for previously admitted effective state. Checks selected native
     * restrictions but does not repeat view-specific negotiation or choose another fallback.
     * @param device active device
     * @param spec negotiated effective sampler state
     * @param format sampled view's numeric format
     * @return owned sampler; caller must arrange safe retirement
     * @throws IllegalArgumentException if a checked format or bias constraint is violated
     * @throws UnsupportedOperationException if a required native path is unavailable
     * @throws IllegalStateException if required backend access or creation hooks are missing
     */
    static GpuSampler create(GpuDevice device, RhiSamplerSpec spec, GpuFormat format) {
        Objects.requireNonNull(device, "device");
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(format, "format");
        BorderType border = spec.usesBorder() ? borderType(format) : BorderType.FLOAT;
        if (spec.comparison() != RhiSamplerSpec.Comparison.DISABLED
                && !RhiSamplerCapabilities.depthComparisonFormat(format))
            throw new IllegalArgumentException("Comparison sampler requires a depth-only format");
        if (!(device instanceof FrontendGpuDeviceAccessor accessor))
            throw new IllegalStateException("RenderPearl backend accessor is unavailable");
        var backend = accessor.combatant$getBackend();
        boolean vulkan = backend instanceof VulkanDevice;
        if (!vulkan && !(backend instanceof IGlBackendInfo))
            throw new UnsupportedOperationException("Unsupported native sampler backend: " + backend.getClass().getName());
        if (vulkan && !(backend instanceof IVulkanBackendInfo))
            throw new IllegalStateException("Vulkan capability accessor is unavailable");
        if (spec.minification() == RhiSamplerSpec.Filter.CUBIC || spec.magnification() == RhiSamplerSpec.Filter.CUBIC) {
            if (!(backend instanceof IVulkanBackendInfo vk) || RhiSamplerCapabilities.vkCubicPath(
                    vk.combatant$filterCubicEnabled(), vk.combatant$filterCubicImgEnabled())
                    == RhiSamplerCapabilities.VulkanCubicPath.NONE)
                throw new UnsupportedOperationException("Native cubic filter extension is not enabled");
            if (spec.cubicWeights() != RhiSamplerSpec.CubicWeights.CATMULL_ROM
                    && !vk.combatant$selectableCubicWeightsEnabled())
                throw new UnsupportedOperationException("Native selectable cubic weights are not enabled");
        }
        if (spec.usesMirrorClamp() && !(vulkan ? ((IVulkanBackendInfo) backend).combatant$mirrorClampEnabled()
                : RhiSamplerCapabilities.glMirrorClampSupported()))
            throw new UnsupportedOperationException("Native mirror clamp is unavailable");
        boolean custom = spec.borderColor() instanceof RhiSamplerSpec.CustomBorderColor;
        if (custom && format != GpuFormat.RGBA8_UNORM)
            throw new IllegalArgumentException("Custom border requires RGBA8_UNORM");
        if (spec.lod().bias() != 0f) {
            float limit = vulkan ? ((IVulkanBackendInfo) backend).combatant$maxSamplerLodBias()
                    : GL11C.glGetFloat(GL14C.GL_MAX_TEXTURE_LOD_BIAS);
            requireBiasLimit(spec.lod().bias(), limit);
        }
        if (vulkan) return createVulkan(device, spec, border,
                custom ? ((IVulkanBackendInfo) backend).combatant$customBorderBudget() : null);
        GpuSampler sampler = createBase(device, spec);
        try {
            if (!(sampler instanceof IGlSamplerAccess gl)) throw new IllegalStateException("Expected RenderPearl GlSampler");
            applyGl(gl.combatant$glSamplerId(), spec, border);
            return sampler;
        } catch (RuntimeException | Error failure) {
            closeAfterFailure(sampler, failure);
            throw failure;
        }
    }

    /**
     * Reserves custom-border capacity before entering the synchronous constructor scope.
     * The invocation hook consumes the configuration and the return hook transfers the budget
     * obligation to the native sampler. Finally clears the thread-local scope and releases
     * any untransferred reservation. Reentrant creation on the same thread is rejected.
     */
    private static GpuSampler createVulkan(GpuDevice device, RhiSamplerSpec spec, BorderType borderType,
                                           RhiCustomBorderBudget budget) {
        if (VULKAN_CREATION.get() != null) throw new IllegalStateException("Reentrant native sampler creation");
        Creation creation = new Creation(spec, borderType, budget);
        if (budget != null) budget.reserve();
        try {
            VULKAN_CREATION.set(creation);
            GpuSampler sampler = createBase(device, spec);
            if (sampler instanceof VulkanGpuSampler && creation.consumed
                    && (budget == null || creation.transferred)) return sampler;
            var failure = new IllegalStateException("Vulkan native sampler creation hook was not applied");
            closeAfterFailure(sampler, failure);
            throw failure;
        } finally {
            VULKAN_CREATION.remove();
            if (budget != null && !creation.transferred) budget.release();
        }
    }

    /** Constructor-compatible subset; extended parameters are applied by the native path. */
    private static GpuSampler createBase(GpuDevice device, RhiSamplerSpec spec) {
        return device.createSampler(baseAddress(spec.u()), baseAddress(spec.v()),
                baseFilter(spec.minification()), baseFilter(spec.magnification()), spec.maxAnisotropy(),
                spec.mipmaps() == RhiSamplerSpec.Mipmaps.DISABLED ? OptionalDouble.of(0.25)
                        : OptionalDouble.of(spec.lod().maxLevel()));
    }

    private static AddressMode baseAddress(RhiSamplerSpec.Address address) {
        return switch (address) {
            case CLAMP_TO_EDGE, CLAMP_TO_BORDER, MIRROR_CLAMP_TO_EDGE -> AddressMode.CLAMP_TO_EDGE;
            case REPEAT, MIRRORED_REPEAT -> AddressMode.REPEAT;
        };
    }

    private static FilterMode baseFilter(RhiSamplerSpec.Filter filter) {
        // RenderPearl's enum cannot express cubic. This is only the constructor argument;
        // the Vulkan creation hook sets the actual filter before the driver sees the struct.
        return filter == RhiSamplerSpec.Filter.NEAREST ? FilterMode.NEAREST : FilterMode.LINEAR;
    }

    /**
     * Configures a newly owned GL sampler, not texture state or an existing shared sampler.
     * Assumes prior capability admission. No explicit GL error polling is performed here;
     * a Java exception and a driver error flag are not equivalent failure signals.
     */
    private static void applyGl(int id, RhiSamplerSpec spec, BorderType border) {
        GL33C.glSamplerParameteri(id, GL11C.GL_TEXTURE_WRAP_S, glAddress(spec.u()));
        GL33C.glSamplerParameteri(id, GL11C.GL_TEXTURE_WRAP_T, glAddress(spec.v()));
        GL33C.glSamplerParameteri(id, GL12C.GL_TEXTURE_WRAP_R, glAddress(spec.w()));
        GL33C.glSamplerParameteri(id, GL11C.GL_TEXTURE_MIN_FILTER, glMinFilter(spec.minification(), spec.mipmaps()));
        GL33C.glSamplerParameteri(id, GL11C.GL_TEXTURE_MAG_FILTER, glMinFilter(spec.magnification(), RhiSamplerSpec.Mipmaps.DISABLED));
        GL33C.glSamplerParameterf(id, GL14C.GL_TEXTURE_LOD_BIAS, spec.lod().bias());
        GL33C.glSamplerParameterf(id, GL12C.GL_TEXTURE_MIN_LOD, spec.lod().minLevel());
        GL33C.glSamplerParameterf(id, GL12C.GL_TEXTURE_MAX_LOD, spec.lod().maxLevel());
        if (spec.usesBorder()) applyGlBorder(id, spec.borderColor(), border);
        if (spec.reduction() != RhiSamplerSpec.Reduction.WEIGHTED_AVERAGE) {
            GL33C.glSamplerParameteri(id, ARBTextureFilterMinmax.GL_TEXTURE_REDUCTION_MODE_ARB,
                    glReduction(spec.reduction()));
        }
        if (spec.comparison() != RhiSamplerSpec.Comparison.DISABLED) {
            GL33C.glSamplerParameteri(id, GL14C.GL_TEXTURE_COMPARE_FUNC, glCompare(spec.comparison()));
            GL33C.glSamplerParameteri(id, GL14C.GL_TEXTURE_COMPARE_MODE, GL30C.GL_COMPARE_REF_TO_TEXTURE);
        }
    }

    static int glReduction(RhiSamplerSpec.Reduction reduction) {
        return switch (reduction) {
            case WEIGHTED_AVERAGE -> ARBTextureFilterMinmax.GL_WEIGHTED_AVERAGE_ARB;
            case MIN -> GL14C.GL_MIN;
            case MAX -> GL14C.GL_MAX;
        };
    }

    static int vkReduction(RhiSamplerSpec.Reduction reduction) {
        return switch (reduction) {
            case WEIGHTED_AVERAGE -> VK_SAMPLER_REDUCTION_MODE_WEIGHTED_AVERAGE;
            case MIN -> VK_SAMPLER_REDUCTION_MODE_MIN;
            case MAX -> VK_SAMPLER_REDUCTION_MODE_MAX;
        };
    }

    static int glMinFilter(RhiSamplerSpec.Filter filter, RhiSamplerSpec.Mipmaps mipmaps) {
        if (filter == RhiSamplerSpec.Filter.CUBIC)
            throw new UnsupportedOperationException("Cubic filtering has no native desktop OpenGL sampler mode");
        boolean linear = filter == RhiSamplerSpec.Filter.LINEAR;
        return switch (mipmaps) {
            case DISABLED -> linear ? GL11C.GL_LINEAR : GL11C.GL_NEAREST;
            case NEAREST_LEVEL -> linear ? GL11C.GL_LINEAR_MIPMAP_NEAREST : GL11C.GL_NEAREST_MIPMAP_NEAREST;
            case LINEAR_LEVELS -> linear ? GL11C.GL_LINEAR_MIPMAP_LINEAR : GL11C.GL_NEAREST_MIPMAP_LINEAR;
        };
    }

    static int glAddress(RhiSamplerSpec.Address address) {
        return switch (address) {
            case CLAMP_TO_EDGE -> GL12C.GL_CLAMP_TO_EDGE;
            case CLAMP_TO_BORDER -> GL13C.GL_CLAMP_TO_BORDER;
            case REPEAT -> GL11C.GL_REPEAT;
            case MIRRORED_REPEAT -> GL14C.GL_MIRRORED_REPEAT;
            case MIRROR_CLAMP_TO_EDGE -> GL44C.GL_MIRROR_CLAMP_TO_EDGE;
        };
    }

    static int vkAddress(RhiSamplerSpec.Address address) {
        return switch (address) {
            case CLAMP_TO_EDGE -> VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
            case CLAMP_TO_BORDER -> VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_BORDER;
            case REPEAT -> VK_SAMPLER_ADDRESS_MODE_REPEAT;
            case MIRRORED_REPEAT -> VK_SAMPLER_ADDRESS_MODE_MIRRORED_REPEAT;
            case MIRROR_CLAMP_TO_EDGE -> VK_SAMPLER_ADDRESS_MODE_MIRROR_CLAMP_TO_EDGE;
        };
    }

    enum BorderType { FLOAT, SIGNED_INTEGER, UNSIGNED_INTEGER }

    static BorderType borderType(GpuFormat format) {
        if (format.hasStencilAspect())
            throw new UnsupportedOperationException("Border sampling requires an unambiguous color or depth aspect: " + format);
        if (format.hasDepthAspect() || format == GpuFormat.RGB10A2_UNORM || format == GpuFormat.RG11B10_FLOAT)
            return BorderType.FLOAT;
        if (format == GpuFormat.RGB10A2_UINT) return BorderType.UNSIGNED_INTEGER;
        return switch (format.componentType()) {
            case UINT_8, UINT_16, UINT_32 -> BorderType.UNSIGNED_INTEGER;
            case SINT_8, SINT_16, SINT_32 -> BorderType.SIGNED_INTEGER;
            case UNORM_8, SNORM_8, UNORM_16, SNORM_16, FLOAT_16, FLOAT_32 -> BorderType.FLOAT;
            default -> throw new UnsupportedOperationException("Unknown native border color type: " + format);
        };
    }

    private static void applyGlBorder(int id, RhiSamplerSpec.BorderColor color, BorderType type) {
        if (color instanceof RhiSamplerSpec.CustomBorderColor custom) {
            if (type != BorderType.FLOAT) throw new IllegalArgumentException("Custom border requires a normalized float format");
            try (MemoryStack stack = MemoryStack.stackPush()) {
                GL33C.glSamplerParameterfv(id, GL11C.GL_TEXTURE_BORDER_COLOR,
                        stack.floats(custom.red(), custom.green(), custom.blue(), custom.alpha()));
            }
            return;
        }
        int rgb = color == RhiSamplerSpec.BorderColor.OPAQUE_WHITE ? 1 : 0;
        int alpha = color == RhiSamplerSpec.BorderColor.TRANSPARENT_BLACK ? 0 : 1;
        // Integer formats require the integer parameter entry points, not normalized float conversion.
        try (MemoryStack stack = MemoryStack.stackPush()) {
            switch (type) {
                case FLOAT -> GL33C.glSamplerParameterfv(id, GL11C.GL_TEXTURE_BORDER_COLOR,
                        stack.floats(rgb, rgb, rgb, alpha));
                case SIGNED_INTEGER -> GL33C.glSamplerParameterIiv(id, GL11C.GL_TEXTURE_BORDER_COLOR,
                        stack.ints(rgb, rgb, rgb, alpha));
                case UNSIGNED_INTEGER -> GL33C.glSamplerParameterIuiv(id, GL11C.GL_TEXTURE_BORDER_COLOR,
                        stack.ints(rgb, rgb, rgb, alpha));
            }
        }
    }

    static int vkBorder(RhiSamplerSpec.BorderColor color, BorderType type) {
        boolean floating = type == BorderType.FLOAT;
        if (color instanceof RhiSamplerSpec.CustomBorderColor) {
            if (!floating) throw new IllegalArgumentException("Custom border requires a normalized float format");
            return VK_BORDER_COLOR_FLOAT_CUSTOM_EXT;
        }
        return switch ((RhiSamplerSpec.FixedBorderColor) color) {
            case TRANSPARENT_BLACK -> floating ? VK_BORDER_COLOR_FLOAT_TRANSPARENT_BLACK : VK_BORDER_COLOR_INT_TRANSPARENT_BLACK;
            case OPAQUE_BLACK -> floating ? VK_BORDER_COLOR_FLOAT_OPAQUE_BLACK : VK_BORDER_COLOR_INT_OPAQUE_BLACK;
            case OPAQUE_WHITE -> floating ? VK_BORDER_COLOR_FLOAT_OPAQUE_WHITE : VK_BORDER_COLOR_INT_OPAQUE_WHITE;
        };
    }

    static int glCompare(RhiSamplerSpec.Comparison comparison) {
        return switch (comparison) {
            case NEVER -> GL11C.GL_NEVER;
            case LESS -> GL11C.GL_LESS;
            case EQUAL -> GL11C.GL_EQUAL;
            case LESS_OR_EQUAL -> GL11C.GL_LEQUAL;
            case GREATER -> GL11C.GL_GREATER;
            case NOT_EQUAL -> GL11C.GL_NOTEQUAL;
            case GREATER_OR_EQUAL -> GL11C.GL_GEQUAL;
            case ALWAYS, DISABLED -> GL11C.GL_ALWAYS;
        };
    }

    static int vkCompare(RhiSamplerSpec.Comparison comparison) {
        return switch (comparison) {
            case NEVER -> VK_COMPARE_OP_NEVER;
            case LESS -> VK_COMPARE_OP_LESS;
            case EQUAL -> VK_COMPARE_OP_EQUAL;
            case LESS_OR_EQUAL -> VK_COMPARE_OP_LESS_OR_EQUAL;
            case GREATER -> VK_COMPARE_OP_GREATER;
            case NOT_EQUAL -> VK_COMPARE_OP_NOT_EQUAL;
            case GREATER_OR_EQUAL -> VK_COMPARE_OP_GREATER_OR_EQUAL;
            case ALWAYS, DISABLED -> VK_COMPARE_OP_ALWAYS;
        };
    }

    static int vkFilter(RhiSamplerSpec.Filter filter) {
        return switch (filter) {
            case NEAREST -> VK_FILTER_NEAREST;
            case LINEAR -> VK_FILTER_LINEAR;
            case CUBIC -> VK_FILTER_CUBIC_EXT;
        };
    }

    static int vkMipMode(RhiSamplerSpec.Mipmaps mipmaps) {
        return mipmaps == RhiSamplerSpec.Mipmaps.LINEAR_LEVELS
                ? VK_SAMPLER_MIPMAP_MODE_LINEAR : VK_SAMPLER_MIPMAP_MODE_NEAREST;
    }

    // A positive clamp below 0.5 selects mip 0 with nearest mip filtering while retaining
    // Vulkan's minification filter for a positive LOD (a zero clamp can select mag instead).
    static float vkMaxLod(RhiSamplerSpec spec) {
        return spec.mipmaps() == RhiSamplerSpec.Mipmaps.DISABLED ? 0.25f : spec.lod().maxLevel();
    }

    /**
     * Constructor invocation hook before vkCreateSampler. Outside a scoped native creation,
     * returns the original struct unchanged. Within the scope, mutates it exactly once.
     * @param info constructor-owned create info with a live native stack frame
     * @return the same create info, with extended state applied when scoped
     * @throws IllegalStateException if the scope was already consumed or a conflicting node exists
     */
    public static VkSamplerCreateInfo configureVulkanCreation(VkSamplerCreateInfo info) {
        Creation creation = VULKAN_CREATION.get();
        if (creation == null) return info;
        if (creation.consumed) throw new IllegalStateException("Native sampler creation consumed twice");
        configureVulkanState(info, creation.spec, creation.borderType);
        creation.consumed = true;
        return info;
    }

    /**
     * Constructor return hook after successful native creation. Transfers the reservation
     * obligation exactly once; it does not reserve additional capacity.
     * @return the budget to release at native sampler destruction, or null outside custom creation
     * @throws IllegalStateException if configuration was not consumed or transfer already occurred
     */
    public static RhiCustomBorderBudget claimVulkanCustomBorderBudget() {
        Creation creation = VULKAN_CREATION.get();
        if (creation == null || creation.budget == null) return null;
        if (!creation.consumed || creation.transferred)
            throw new IllegalStateException("Invalid custom border reservation transfer");
        creation.transferred = true;
        return creation.budget;
    }

    static int vkCubicWeights(RhiSamplerSpec.CubicWeights weights) {
        return switch (weights) {
            case CATMULL_ROM -> VK_CUBIC_FILTER_WEIGHTS_CATMULL_ROM_QCOM;
            case ZERO_TANGENT_CARDINAL -> VK_CUBIC_FILTER_WEIGHTS_ZERO_TANGENT_CARDINAL_QCOM;
            case B_SPLINE -> VK_CUBIC_FILTER_WEIGHTS_B_SPLINE_QCOM;
            case MITCHELL_NETRAVALI -> VK_CUBIC_FILTER_WEIGHTS_MITCHELL_NETRAVALI_QCOM;
        };
    }

    /**
     * Mutates constructor-owned state and prepends required extension nodes to the existing
     * pNext chain. Nodes use the current MemoryStack frame, which must remain live through
     * vkCreateSampler. Duplicate managed node types are rejected; failure may leave scalar
     * fields changed. This helper does not allocate or destroy a sampler.
     */
    static void configureVulkanState(VkSamplerCreateInfo info, RhiSamplerSpec spec, BorderType borderType) {
        info.minFilter(vkFilter(spec.minification())).magFilter(vkFilter(spec.magnification()))
                .addressModeU(vkAddress(spec.u())).addressModeV(vkAddress(spec.v())).addressModeW(vkAddress(spec.w()))
                .mipmapMode(vkMipMode(spec.mipmaps())).mipLodBias(spec.lod().bias())
                .minLod(spec.lod().minLevel()).maxLod(vkMaxLod(spec))
                .compareEnable(spec.comparison() != RhiSamplerSpec.Comparison.DISABLED)
                .compareOp(vkCompare(spec.comparison()));
        if (spec.usesBorder()) info.borderColor(vkBorder(spec.borderColor(), borderType));
        // A foreign reduction node would override the requested operator or duplicate its sType.
        for (var node = VkBaseInStructure.createSafe(info.pNext()); node != null; node = node.pNext()) {
            if (node.sType() == VK_STRUCTURE_TYPE_SAMPLER_REDUCTION_MODE_CREATE_INFO)
                throw new IllegalStateException("Sampler reduction pNext is already configured");
            if (node.sType() == VK_STRUCTURE_TYPE_SAMPLER_CUSTOM_BORDER_COLOR_CREATE_INFO_EXT)
                throw new IllegalStateException("Sampler custom border pNext is already configured");
            if (node.sType() == VK_STRUCTURE_TYPE_SAMPLER_CUBIC_WEIGHTS_CREATE_INFO_QCOM)
                throw new IllegalStateException("Sampler cubic weights pNext is already configured");
        }
        if (spec.borderColor() instanceof RhiSamplerSpec.CustomBorderColor custom) {
            // Same stack lifetime as RenderPearl's create info. Explicit format avoids needing
            // customBorderColorWithoutFormat and prevents reuse on incompatible image formats.
            var border = VkSamplerCustomBorderColorCreateInfoEXT.calloc(MemoryStack.stackGet()).sType$Default()
                    .pNext(info.pNext()).format(VK_FORMAT_R8G8B8A8_UNORM);
            border.customBorderColor().float32(0, custom.red()).float32(1, custom.green())
                    .float32(2, custom.blue()).float32(3, custom.alpha());
            info.pNext(border.address());
        }
        if (spec.cubicWeights() != RhiSamplerSpec.CubicWeights.CATMULL_ROM) {
            var weights = VkSamplerCubicWeightsCreateInfoQCOM.calloc(MemoryStack.stackGet()).sType$Default()
                    .pNext(info.pNext()).cubicWeights(vkCubicWeights(spec.cubicWeights()));
            info.pNext(weights.address());
        }
        if (spec.reduction() != RhiSamplerSpec.Reduction.WEIGHTED_AVERAGE) {
            // The constructor's active MemoryStack frame remains live through vkCreateSampler.
            // Do not push/pop a nested frame before the native invocation consumes pNext.
            var reduction = VkSamplerReductionModeCreateInfo.calloc(MemoryStack.stackGet()).sType$Default()
                    .pNext(info.pNext()).reductionMode(vkReduction(spec.reduction()));
            info.pNext(reduction.address());
        }
    }

    static void requireBiasLimit(float bias, float deviceLimit) {
        if (!Float.isFinite(deviceLimit) || deviceLimit < 0f || Math.abs(bias) > deviceLimit)
            throw new IllegalArgumentException("LOD bias exceeds native device limit: " + deviceLimit);
    }

    private static void closeAfterFailure(GpuSampler sampler, Throwable failure) {
        if (sampler == null) return;
        try { sampler.close(); }
        catch (RuntimeException | Error closeFailure) {
            if (closeFailure != failure) failure.addSuppressed(closeFailure);
        }
    }
}
