/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.GpuFormat;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.vulkan.VK10.*;
import static org.lwjgl.opengl.GL43C.GL_FULL_SUPPORT;
import static org.lwjgl.opengl.GL43C.GL_CAVEAT_SUPPORT;

class RhiNativeMipmapsTest {
    @Test void nativePathsAllocateFullRectangularAndNpotPyramids() {
        for (var path : new RhiNativeMipmaps.Path[]{RhiNativeMipmaps.Path.GL_DSA,
                RhiNativeMipmaps.Path.GL_BOUND, RhiNativeMipmaps.Path.VULKAN_BLIT}) {
            for (int[] extent : new int[][]{{8, 2, 4}, {2, 8, 4}, {7, 3, 3}, {1, 16, 5}}) {
                var plan = RhiNativeMipmaps.select(extent[0], extent[1], path, RhiSamplerFallback.Policy.EXACT);
                assertEquals(path, plan.path());
                assertEquals(extent[2], plan.levels());
                assertEquals(SamplerCache.MipChain.COMPLETE, plan.chain());
            }
        }
    }

    @Test void missingGenerationRequiresExplicitBaseLevelFallback() {
        assertThrows(UnsupportedOperationException.class, () -> RhiNativeMipmaps.select(8, 2,
                RhiNativeMipmaps.Path.NONE, RhiSamplerFallback.Policy.EXACT));
        assertThrows(UnsupportedOperationException.class, () -> RhiNativeMipmaps.select(8, 2,
                RhiNativeMipmaps.Path.NONE, RhiSamplerFallback.Policy.ANISOTROPY_ONLY));
        var plan = RhiNativeMipmaps.select(8, 2, RhiNativeMipmaps.Path.NONE, RhiSamplerFallback.Policy.QUALITY);
        assertEquals(1, plan.levels());
        assertEquals(RhiNativeMipmaps.Path.NONE, plan.path());
        assertEquals(SamplerCache.MipChain.BASE_LEVEL_ONLY, plan.chain());
    }

    @Test void aSinglePixelOrExplicitBaseOnlyCopyDoNotRequireGeneration() {
        for (var plan : new RhiNativeMipmaps.Plan[]{
                RhiNativeMipmaps.select(1, 1, RhiNativeMipmaps.Path.NONE, RhiSamplerFallback.Policy.EXACT),
                RhiNativeMipmaps.selectResident(8, 2, 1, false, RhiNativeMipmaps.Path.NONE, 1, RhiSamplerFallback.Policy.EXACT)}) {
            assertEquals(1, plan.levels());
            assertEquals(RhiNativeMipmaps.Path.NONE, plan.path());
            assertEquals(SamplerCache.MipChain.COMPLETE, plan.chain());
        }
    }

    @Test void vulkanLinearBlitRequiresAllThreeFormatFeatures() {
        int src = VK_FORMAT_FEATURE_BLIT_SRC_BIT;
        int dst = VK_FORMAT_FEATURE_BLIT_DST_BIT;
        int linear = VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_LINEAR_BIT;
        assertTrue(RhiNativeMipmaps.supportsVulkanBlit(src | dst | linear));
        assertFalse(RhiNativeMipmaps.supportsVulkanBlit(src | dst));
        assertFalse(RhiNativeMipmaps.supportsVulkanBlit(src | linear));
        assertFalse(RhiNativeMipmaps.supportsVulkanBlit(dst | linear));
    }
    @Test void residentFormatsPreserveNormalizedAndHdrColorButRejectIntegerAndDepth() {
        for (GpuFormat format : new GpuFormat[]{GpuFormat.R8_UNORM, GpuFormat.RG8_UNORM,
                GpuFormat.RGBA8_UNORM, GpuFormat.RGBA16_UNORM, GpuFormat.R16_FLOAT,
                GpuFormat.RG16_FLOAT, GpuFormat.RGBA16_FLOAT, GpuFormat.RGBA32_FLOAT,
                GpuFormat.RGB10A2_UNORM}) assertTrue(RhiNativeMipmaps.residentFormat(format));
        for (GpuFormat format : new GpuFormat[]{GpuFormat.RGBA8_UINT, GpuFormat.RGBA32_SINT,
                GpuFormat.RGBA8_SNORM, GpuFormat.RGB16_FLOAT, GpuFormat.D32_FLOAT, GpuFormat.S8_UINT})
            assertFalse(RhiNativeMipmaps.residentFormat(format));
    }

    @Test void imageAdmissionIsIndependentOfLinearBlitSupport() {
        int required = VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT | VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BIT;
        assertTrue(RhiNativeMipmaps.supportsVulkanResidency(required));
        assertFalse(RhiNativeMipmaps.supportsVulkanResidency(VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT));
        assertFalse(RhiNativeMipmaps.supportsVulkanResidency(VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BIT));
        assertFalse(RhiNativeMipmaps.supportsVulkanBlit(required));
        assertTrue(RhiNativeMipmaps.glOperationSupported(GL_FULL_SUPPORT));
        assertTrue(RhiNativeMipmaps.glOperationSupported(GL_CAVEAT_SUPPORT));
        assertFalse(RhiNativeMipmaps.glOperationSupported(0));
    }

