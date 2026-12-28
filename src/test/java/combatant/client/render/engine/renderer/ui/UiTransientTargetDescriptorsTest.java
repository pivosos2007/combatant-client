/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UiTransientTargetDescriptorsTest {
    @Test
    void repeatedDescriptorRequestsReuseCachedInstances() {
        List<TransientTargetDescriptor> descriptors = sampleDescriptors(320, 180);
        assertEquals(25, descriptors.size());
        assertTrue(descriptors.stream().allMatch(descriptor -> descriptor != null));
        assertSame(UiCoverageMask.descriptor(320, 180, false), UiCoverageMask.descriptor(320, 180, false));
        assertSame(UiCoverageMask.descriptor(320, 180, true), UiCoverageMask.descriptor(320, 180, true));
        assertSame(UiBloomPass.descriptor(320, 180, 0), UiBloomPass.descriptor(320, 180, 0));
        assertSame(UiBloomPass.descriptor(320, 180, 1), UiBloomPass.descriptor(320, 180, 1));
        assertSame(UiEmissionTransport.descriptor(320, 180, false), UiEmissionTransport.descriptor(320, 180, false));
        assertSame(UiEmissionTransport.descriptor(320, 180, true), UiEmissionTransport.descriptor(320, 180, true));
        assertSame(UiSpatialClip.descriptor(320, 180), UiSpatialClip.descriptor(320, 180));
        for (int slot = 0; slot < 3; slot++) {
            assertSame(UiSpatialLayers.descriptor(320, 180, slot), UiSpatialLayers.descriptor(320, 180, slot));
            assertSame(UiSpatialBackdropPass.descriptor(320, 180, slot),
                    UiSpatialBackdropPass.descriptor(320, 180, slot));
        }
        for (int slot = 0; slot < 2; slot++) {
            assertSame(UiSpatialLayers.emissionDescriptor(320, 180, slot),
                    UiSpatialLayers.emissionDescriptor(320, 180, slot));
        }
        for (int slot = 0; slot < 5; slot++) {
            assertSame(UiContentBlurPass.descriptor(320, 180, slot, GpuFormat.RGBA8_UNORM),
                    UiContentBlurPass.descriptor(320, 180, slot, GpuFormat.RGBA8_UNORM));
            assertSame(UiContentBlurPass.descriptor(320, 180, slot, GpuFormat.RGBA16_FLOAT),
                    UiContentBlurPass.descriptor(320, 180, slot, GpuFormat.RGBA16_FLOAT));
        }
        assertSame(UiSpatialLayers.descriptor(0, -4, 0), UiSpatialLayers.descriptor(0, -4, 0));
        assertEquals(1, UiSpatialLayers.descriptor(0, -4, 0).width());
        assertEquals(1, UiSpatialLayers.descriptor(0, -4, 0).height());
    }

    @Test
    void effectAttachmentAndIsolatedSourceDescriptorsReuseCachedKeys() {
        Set<String> attachmentKeys = new HashSet<>();
        for (UiEffectTargets.Attachment attachment : UiEffectTargets.Attachment.values()) {
            var first = attachment.descriptor(512, 288);
            assertSame(first, attachment.descriptor(512, 288));
            attachmentKeys.add(first.logicalKey());
        }
        assertEquals(UiEffectTargets.Attachment.values().length, attachmentKeys.size());
        assertNotSame(UiEffectTargets.Attachment.EFFECTS.descriptor(512, 288),
                UiEffectTargets.Attachment.EFFECTS.descriptor(640, 288));

        var stack = new UiIsolatedSourceStack();
        TransientTargetDescriptor childDescriptor;
        TransientTargetDescriptor childEmission;
        try (var root = stack.enter()) {
            var rootDescriptor = root.descriptor(512, 288);
            assertSame(UiEffectTargets.Attachment.COMPOSITE_SOURCE.descriptor(512, 288), rootDescriptor);
            assertSame(root.emissionDescriptor(512, 288), root.emissionDescriptor(512, 288));
            try (var child = stack.enter()) {
                childDescriptor = child.descriptor(512, 288);
                childEmission = child.emissionDescriptor(512, 288);
                assertSame(childDescriptor, child.descriptor(512, 288));
                assertSame(childEmission, child.emissionDescriptor(512, 288));
                assertNotSame(rootDescriptor, childDescriptor);
                try (var grandchild = stack.enter()) {
                    assertNotSame(childDescriptor, grandchild.descriptor(512, 288));
                }
            }
            try (var sibling = stack.enter()) {
                assertSame(childDescriptor, sibling.descriptor(512, 288));
                assertSame(childEmission, sibling.emissionDescriptor(512, 288));
            }
        }
        var deepSourceA = UiTransientTargetDescriptors.isolatedSource(5, 512, 288);
        var deepSourceB = UiTransientTargetDescriptors.isolatedSource(5, 512, 288);
        assertEquals("UI.compositeSource|combatant-ui-composite-source-5", deepSourceA.logicalKey());
        assertNotSame(deepSourceA, deepSourceB);
        var deepEmission = UiTransientTargetDescriptors.isolatedEmission(5, 512, 288);
        assertEquals("UiIsolatedSourceStack|ui-isolated-emission-5", deepEmission.logicalKey());
        assertEquals(GpuFormat.RGBA16_FLOAT, deepEmission.colorFormat());
    }

    @Test
    void effectDomainLevelsFineAndMultiscaleDescriptorsAreCached() {
        var domain = UiEffectTargets.Domain.CAPTURED_WORLD;
        assertSame(domain.descriptor(1280, 720, 0), domain.descriptor(1280, 720, 0));
        assertNotSame(domain.descriptor(1280, 720, 0), domain.descriptor(1280, 720, 1));
        assertNotSame(domain.descriptor(1280, 720, 0),
                UiEffectTargets.Domain.SURFACE.descriptor(1280, 720, 0));
        assertEquals(640, domain.descriptor(1280, 720, 0).width());
        assertEquals(360, domain.descriptor(1280, 720, 0).height());
        assertSame(domain.fineDescriptor(1280, 720, true), domain.fineDescriptor(1280, 720, true));
        assertNotSame(domain.fineDescriptor(1280, 720, true), domain.fineDescriptor(1280, 720, false));
        assertNotSame(domain.fineDescriptor(1280, 720, true), domain.fineDescriptor(640, 720, true));

        var reduced = UiMultiscaleFilter.descriptor(160, 90, GpuFormat.RGBA8_UNORM, false);
        assertSame(reduced, UiMultiscaleFilter.descriptor(160, 90, GpuFormat.RGBA8_UNORM, false));
        assertNotSame(reduced, UiMultiscaleFilter.descriptor(160, 90, GpuFormat.RGBA8_UNORM, true));
        assertNotSame(reduced, UiMultiscaleFilter.descriptor(80, 90, GpuFormat.RGBA8_UNORM, false));
        assertNotSame(reduced, UiMultiscaleFilter.descriptor(160, 90, GpuFormat.RGBA16_FLOAT, false));
        assertEquals("UiMultiscaleFilter|ui-filter-RGBA8_UNORM-160x90-reduced", reduced.logicalKey());
    }

    @Test
    void cachedDescriptorsKeepDistinctLogicalKeysAndExtentBoundaries() {
        List<TransientTargetDescriptor> descriptors = sampleDescriptors(640, 360);
        Set<String> logicalKeys = new HashSet<>();
        for (TransientTargetDescriptor descriptor : descriptors) {
            logicalKeys.add(descriptor.logicalKey());
        }
        assertEquals(descriptors.size(), logicalKeys.size());
        assertSame(UiSpatialLayers.descriptor(640, 360, 0), descriptors.stream()
                .filter(descriptor -> descriptor.logicalKey().equals("UiSpatialLayers|ui-spatial-layer-0"))
                .findFirst().orElseThrow());
        assertNotSame(UiSpatialLayers.descriptor(640, 360, 0), UiSpatialLayers.descriptor(800, 360, 0));
        assertNotSame(UiContentBlurPass.descriptor(640, 360, 0, GpuFormat.RGBA8_UNORM),
                UiContentBlurPass.descriptor(640, 360, 1, GpuFormat.RGBA8_UNORM));
        assertNotSame(UiSpatialBackdropPass.descriptor(640, 360, 0),
                UiSpatialBackdropPass.descriptor(640, 360, 1));

        assertThrows(IllegalArgumentException.class, () -> UiBloomPass.descriptor(640, 360, 2));
        assertThrows(IllegalArgumentException.class, () -> UiSpatialLayers.descriptor(640, 360, 3));
        assertThrows(IllegalArgumentException.class, () -> UiSpatialLayers.emissionDescriptor(640, 360, 2));
        assertThrows(IllegalArgumentException.class,
                () -> UiContentBlurPass.descriptor(640, 360, 0, GpuFormat.RGBA8_SNORM));
        assertThrows(IllegalArgumentException.class,
                () -> UiContentBlurPass.descriptor(640, 360, 5, GpuFormat.RGBA8_UNORM));
    }

    private static List<TransientTargetDescriptor> sampleDescriptors(int width, int height) {
        List<TransientTargetDescriptor> result = new ArrayList<>();
        result.add(UiCoverageMask.descriptor(width, height, false));
        result.add(UiCoverageMask.descriptor(width, height, true));
        result.add(UiBloomPass.descriptor(width, height, 0));
        result.add(UiBloomPass.descriptor(width, height, 1));
        result.add(UiEmissionTransport.descriptor(width, height, false));
        result.add(UiEmissionTransport.descriptor(width, height, true));
        result.add(UiSpatialClip.descriptor(width, height));
        for (int slot = 0; slot < 3; slot++) result.add(UiSpatialLayers.descriptor(width, height, slot));
        for (int slot = 0; slot < 2; slot++) result.add(UiSpatialLayers.emissionDescriptor(width, height, slot));
        for (int slot = 0; slot < 3; slot++) result.add(UiSpatialBackdropPass.descriptor(width, height, slot));
        for (int slot = 0; slot < 5; slot++) {
            result.add(UiContentBlurPass.descriptor(width, height, slot, GpuFormat.RGBA8_UNORM));
            result.add(UiContentBlurPass.descriptor(width, height, slot, GpuFormat.RGBA16_FLOAT));
        }
        return result;
    }
}
