/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.GpuFormat;
import org.junit.jupiter.api.Test;
import org.lwjgl.opengl.ARBTextureFilterMinmax;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL13C;
import org.lwjgl.opengl.GL14C;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkDebugUtilsObjectNameInfoEXT;
import org.lwjgl.vulkan.VkSamplerCreateInfo;
import org.lwjgl.vulkan.VkSamplerReductionModeCreateInfo;

import static combatant.client.render.engine.rhi.resource.RhiSamplerSpec.Address.*;
import static combatant.client.render.engine.rhi.resource.RhiSamplerSpec.Filter.*;
import static combatant.client.render.engine.rhi.resource.RhiSamplerSpec.Mipmaps.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.vulkan.VK10.*;
import static org.lwjgl.vulkan.VK12.*;
import static combatant.client.render.engine.rhi.resource.RhiSamplerSpec.Reduction.*;

final class RhiSamplerSpecTest {
    private static RhiSamplerSpec spec(RhiSamplerSpec.Mipmaps mipmaps, RhiSamplerSpec.Lod lod, int anisotropy) {
        return new RhiSamplerSpec(MIRRORED_REPEAT, REPEAT, CLAMP_TO_EDGE, LINEAR, NEAREST,
                mipmaps, lod, anisotropy);
    }

    @Test
    void glUsesEveryNativeMinificationMode() {
        assertEquals(GL11C.GL_NEAREST, RhiSamplerBackend.glMinFilter(NEAREST, DISABLED));
        assertEquals(GL11C.GL_LINEAR, RhiSamplerBackend.glMinFilter(LINEAR, DISABLED));
        assertEquals(GL11C.GL_NEAREST_MIPMAP_NEAREST, RhiSamplerBackend.glMinFilter(NEAREST, NEAREST_LEVEL));
        assertEquals(GL11C.GL_LINEAR_MIPMAP_NEAREST, RhiSamplerBackend.glMinFilter(LINEAR, NEAREST_LEVEL));
        assertEquals(GL11C.GL_NEAREST_MIPMAP_LINEAR, RhiSamplerBackend.glMinFilter(NEAREST, LINEAR_LEVELS));
        assertEquals(GL11C.GL_LINEAR_MIPMAP_LINEAR, RhiSamplerBackend.glMinFilter(LINEAR, LINEAR_LEVELS));
    }

    @Test
    void bothBackendsUseNativeAddressModes() {
        assertEquals(GL12C.GL_CLAMP_TO_EDGE, RhiSamplerBackend.glAddress(CLAMP_TO_EDGE));
        assertEquals(GL11C.GL_REPEAT, RhiSamplerBackend.glAddress(REPEAT));
        assertEquals(GL14C.GL_MIRRORED_REPEAT, RhiSamplerBackend.glAddress(MIRRORED_REPEAT));
        assertEquals(VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE, RhiSamplerBackend.vkAddress(CLAMP_TO_EDGE));
        assertEquals(VK_SAMPLER_ADDRESS_MODE_REPEAT, RhiSamplerBackend.vkAddress(REPEAT));
        assertEquals(VK_SAMPLER_ADDRESS_MODE_MIRRORED_REPEAT, RhiSamplerBackend.vkAddress(MIRRORED_REPEAT));
    }

