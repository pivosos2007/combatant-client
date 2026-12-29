/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.GpuFormat;
import org.junit.jupiter.api.Test;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL43C;

import java.util.Set;

import static combatant.client.render.engine.rhi.resource.RhiSamplerSpec.Address.*;
import static combatant.client.render.engine.rhi.resource.RhiSamplerSpec.Filter.*;
import static combatant.client.render.engine.rhi.resource.RhiSamplerSpec.Mipmaps.*;
import static combatant.client.render.engine.rhi.resource.RhiSamplerFallback.Reason.*;
import static combatant.client.render.engine.rhi.resource.RhiSamplerCapabilities.ReductionSupport.*;
import static combatant.client.render.engine.rhi.resource.RhiSamplerSpec.Reduction.*;
import static org.lwjgl.vulkan.VK10.VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_LINEAR_BIT;
import static org.lwjgl.vulkan.VK12.VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_MINMAX_BIT;
import static combatant.client.render.engine.rhi.resource.SamplerCache.MipChain.*;
import static org.junit.jupiter.api.Assertions.*;

final class RhiSamplerFallbackTest {
    private static final RhiSamplerSpec REQUEST = new RhiSamplerSpec(MIRRORED_REPEAT, REPEAT, CLAMP_TO_EDGE,
            LINEAR, NEAREST, LINEAR_LEVELS, new RhiSamplerSpec.Lod(-2f, 0, 4), 16);
    private static final RhiSamplerCapabilities FULL = new RhiSamplerCapabilities(16, 2, true, false);

    @Test void exactPathPreservesDescriptorIdentity() {
        var result = RhiSamplerFallback.resolve(REQUEST, COMPLETE, 5, FULL, RhiSamplerFallback.Policy.EXACT);
        assertSame(REQUEST, result.effective());
        assertFalse(result.degraded());
    }