    @Test void generatedImageLimitRequiresExplicitFallbackButPreparedLevelsAreNeverDropped() {
        var path = RhiNativeMipmaps.Path.VULKAN_BLIT;
        var exact = RhiSamplerFallback.Policy.EXACT;
        var quality = RhiSamplerFallback.Policy.QUALITY;
        assertEquals(4, RhiNativeMipmaps.selectResident(8, 2, 1, true, path, 4, exact).levels());
        assertThrows(UnsupportedOperationException.class, () -> RhiNativeMipmaps.selectResident(
                8, 2, 1, true, path, 3, exact));
        var fallback = RhiNativeMipmaps.selectResident(8, 2, 1, true, path, 3, quality);
        assertEquals(1, fallback.levels());
        assertEquals(SamplerCache.MipChain.BASE_LEVEL_ONLY, fallback.chain());
        var prepared = RhiNativeMipmaps.selectResident(8, 2, 3, false,
                RhiNativeMipmaps.Path.NONE, 3, exact);
        assertEquals(3, prepared.levels());
        assertEquals(SamplerCache.MipChain.COMPLETE, prepared.chain());
        assertThrows(UnsupportedOperationException.class, () -> RhiNativeMipmaps.selectResident(
                8, 2, 3, false, path, 2, quality));
    }

    @Test void preparedAndGeneratedPyramidsSupportBaseOnlyAndMipmappedSiblingSamplers() {
        var prepared = RhiNativeMipmaps.selectResident(8, 2, 4, false,
                RhiNativeMipmaps.Path.NONE, 4, RhiSamplerFallback.Policy.EXACT);
        var generated = RhiNativeMipmaps.selectResident(8, 2, 1, true,
                RhiNativeMipmaps.Path.VULKAN_BLIT, 4, RhiSamplerFallback.Policy.EXACT);
        var caps = new RhiSamplerCapabilities(16, 2, true, false);
        var base = RhiSamplerSpec.CLAMP_NEAREST;
        var mipmapped = new RhiSamplerSpec(RhiSamplerSpec.Address.CLAMP_TO_EDGE,
                RhiSamplerSpec.Address.CLAMP_TO_EDGE, RhiSamplerSpec.Filter.LINEAR,
                RhiSamplerSpec.Filter.LINEAR, RhiSamplerSpec.Mipmaps.LINEAR_LEVELS);
        assertEquals(RhiNativeMipmaps.Path.NONE, prepared.path());
        assertEquals(RhiNativeMipmaps.Path.VULKAN_BLIT, generated.path());
        for (var plan : new RhiNativeMipmaps.Plan[]{prepared, generated}) {
            assertEquals(4, plan.levels());
            assertSame(base, RhiSamplerFallback.resolve(base, plan.chain(), plan.levels(), caps,
                    RhiSamplerFallback.Policy.EXACT).effective());
            assertSame(mipmapped, RhiSamplerFallback.resolve(mipmapped, plan.chain(), plan.levels(), caps,
                    RhiSamplerFallback.Policy.EXACT).effective());
        }
    }

    @Test void generationFallbackSurvivesFirstNonmipmappedBinding() {
        var plan = RhiNativeMipmaps.selectResident(8, 2, 1, true,
                RhiNativeMipmaps.Path.NONE, 4, RhiSamplerFallback.Policy.QUALITY);
        var caps = new RhiSamplerCapabilities(16, 2, true, false);
        var base = RhiSamplerSpec.CLAMP_NEAREST;
        var mipmapped = new RhiSamplerSpec(RhiSamplerSpec.Address.CLAMP_TO_EDGE,
                RhiSamplerSpec.Address.CLAMP_TO_EDGE, RhiSamplerSpec.Filter.LINEAR,
                RhiSamplerSpec.Filter.LINEAR, RhiSamplerSpec.Mipmaps.LINEAR_LEVELS);
        assertSame(base, RhiSamplerFallback.resolve(base, plan.chain(), plan.levels(), caps,
                RhiSamplerFallback.Policy.EXACT).effective());
        assertThrows(IllegalArgumentException.class, () -> RhiSamplerFallback.resolve(mipmapped,
                plan.chain(), plan.levels(), caps, RhiSamplerFallback.Policy.EXACT));
        var fallback = RhiSamplerFallback.resolve(mipmapped, plan.chain(), plan.levels(), caps,
                RhiSamplerFallback.Policy.QUALITY);
        assertEquals(RhiSamplerSpec.Mipmaps.DISABLED, fallback.effective().mipmaps());
        assertEquals(java.util.Set.of(RhiSamplerFallback.Reason.UNINITIALIZED_MIPS), fallback.reasons());
        assertThrows(IllegalArgumentException.class, () -> RhiNativeMipmaps.selectResident(8, 2, 2, true,
                RhiNativeMipmaps.Path.VULKAN_BLIT, 4, RhiSamplerFallback.Policy.EXACT));
    }
}