    @Test
    void borderUsesNativeAddressAndNumericFormat() {
        assertEquals(GL13C.GL_CLAMP_TO_BORDER, RhiSamplerBackend.glAddress(CLAMP_TO_BORDER));
        assertEquals(VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_BORDER, RhiSamplerBackend.vkAddress(CLAMP_TO_BORDER));
        assertEquals(RhiSamplerBackend.BorderType.FLOAT, RhiSamplerBackend.borderType(GpuFormat.RGBA8_UNORM));
        assertEquals(RhiSamplerBackend.BorderType.FLOAT, RhiSamplerBackend.borderType(GpuFormat.D32_FLOAT));
        assertEquals(RhiSamplerBackend.BorderType.UNSIGNED_INTEGER, RhiSamplerBackend.borderType(GpuFormat.RGB10A2_UINT));
        assertEquals(RhiSamplerBackend.BorderType.SIGNED_INTEGER, RhiSamplerBackend.borderType(GpuFormat.R32_SINT));
        assertEquals(VK_BORDER_COLOR_INT_OPAQUE_WHITE, RhiSamplerBackend.vkBorder(RhiSamplerSpec.BorderColor.OPAQUE_WHITE,
                RhiSamplerBackend.BorderType.SIGNED_INTEGER));
        assertEquals(VK_BORDER_COLOR_FLOAT_OPAQUE_BLACK, RhiSamplerBackend.vkBorder(RhiSamplerSpec.BorderColor.OPAQUE_BLACK,
                RhiSamplerBackend.BorderType.FLOAT));
        assertThrows(UnsupportedOperationException.class, () -> RhiSamplerBackend.borderType(GpuFormat.D32_FLOAT_S8_UINT));
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerSpec.CLAMP_LINEAR.withBorderColor(RhiSamplerSpec.BorderColor.OPAQUE_WHITE));
    }

    @Test
    void allComparisonFunctionsMapToNativeConstants() {
        var comparisons = RhiSamplerSpec.Comparison.values();
        int[] gl = {GL11C.GL_ALWAYS, GL11C.GL_NEVER, GL11C.GL_LESS, GL11C.GL_EQUAL, GL11C.GL_LEQUAL,
                GL11C.GL_GREATER, GL11C.GL_NOTEQUAL, GL11C.GL_GEQUAL, GL11C.GL_ALWAYS};
        int[] vk = {VK_COMPARE_OP_ALWAYS, VK_COMPARE_OP_NEVER, VK_COMPARE_OP_LESS, VK_COMPARE_OP_EQUAL,
                VK_COMPARE_OP_LESS_OR_EQUAL, VK_COMPARE_OP_GREATER, VK_COMPARE_OP_NOT_EQUAL,
                VK_COMPARE_OP_GREATER_OR_EQUAL, VK_COMPARE_OP_ALWAYS};
        for (int i = 0; i < comparisons.length; i++) {
            assertEquals(gl[i], RhiSamplerBackend.glCompare(comparisons[i]));
            assertEquals(vk[i], RhiSamplerBackend.vkCompare(comparisons[i]));
        }
    }

    @Test
    void vulkanNativeStructRetainsBorderAndComparisonIndependently() {
        var shadow = new RhiSamplerSpec(CLAMP_TO_BORDER, CLAMP_TO_EDGE, REPEAT, LINEAR, LINEAR,
                NEAREST_LEVEL, new RhiSamplerSpec.Lod(0, 0, 3), 1,
                RhiSamplerSpec.BorderColor.OPAQUE_WHITE, RhiSamplerSpec.Comparison.LESS_OR_EQUAL);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var info = VkSamplerCreateInfo.calloc(stack).sType$Default();
            RhiSamplerBackend.configureVulkanState(info, shadow, RhiSamplerBackend.BorderType.FLOAT);
            assertTrue(info.compareEnable());
            assertEquals(VK_COMPARE_OP_LESS_OR_EQUAL, info.compareOp());
            assertEquals(VK_BORDER_COLOR_FLOAT_OPAQUE_WHITE, info.borderColor());
            assertEquals(VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_BORDER, info.addressModeU());
            assertEquals(VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE, info.addressModeV());
            assertEquals(VK_SAMPLER_ADDRESS_MODE_REPEAT, info.addressModeW());
            assertEquals(VK_SAMPLER_MIPMAP_MODE_NEAREST, info.mipmapMode());
            assertEquals(3f, info.maxLod());
            RhiSamplerBackend.configureVulkanState(info, shadow.withComparison(RhiSamplerSpec.Comparison.DISABLED),
                    RhiSamplerBackend.BorderType.FLOAT);
            assertFalse(info.compareEnable());
        }
    }

    @Test
    void vulkanMipFilterIsIndependentOfMaximumLod() {
        assertEquals(VK_SAMPLER_MIPMAP_MODE_NEAREST, RhiSamplerBackend.vkMipMode(DISABLED));
        assertEquals(VK_SAMPLER_MIPMAP_MODE_NEAREST, RhiSamplerBackend.vkMipMode(NEAREST_LEVEL));
        assertEquals(VK_SAMPLER_MIPMAP_MODE_LINEAR, RhiSamplerBackend.vkMipMode(LINEAR_LEVELS));
        assertEquals(0.25f, RhiSamplerBackend.vkMaxLod(RhiSamplerSpec.CLAMP_LINEAR));
        assertEquals(0.1f, RhiSamplerBackend.vkMaxLod(spec(LINEAR_LEVELS, new RhiSamplerSpec.Lod(0, 0, 0.1f), 1)));
        assertEquals(3.75f, RhiSamplerBackend.vkMaxLod(spec(NEAREST_LEVEL, new RhiSamplerSpec.Lod(-0.5f, 1, 3.75f), 1)));
    }

    @Test
    void sampledMipRangesRemainBounded() {
        assertDoesNotThrow(() -> SamplerCache.requireMipRange(2, 3, 5));
        assertThrows(IllegalArgumentException.class, () -> SamplerCache.requireMipRange(2, Integer.MAX_VALUE, 5));
    }

    @Test
    void invalidBiasAndDisabledMipOptionsReject() {
        assertDoesNotThrow(() -> RhiSamplerBackend.requireBiasLimit(-2f, 2f));
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerBackend.requireBiasLimit(2.01f, 2f));
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerBackend.requireBiasLimit(0, Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> spec(DISABLED, RhiSamplerSpec.Lod.DEFAULT, 2));
        assertThrows(IllegalArgumentException.class, () -> spec(DISABLED, new RhiSamplerSpec.Lod(1, 0, 5), 1));
        assertThrows(IllegalArgumentException.class, () -> new RhiSamplerSpec.Lod(0, 4, 3));
    }

    @Test void reductionStateIsIndependentOfFiltersAndPartOfDescriptorIdentity() {
        var avg = spec(LINEAR_LEVELS, RhiSamplerSpec.Lod.DEFAULT, 4);
        var min = avg.withReduction(MIN);
        var max = avg.withReduction(MAX);
        assertEquals(WEIGHTED_AVERAGE, avg.reduction());
        assertNotEquals(min, max);
        assertNotEquals(avg, min);
        assertEquals(MIN, min.withMaxAnisotropy(2).reduction());
        assertEquals(avg, min.withReduction(WEIGHTED_AVERAGE));
        assertThrows(IllegalArgumentException.class, () -> min.withComparison(RhiSamplerSpec.Comparison.LESS));
        assertThrows(IllegalArgumentException.class, () -> avg.withComparison(RhiSamplerSpec.Comparison.ALWAYS).withReduction(MAX));
        assertEquals(ARBTextureFilterMinmax.GL_WEIGHTED_AVERAGE_ARB, RhiSamplerBackend.glReduction(WEIGHTED_AVERAGE));
        assertEquals(GL14C.GL_MIN, RhiSamplerBackend.glReduction(MIN));
        assertEquals(GL14C.GL_MAX, RhiSamplerBackend.glReduction(MAX));
        assertEquals(VK_SAMPLER_REDUCTION_MODE_WEIGHTED_AVERAGE, RhiSamplerBackend.vkReduction(WEIGHTED_AVERAGE));
    }

    @Test void vulkanReductionIsChainedToActualNativeCreateInfoAndAverageNeedsNoExtension() {
        var spec = RhiSamplerSpec.CLAMP_LINEAR;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var average = VkSamplerCreateInfo.calloc(stack).sType$Default();
            RhiSamplerBackend.configureVulkanState(average, spec, RhiSamplerBackend.BorderType.FLOAT);
            assertEquals(0L, average.pNext());
            for (var mode : new RhiSamplerSpec.Reduction[]{MIN, MAX}) {
                var info = VkSamplerCreateInfo.calloc(stack).sType$Default();
                RhiSamplerBackend.configureVulkanState(info, spec.withReduction(mode), RhiSamplerBackend.BorderType.FLOAT);
                assertNotEquals(0L, info.pNext());
                var reduction = VkSamplerReductionModeCreateInfo.create(info.pNext());
                assertEquals(VK_STRUCTURE_TYPE_SAMPLER_REDUCTION_MODE_CREATE_INFO, reduction.sType());
                assertEquals(mode == MIN ? VK_SAMPLER_REDUCTION_MODE_MIN : VK_SAMPLER_REDUCTION_MODE_MAX,
                        reduction.reductionMode());
                assertEquals(0L, reduction.pNext());
                assertFalse(info.compareEnable());
            }
        }
    }

    @Test void vulkanReductionPreservesOtherNativeNodesAndRejectsDuplicateOperators() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var info = VkSamplerCreateInfo.calloc(stack).sType$Default();
            var name = VkDebugUtilsObjectNameInfoEXT.calloc(stack).sType$Default();
            info.pNext(name.address());
            var max = RhiSamplerSpec.CLAMP_LINEAR.withReduction(MAX);
            RhiSamplerBackend.configureVulkanState(info, max, RhiSamplerBackend.BorderType.FLOAT);
            var reduction = VkSamplerReductionModeCreateInfo.create(info.pNext());
            assertEquals(name.address(), reduction.pNext());
            assertThrows(IllegalStateException.class, () -> RhiSamplerBackend.configureVulkanState(info,
                    max, RhiSamplerBackend.BorderType.FLOAT));
            assertThrows(IllegalStateException.class, () -> RhiSamplerBackend.configureVulkanState(info,
                    RhiSamplerSpec.CLAMP_LINEAR, RhiSamplerBackend.BorderType.FLOAT));
        }
    }

    @Test void cubicUsesNativeVulkanFilterAndRejectsGlLowering() {
        int cubic = org.lwjgl.vulkan.EXTFilterCubic.VK_FILTER_CUBIC_EXT;
        assertEquals(cubic, RhiSamplerBackend.vkFilter(CUBIC));
        assertThrows(UnsupportedOperationException.class, () -> RhiSamplerBackend.glMinFilter(CUBIC, DISABLED));
        var spec = new RhiSamplerSpec(REPEAT, MIRRORED_REPEAT, CUBIC, LINEAR, NEAREST_LEVEL);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var info = VkSamplerCreateInfo.calloc(stack).sType$Default();
            RhiSamplerBackend.configureVulkanState(info, spec, RhiSamplerBackend.BorderType.FLOAT);
            assertEquals(cubic, info.minFilter());
            assertEquals(VK_FILTER_LINEAR, info.magFilter());
            assertEquals(VK_SAMPLER_MIPMAP_MODE_NEAREST, info.mipmapMode());
            assertFalse(info.anisotropyEnable());
            assertFalse(info.compareEnable());
        }
    }

    @Test void cubicRejectsUnimplementedCombinationsRatherThanDroppingSemantics() {
        var spec = new RhiSamplerSpec(CLAMP_TO_EDGE, CLAMP_TO_EDGE, CUBIC, CUBIC, LINEAR_LEVELS);
        assertThrows(IllegalArgumentException.class, () -> spec.withMaxAnisotropy(4));
        assertThrows(IllegalArgumentException.class, () -> spec.withComparison(RhiSamplerSpec.Comparison.LESS));
        assertThrows(IllegalArgumentException.class, () -> spec.withReduction(MIN));
    }

    @Test void cubicWeightsArePartOfTheSamplerValueContract() {
        var cubic = RhiSamplerSpec.uniform(CLAMP_TO_BORDER, CUBIC);
        assertEquals(RhiSamplerSpec.CubicWeights.CATMULL_ROM, cubic.cubicWeights());
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerSpec.CLAMP_LINEAR
                .withCubicWeights(RhiSamplerSpec.CubicWeights.B_SPLINE));
        var spline = cubic.withCubicWeights(RhiSamplerSpec.CubicWeights.B_SPLINE);
        assertNotEquals(cubic, spline);
        assertEquals(spline.cubicWeights(), spline.withBorderColor(RhiSamplerSpec.BorderColor.OPAQUE_WHITE).cubicWeights());
        assertEquals(cubic, spline.withCubicWeights(RhiSamplerSpec.CubicWeights.CATMULL_ROM));
    }

    @Test void selectableWeightsUseNativeQcomStructAndPreserveExistingChain() {
        var cubic = RhiSamplerSpec.uniform(CLAMP_TO_BORDER, CUBIC);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var defaultInfo = VkSamplerCreateInfo.calloc(stack).sType$Default();
            RhiSamplerBackend.configureVulkanState(defaultInfo, cubic, RhiSamplerBackend.BorderType.FLOAT);
            assertEquals(0L, defaultInfo.pNext());
            var foreign = VkDebugUtilsObjectNameInfoEXT.calloc(stack).sType$Default();
            var modes = new RhiSamplerSpec.CubicWeights[]{RhiSamplerSpec.CubicWeights.ZERO_TANGENT_CARDINAL,
                    RhiSamplerSpec.CubicWeights.B_SPLINE, RhiSamplerSpec.CubicWeights.MITCHELL_NETRAVALI};
            int[] nativeModes = {org.lwjgl.vulkan.QCOMFilterCubicWeights.VK_CUBIC_FILTER_WEIGHTS_ZERO_TANGENT_CARDINAL_QCOM,
                    org.lwjgl.vulkan.QCOMFilterCubicWeights.VK_CUBIC_FILTER_WEIGHTS_B_SPLINE_QCOM,
                    org.lwjgl.vulkan.QCOMFilterCubicWeights.VK_CUBIC_FILTER_WEIGHTS_MITCHELL_NETRAVALI_QCOM};
            for (int i = 0; i < modes.length; i++) {
                var info = VkSamplerCreateInfo.calloc(stack).sType$Default().pNext(foreign.address());
                var spec = cubic.withCubicWeights(modes[i]);
                RhiSamplerBackend.configureVulkanState(info, spec, RhiSamplerBackend.BorderType.FLOAT);
                var weights = org.lwjgl.vulkan.VkSamplerCubicWeightsCreateInfoQCOM.create(info.pNext());
                assertEquals(nativeModes[i], weights.cubicWeights());
                assertEquals(foreign.address(), weights.pNext());
                assertThrows(IllegalStateException.class, () -> RhiSamplerBackend.configureVulkanState(info, spec,
                        RhiSamplerBackend.BorderType.FLOAT));
            }
        }
    }

    @Test void mirrorClampUsesActualNativeEnumsAndIsNotPeriodic() {
        assertEquals(org.lwjgl.opengl.GL44C.GL_MIRROR_CLAMP_TO_EDGE, RhiSamplerBackend.glAddress(MIRROR_CLAMP_TO_EDGE));
        assertEquals(VK_SAMPLER_ADDRESS_MODE_MIRROR_CLAMP_TO_EDGE, RhiSamplerBackend.vkAddress(MIRROR_CLAMP_TO_EDGE));
        assertFalse(MIRROR_CLAMP_TO_EDGE.periodic());
        assertTrue(MIRRORED_REPEAT.periodic());
    }

    @Test void customBorderIsValueTypedAndFixedColorsNeedNoExtension() {
        var a = RhiSamplerSpec.BorderColor.rgba(.25f, .5f, .75f, 1f);
        var b = RhiSamplerSpec.BorderColor.rgba(.25f, .5f, .75f, 1f);
        assertEquals(a, b);
        assertSame(RhiSamplerSpec.BorderColor.TRANSPARENT_BLACK, RhiSamplerSpec.BorderColor.rgba(-0f, 0f, 0f, 0f));
        assertSame(RhiSamplerSpec.BorderColor.OPAQUE_BLACK, RhiSamplerSpec.BorderColor.rgba(0f, 0f, 0f, 1f));
        assertSame(RhiSamplerSpec.BorderColor.OPAQUE_WHITE, RhiSamplerSpec.BorderColor.rgba(1f, 1f, 1f, 1f));
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerSpec.BorderColor.rgba(2f, 0f, 0f, 1f));
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerSpec.BorderColor.rgba(0f, Float.NaN, 0f, 1f));
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerSpec.CLAMP_LINEAR.withBorderColor(a));
        var sampler = RhiSamplerSpec.uniform(CLAMP_TO_BORDER, LINEAR).withBorderColor(a);
        assertSame(sampler, sampler.withBorderColor(b));
    }

    @Test void nativeCustomBorderStructRetainsReductionAndForeignPNext() {
        var spec = RhiSamplerSpec.uniform(CLAMP_TO_BORDER, LINEAR)
                .withBorderColor(RhiSamplerSpec.BorderColor.rgba(.25f, .5f, .75f, 1f)).withReduction(MAX);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var foreign = VkDebugUtilsObjectNameInfoEXT.calloc(stack).sType$Default();
            var info = VkSamplerCreateInfo.calloc(stack).sType$Default().pNext(foreign.address());
            RhiSamplerBackend.configureVulkanState(info, spec, RhiSamplerBackend.BorderType.FLOAT);
            assertEquals(org.lwjgl.vulkan.EXTCustomBorderColor.VK_BORDER_COLOR_FLOAT_CUSTOM_EXT, info.borderColor());
            var reduction = VkSamplerReductionModeCreateInfo.create(info.pNext());
            assertEquals(VK_SAMPLER_REDUCTION_MODE_MAX, reduction.reductionMode());
            var border = org.lwjgl.vulkan.VkSamplerCustomBorderColorCreateInfoEXT.create(reduction.pNext());
            assertEquals(VK_FORMAT_R8G8B8A8_UNORM, border.format());
            assertEquals(.25f, border.customBorderColor().float32(0));
            assertEquals(.5f, border.customBorderColor().float32(1));
            assertEquals(.75f, border.customBorderColor().float32(2));
            assertEquals(1f, border.customBorderColor().float32(3));
            assertEquals(foreign.address(), border.pNext());
            assertThrows(IllegalStateException.class, () -> RhiSamplerBackend.configureVulkanState(info, spec,
                    RhiSamplerBackend.BorderType.FLOAT));
        }
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerBackend.vkBorder(spec.borderColor(),
                RhiSamplerBackend.BorderType.UNSIGNED_INTEGER));
    }

    @Test void customBorderReservationsArePerDeviceAndRemainOccupiedUntilReleased() {
        var first = new RhiCustomBorderBudget(1);
        var second = new RhiCustomBorderBudget(1);
        first.reserve(); second.reserve();
        assertEquals(1L, first.live());
        assertThrows(IllegalStateException.class, first::reserve);
        first.release();
        first.reserve();
        assertEquals(1L, second.live());
        first.release(); second.release();
        assertThrows(IllegalStateException.class, first::release);
        assertThrows(IllegalStateException.class, new RhiCustomBorderBudget(0)::reserve);
    }
}