    @Test void anisotropyOnlyNeverAllowsBiasFallback() {
        var caps = new RhiSamplerCapabilities(4, 2, true, false);
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerFallback.resolve(REQUEST, COMPLETE, 5, caps,
                RhiSamplerFallback.Policy.EXACT));
        var result = RhiSamplerFallback.resolve(REQUEST, COMPLETE, 5, caps, RhiSamplerFallback.Policy.ANISOTROPY_ONLY);
        assertEquals(4, result.effective().maxAnisotropy());
        assertEquals(Set.of(ANISOTROPY_LIMIT), result.reasons());
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerFallback.resolve(REQUEST, COMPLETE, 5,
                new RhiSamplerCapabilities(4, 0, true, false), RhiSamplerFallback.Policy.ANISOTROPY_ONLY));
    }

    @Test void portabilityBiasAndAnisotropyAreIndependent() {
        var result = RhiSamplerFallback.resolve(REQUEST, COMPLETE, 5, new RhiSamplerCapabilities(1, 0, true, false),
                RhiSamplerFallback.Policy.QUALITY);
        assertEquals(Set.of(ANISOTROPY_LIMIT, LOD_BIAS_LIMIT), result.reasons());
        assertEquals(1, result.effective().maxAnisotropy());
        assertEquals(0f, result.effective().lod().bias());
        assertEquals(MIRRORED_REPEAT, result.effective().u());
        assertEquals(LINEAR_LEVELS, result.effective().mipmaps());
    }

    @Test void unfilterableFormatsUseNativeNearestOnlyWhenPermitted() {
        var caps = new RhiSamplerCapabilities(16, 2, false, false);
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerFallback.resolve(REQUEST, COMPLETE, 5, caps,
                RhiSamplerFallback.Policy.EXACT));
        var result = RhiSamplerFallback.resolve(REQUEST, COMPLETE, 5, caps,
                new RhiSamplerFallback.Policy(Set.of(FORMAT_FILTERING)));
        assertEquals(NEAREST, result.effective().minification());
        assertEquals(NEAREST, result.effective().magnification());
        assertEquals(NEAREST_LEVEL, result.effective().mipmaps());
        assertEquals(1, result.effective().maxAnisotropy());
        assertEquals(Set.of(FORMAT_FILTERING), result.reasons());
    }

    @Test void missingMipsNeverBecomeInitializedByNegotiation() {
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerFallback.resolve(REQUEST, BASE_LEVEL_ONLY, 5,
                FULL, RhiSamplerFallback.Policy.EXACT));
        var result = RhiSamplerFallback.resolve(REQUEST, BASE_LEVEL_ONLY, 5, FULL,
                new RhiSamplerFallback.Policy(Set.of(UNINITIALIZED_MIPS)));
        assertEquals(DISABLED, result.effective().mipmaps());
        assertEquals(RhiSamplerSpec.Lod.DEFAULT, result.effective().lod());
        assertEquals(1, result.effective().maxAnisotropy());
        assertEquals(Set.of(UNINITIALIZED_MIPS), result.reasons());
    }

    @Test void minimumLodOutsideViewIsExplicitlyClampedOrRejected() {
        var request = new RhiSamplerSpec(REPEAT, REPEAT, CLAMP_TO_EDGE, LINEAR, LINEAR, LINEAR_LEVELS,
                new RhiSamplerSpec.Lod(0, 3, 4), 1);
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerFallback.resolve(request, COMPLETE, 2, FULL,
                RhiSamplerFallback.Policy.EXACT));
        var result = RhiSamplerFallback.resolve(request, COMPLETE, 2, FULL, RhiSamplerFallback.Policy.QUALITY);
        assertEquals(1f, result.effective().lod().minLevel());
        assertEquals(Set.of(MIN_LOD_OUTSIDE_VIEW), result.reasons());
    }

    @Test void comparisonRequiresDepthCapabilityEvenWithQualityFallback() {
        var shadow = RhiSamplerSpec.CLAMP_LINEAR.withComparison(RhiSamplerSpec.Comparison.LESS_OR_EQUAL);
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerFallback.resolve(shadow, COMPLETE, 1,
                FULL, RhiSamplerFallback.Policy.QUALITY));
        assertTrue(RhiSamplerCapabilities.depthComparisonFormat(GpuFormat.D32_FLOAT));
        assertTrue(RhiSamplerCapabilities.depthComparisonFormat(GpuFormat.D16_UNORM));
        assertFalse(RhiSamplerCapabilities.depthComparisonFormat(GpuFormat.D32_FLOAT_S8_UINT));
        assertFalse(RhiSamplerCapabilities.depthComparisonFormat(GpuFormat.RGBA8_UNORM));
    }

    @Test void filteringFallbackRetainsBorderAndComparisonSemantics() {
        var shadow = RhiSamplerSpec.uniform(CLAMP_TO_BORDER, LINEAR)
                .withBorderColor(RhiSamplerSpec.BorderColor.OPAQUE_WHITE)
                .withComparison(RhiSamplerSpec.Comparison.GREATER_OR_EQUAL);
        var caps = new RhiSamplerCapabilities(1, 0, false, true);
        var result = RhiSamplerFallback.resolve(shadow, COMPLETE, 1, caps, RhiSamplerFallback.Policy.QUALITY);
        assertEquals(Set.of(FORMAT_FILTERING), result.reasons());
        assertEquals(NEAREST, result.effective().minification());
        assertEquals(CLAMP_TO_BORDER, result.effective().u());
        assertEquals(RhiSamplerSpec.BorderColor.OPAQUE_WHITE, result.effective().borderColor());
        assertEquals(RhiSamplerSpec.Comparison.GREATER_OR_EQUAL, result.effective().comparison());
    }

    @Test void glCoreClassificationDoesNotTreatIntegerStorageAsFilterable() {
        assertTrue(RhiSamplerCapabilities.glCoreLinear(GpuFormat.RGBA8_UNORM));
        assertTrue(RhiSamplerCapabilities.glCoreLinear(GpuFormat.RGBA16_FLOAT));
        assertTrue(RhiSamplerCapabilities.glCoreLinear(GpuFormat.RGB10A2_UNORM));
        assertTrue(RhiSamplerCapabilities.glCoreLinear(GpuFormat.RG11B10_FLOAT));
        assertFalse(RhiSamplerCapabilities.glCoreLinear(GpuFormat.RGB10A2_UINT));
        assertFalse(RhiSamplerCapabilities.glCoreLinear(GpuFormat.RGBA8_UINT));
        assertFalse(RhiSamplerCapabilities.glCoreLinear(GpuFormat.R32_SINT));
        assertFalse(RhiSamplerCapabilities.glCoreLinear(GpuFormat.D32_FLOAT_S8_UINT));
    }

    @Test void minmaxDeviceAndFormatFailuresAreDifferentOptInLosses() {
        var requested = RhiSamplerSpec.CLAMP_LINEAR.withReduction(MIN);
        var noDevice = new RhiSamplerCapabilities(1, 0, true, false, DEVICE_UNAVAILABLE);
        var noFormat = new RhiSamplerCapabilities(1, 0, true, false, FORMAT_UNSUPPORTED);
        for (var caps : new RhiSamplerCapabilities[]{noDevice, noFormat}) {
            assertThrows(IllegalArgumentException.class, () -> RhiSamplerFallback.resolve(requested, COMPLETE, 1,
                    caps, RhiSamplerFallback.Policy.EXACT));
            assertThrows(IllegalArgumentException.class, () -> RhiSamplerFallback.resolve(requested, COMPLETE, 1,
                    caps, RhiSamplerFallback.Policy.QUALITY));
        }
        var devicePolicy = new RhiSamplerFallback.Policy(Set.of(REDUCTION_DEVICE));
        var result = RhiSamplerFallback.resolve(requested, COMPLETE, 1, noDevice, devicePolicy);
        assertEquals(WEIGHTED_AVERAGE, result.effective().reduction());
        assertEquals(Set.of(REDUCTION_DEVICE), result.reasons());
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerFallback.resolve(requested, COMPLETE, 1,
                noFormat, devicePolicy));
        assertEquals(Set.of(REDUCTION_FORMAT), RhiSamplerFallback.resolve(requested, COMPLETE, 1, noFormat,
                new RhiSamplerFallback.Policy(Set.of(REDUCTION_FORMAT))).reasons());
    }

    @Test void reductionSupportIsIndependentOfWeightedAverageLinearFiltering() {
        var requested = REQUEST.withReduction(MAX);
        var caps = new RhiSamplerCapabilities(16, 2, false, false, SUPPORTED);
        var result = RhiSamplerFallback.resolve(requested, COMPLETE, 5, caps, RhiSamplerFallback.Policy.EXACT);
        assertSame(requested, result.effective());
        var constrained = new RhiSamplerCapabilities(4, 2, false, false, SUPPORTED);
        result = RhiSamplerFallback.resolve(requested, COMPLETE, 5, constrained, RhiSamplerFallback.Policy.ANISOTROPY_ONLY);
        assertEquals(MAX, result.effective().reduction());
        assertEquals(LINEAR, result.effective().minification());
        assertEquals(Set.of(ANISOTROPY_LIMIT), result.reasons());
    }

    @Test void averageFallbackNeedsItsOwnFormatFilterAdmission() {
        var request = RhiSamplerSpec.CLAMP_LINEAR.withReduction(MAX);
        var caps = new RhiSamplerCapabilities(1, 0, false, false, FORMAT_UNSUPPORTED);
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerFallback.resolve(request, COMPLETE, 1, caps,
                new RhiSamplerFallback.Policy(Set.of(REDUCTION_FORMAT))));
        var result = RhiSamplerFallback.resolve(request, COMPLETE, 1, caps,
                new RhiSamplerFallback.Policy(Set.of(REDUCTION_FORMAT, FORMAT_FILTERING)));
        assertEquals(WEIGHTED_AVERAGE, result.effective().reduction());
        assertEquals(NEAREST, result.effective().minification());
        assertEquals(Set.of(REDUCTION_FORMAT, FORMAT_FILTERING), result.reasons());
    }

    @Test void vulkanReductionRequiresEnabledFeatureAndActualMinmaxBit() {
        int bit = VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_MINMAX_BIT;
        assertEquals(DEVICE_UNAVAILABLE, RhiSamplerCapabilities.vkReductionSupport(false, bit, GpuFormat.R32_FLOAT));
        assertEquals(FORMAT_UNSUPPORTED, RhiSamplerCapabilities.vkReductionSupport(true,
                VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_LINEAR_BIT, GpuFormat.R32_FLOAT));
        assertEquals(SUPPORTED, RhiSamplerCapabilities.vkReductionSupport(true, bit, GpuFormat.R32_FLOAT));
        assertEquals(SUPPORTED, RhiSamplerCapabilities.vkReductionSupport(true, bit, GpuFormat.D32_FLOAT));
        assertEquals(FORMAT_UNSUPPORTED, RhiSamplerCapabilities.vkReductionSupport(true, bit, GpuFormat.D32_FLOAT_S8_UINT));
    }

    @Test void glReductionNeedsExtensionAndVerifiedFormatOrConservativeSubset() {
        assertEquals(DEVICE_UNAVAILABLE, RhiSamplerCapabilities.glReductionSupport(false, false,
                GL11C.GL_NONE, GpuFormat.R32_FLOAT, false));
        assertEquals(SUPPORTED, RhiSamplerCapabilities.glReductionSupport(true, false,
                GL11C.GL_NONE, GpuFormat.R32_FLOAT, false));
        assertEquals(FORMAT_UNSUPPORTED, RhiSamplerCapabilities.glReductionSupport(true, false,
                GL11C.GL_NONE, GpuFormat.RGBA8_UNORM, false));
        assertEquals(FORMAT_UNSUPPORTED, RhiSamplerCapabilities.glReductionSupport(true, false,
                GL11C.GL_NONE, GpuFormat.R32_FLOAT, true));
        assertEquals(FORMAT_UNSUPPORTED, RhiSamplerCapabilities.glReductionSupport(true, true,
                GL11C.GL_NONE, GpuFormat.R32_FLOAT, false));
        assertEquals(SUPPORTED, RhiSamplerCapabilities.glReductionSupport(true, true,
                GL43C.GL_FULL_SUPPORT, GpuFormat.RGBA8_UNORM, true));
        assertEquals(SUPPORTED, RhiSamplerCapabilities.glReductionSupport(true, true,
                GL43C.GL_CAVEAT_SUPPORT, GpuFormat.D32_FLOAT, false));
        assertEquals(FORMAT_UNSUPPORTED, RhiSamplerCapabilities.glReductionSupport(true, true,
                GL43C.GL_FULL_SUPPORT, GpuFormat.D32_FLOAT_S8_UINT, false));
    }

    @Test void cubicDeviceAndViewFallbackAreIndependentlyNegotiated() {
        var requested = new RhiSamplerSpec(REPEAT, MIRRORED_REPEAT, CUBIC, NEAREST, DISABLED);
        var noDevice = new RhiSamplerCapabilities(1, 0, true, false, DEVICE_UNAVAILABLE,
                RhiSamplerCapabilities.CubicSupport.DEVICE_UNAVAILABLE);
        var noView = new RhiSamplerCapabilities(1, 0, true, false, DEVICE_UNAVAILABLE,
                RhiSamplerCapabilities.CubicSupport.FORMAT_OR_VIEW_UNSUPPORTED);
        var devicePolicy = new RhiSamplerFallback.Policy(Set.of(CUBIC_DEVICE));
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerFallback.resolve(requested, BASE_LEVEL_ONLY, 1,
                noDevice, RhiSamplerFallback.Policy.EXACT));
        var result = RhiSamplerFallback.resolve(requested, BASE_LEVEL_ONLY, 1, noDevice, devicePolicy);
        assertEquals(LINEAR, result.effective().minification());
        assertEquals(NEAREST, result.effective().magnification());
        assertEquals(REPEAT, result.effective().u());
        assertEquals(MIRRORED_REPEAT, result.effective().v());
        assertEquals(Set.of(CUBIC_DEVICE), result.reasons());
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerFallback.resolve(requested, BASE_LEVEL_ONLY, 1,
                noView, devicePolicy));
        assertEquals(Set.of(CUBIC_FORMAT_OR_VIEW), RhiSamplerFallback.resolve(requested, BASE_LEVEL_ONLY, 1,
                noView, RhiSamplerFallback.Policy.QUALITY).reasons());
    }

    @Test void cubicFallbackToNearestRequiresSeparateFormatPermission() {
        var request = RhiSamplerSpec.uniform(CLAMP_TO_EDGE, CUBIC);
        var caps = new RhiSamplerCapabilities(1, 0, false, false);
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerFallback.resolve(request, BASE_LEVEL_ONLY, 1,
                caps, new RhiSamplerFallback.Policy(Set.of(CUBIC_DEVICE))));
        var result = RhiSamplerFallback.resolve(request, BASE_LEVEL_ONLY, 1, caps, RhiSamplerFallback.Policy.QUALITY);
        assertEquals(Set.of(CUBIC_DEVICE, FORMAT_FILTERING), result.reasons());
        assertEquals(RhiSamplerSpec.CLAMP_NEAREST, result.effective());
    }

    @Test void supportedCubicSurvivesIndependentLinearFallback() {
        var caps = new RhiSamplerCapabilities(1, 0, false, false, DEVICE_UNAVAILABLE,
                RhiSamplerCapabilities.CubicSupport.SUPPORTED);
        var cubic = RhiSamplerSpec.uniform(CLAMP_TO_EDGE, CUBIC);
        assertSame(cubic, RhiSamplerFallback.resolve(cubic, BASE_LEVEL_ONLY, 1, caps,
                RhiSamplerFallback.Policy.EXACT).effective());
        var mixed = new RhiSamplerSpec(CLAMP_TO_EDGE, CLAMP_TO_EDGE, CUBIC, LINEAR, LINEAR_LEVELS);
        var result = RhiSamplerFallback.resolve(mixed, COMPLETE, 4, caps, RhiSamplerFallback.Policy.QUALITY);
        assertEquals(CUBIC, result.effective().minification());
        assertEquals(NEAREST, result.effective().magnification());
        assertEquals(NEAREST_LEVEL, result.effective().mipmaps());
        assertEquals(Set.of(FORMAT_FILTERING), result.reasons());
    }

    @Test void cubicRequiresEnabledExtFormatBitAndActualViewSupport() {
        int bit = org.lwjgl.vulkan.EXTFilterCubic.VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_CUBIC_BIT_EXT;
        var format = GpuFormat.RGBA8_UNORM;
        var unsupported = RhiSamplerCapabilities.CubicSupport.FORMAT_OR_VIEW_UNSUPPORTED;
        assertEquals(RhiSamplerCapabilities.CubicSupport.DEVICE_UNAVAILABLE,
                RhiSamplerCapabilities.vkCubicSupport(RhiSamplerCapabilities.VulkanCubicPath.NONE, bit, true, format, true));
        assertEquals(unsupported, RhiSamplerCapabilities.vkCubicSupport(RhiSamplerCapabilities.VulkanCubicPath.EXT, 0, true, format, true));
        assertEquals(unsupported, RhiSamplerCapabilities.vkCubicSupport(RhiSamplerCapabilities.VulkanCubicPath.EXT, bit, false, format, true));
        assertEquals(unsupported, RhiSamplerCapabilities.vkCubicSupport(RhiSamplerCapabilities.VulkanCubicPath.EXT, bit, true, format, false));
        assertEquals(unsupported, RhiSamplerCapabilities.vkCubicSupport(RhiSamplerCapabilities.VulkanCubicPath.EXT, bit, true, GpuFormat.D32_FLOAT, true));
        assertEquals(RhiSamplerCapabilities.CubicSupport.SUPPORTED,
                RhiSamplerCapabilities.vkCubicSupport(RhiSamplerCapabilities.VulkanCubicPath.EXT, bit, true, format, true));
    }

    @Test void cubicExtensionSelectionUsesOnlyEnabledDeviceExtensions() {
        var none = RhiSamplerCapabilities.VulkanCubicPath.NONE;
        var img = RhiSamplerCapabilities.VulkanCubicPath.IMG;
        var ext = RhiSamplerCapabilities.VulkanCubicPath.EXT;
        assertEquals(none, RhiSamplerCapabilities.vkCubicPath(false, false));
        assertEquals(img, RhiSamplerCapabilities.vkCubicPath(false, true));
        assertEquals(ext, RhiSamplerCapabilities.vkCubicPath(true, false));
        assertEquals(ext, RhiSamplerCapabilities.vkCubicPath(true, true));
    }

    @Test void imgCubicDoesNotRequireExtViewQueryButStillRequiresSupported2dColorFormat() {
        var img = RhiSamplerCapabilities.VulkanCubicPath.IMG;
        var ext = RhiSamplerCapabilities.VulkanCubicPath.EXT;
        int bit = org.lwjgl.vulkan.EXTFilterCubic.VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_CUBIC_BIT_EXT;
        var supported = RhiSamplerCapabilities.CubicSupport.SUPPORTED;
        var unsupported = RhiSamplerCapabilities.CubicSupport.FORMAT_OR_VIEW_UNSUPPORTED;
        assertEquals(supported, RhiSamplerCapabilities.vkCubicSupport(img, bit, true, GpuFormat.RGBA8_UNORM, false));
        assertEquals(unsupported, RhiSamplerCapabilities.vkCubicSupport(img, 0, true, GpuFormat.RGBA8_UNORM, false));
        assertEquals(unsupported, RhiSamplerCapabilities.vkCubicSupport(img, bit, false, GpuFormat.RGBA8_UNORM, false));
        assertEquals(unsupported, RhiSamplerCapabilities.vkCubicSupport(img, bit, true, GpuFormat.D32_FLOAT, false));
        assertEquals(unsupported, RhiSamplerCapabilities.vkCubicSupport(ext, bit, true, GpuFormat.RGBA8_UNORM, false));
        assertEquals(org.lwjgl.vulkan.IMGFilterCubic.VK_FILTER_CUBIC_IMG,
                RhiSamplerBackend.vkFilter(CUBIC));
    }

    @Test void selectableCubicWeightsNeedSeparatePermissionToChangeKernel() {
        var requested = RhiSamplerSpec.uniform(CLAMP_TO_EDGE, CUBIC)
                .withCubicWeights(RhiSamplerSpec.CubicWeights.B_SPLINE);
        var cubicOnly = new RhiSamplerCapabilities(1, 0, true, false, DEVICE_UNAVAILABLE,
                RhiSamplerCapabilities.CubicSupport.SUPPORTED);
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerFallback.resolve(requested, BASE_LEVEL_ONLY, 1,
                cubicOnly, RhiSamplerFallback.Policy.EXACT));
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerFallback.resolve(requested, BASE_LEVEL_ONLY, 1,
                cubicOnly, RhiSamplerFallback.Policy.QUALITY));
        var result = RhiSamplerFallback.resolve(requested, BASE_LEVEL_ONLY, 1, cubicOnly,
                new RhiSamplerFallback.Policy(Set.of(CUBIC_WEIGHTS_DEVICE)));
        assertEquals(CUBIC, result.effective().minification());
        assertEquals(RhiSamplerSpec.CubicWeights.CATMULL_ROM, result.effective().cubicWeights());
        assertEquals(Set.of(CUBIC_WEIGHTS_DEVICE), result.reasons());
    }

    @Test void cubicWeightsSurviveUnrelatedFallbackAndAreClearedOnlyWhenCubicIsLost() {
        var requested = new RhiSamplerSpec(CLAMP_TO_EDGE, REPEAT, CUBIC, LINEAR, LINEAR_LEVELS)
                .withCubicWeights(RhiSamplerSpec.CubicWeights.MITCHELL_NETRAVALI);
        var weighted = new RhiSamplerCapabilities(1, 0, false, false, DEVICE_UNAVAILABLE,
                RhiSamplerCapabilities.CubicSupport.SUPPORTED, false,
                RhiSamplerCapabilities.CustomBorderSupport.DEVICE_UNAVAILABLE, true);
        var result = RhiSamplerFallback.resolve(requested, COMPLETE, 3, weighted, RhiSamplerFallback.Policy.QUALITY);
        assertEquals(CUBIC, result.effective().minification());
        assertEquals(NEAREST, result.effective().magnification());
        assertEquals(requested.cubicWeights(), result.effective().cubicWeights());
        assertEquals(Set.of(FORMAT_FILTERING), result.reasons());
        var noCubic = new RhiSamplerCapabilities(1, 0, true, false);
        result = RhiSamplerFallback.resolve(requested, COMPLETE, 3, noCubic, RhiSamplerFallback.Policy.QUALITY);
        assertEquals(LINEAR, result.effective().minification());
        assertEquals(RhiSamplerSpec.CubicWeights.CATMULL_ROM, result.effective().cubicWeights());
        assertEquals(Set.of(CUBIC_DEVICE), result.reasons());
    }

    @Test void mirrorClampFallbackRequiresExplicitAddressLossPermission() {
        var requested = new RhiSamplerSpec(MIRROR_CLAMP_TO_EDGE, REPEAT, MIRROR_CLAMP_TO_EDGE,
                LINEAR, NEAREST, DISABLED, RhiSamplerSpec.Lod.DEFAULT, 1);
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerFallback.resolve(requested, BASE_LEVEL_ONLY, 1,
                FULL, RhiSamplerFallback.Policy.EXACT));
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerFallback.resolve(requested, BASE_LEVEL_ONLY, 1,
                FULL, RhiSamplerFallback.Policy.QUALITY));
        var resolved = RhiSamplerFallback.resolve(requested, BASE_LEVEL_ONLY, 1, FULL,
                new RhiSamplerFallback.Policy(Set.of(MIRROR_CLAMP_DEVICE)));
        assertEquals(Set.of(MIRROR_CLAMP_DEVICE), resolved.reasons());
        assertEquals(CLAMP_TO_EDGE, resolved.effective().u());
        assertEquals(REPEAT, resolved.effective().v());
        assertEquals(CLAMP_TO_EDGE, resolved.effective().w());
        var caps = new RhiSamplerCapabilities(1, 0, true, false, DEVICE_UNAVAILABLE,
                RhiSamplerCapabilities.CubicSupport.DEVICE_UNAVAILABLE, true,
                RhiSamplerCapabilities.CustomBorderSupport.DEVICE_UNAVAILABLE);
        assertSame(requested, RhiSamplerFallback.resolve(requested, BASE_LEVEL_ONLY, 1, caps,
                RhiSamplerFallback.Policy.EXACT).effective());
    }

    @Test void unsupportedCustomBorderNeverTurnsIntoAnInventedColor() {
        var spec = RhiSamplerSpec.uniform(CLAMP_TO_BORDER, LINEAR)
                .withBorderColor(RhiSamplerSpec.BorderColor.rgba(.2f, .4f, .8f, 1f));
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerFallback.resolve(spec, BASE_LEVEL_ONLY, 1,
                FULL, RhiSamplerFallback.Policy.QUALITY));
        var caps = new RhiSamplerCapabilities(1, 0, false, false, DEVICE_UNAVAILABLE,
                RhiSamplerCapabilities.CubicSupport.DEVICE_UNAVAILABLE, true,
                RhiSamplerCapabilities.CustomBorderSupport.SUPPORTED);
        var result = RhiSamplerFallback.resolve(spec, BASE_LEVEL_ONLY, 1, caps, RhiSamplerFallback.Policy.QUALITY);
        assertEquals(NEAREST, result.effective().minification());
        assertEquals(spec.borderColor(), result.effective().borderColor());
        assertEquals(Set.of(FORMAT_FILTERING), result.reasons());
    }

    @Test void customBorderAdmissionRequiresEnabledFeatureAndExactNormalized2DFormat() {
        var supported = RhiSamplerCapabilities.CustomBorderSupport.SUPPORTED;
        var unsupported = RhiSamplerCapabilities.CustomBorderSupport.FORMAT_OR_VIEW_UNSUPPORTED;
        assertEquals(supported, RhiSamplerCapabilities.customBorderSupport(true, GpuFormat.RGBA8_UNORM, true));
        assertEquals(unsupported, RhiSamplerCapabilities.customBorderSupport(true, GpuFormat.RGBA8_UNORM, false));
        assertEquals(unsupported, RhiSamplerCapabilities.customBorderSupport(true, GpuFormat.D32_FLOAT, true));
        assertEquals(RhiSamplerCapabilities.CustomBorderSupport.DEVICE_UNAVAILABLE,
                RhiSamplerCapabilities.customBorderSupport(false, GpuFormat.RGBA8_UNORM, true));
    }
}
