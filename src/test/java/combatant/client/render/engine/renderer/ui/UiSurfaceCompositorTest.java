/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.UiSurfaceCompositor.Destination;
import combatant.client.render.engine.ui.effect.UiBloom;
import combatant.client.render.engine.ui.effect.UiCompositeSpec;
import combatant.client.render.engine.ui.effect.UiCompositeSpec.AlphaEncoding;
import combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendMode;
import combatant.client.render.engine.ui.effect.UiCoverageFilter;
import combatant.client.render.engine.ui.effect.UiSpatialEffect;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class UiSurfaceCompositorTest {
    @Test
    void replayAliasesAreSkippedOnlyForAnIdenticalEncoding() {
        var storage = texture(GpuFormat.RGBA8_UNORM);
        var primary = new Destination(view(storage, 0, 320, 180, false), AlphaEncoding.OPAQUE);
        var alias = new Destination(view(storage, 0, 320, 180, false), AlphaEncoding.OPAQUE);
        assertNull(UiSurfaceCompositor.validateDestinations(primary, alias));
        assertThrows(IllegalArgumentException.class, () -> UiSurfaceCompositor.validateDestinations(primary,
                new Destination(alias.view(), AlphaEncoding.PREMULTIPLIED)));
        var replay = new Destination(view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false), AlphaEncoding.PREMULTIPLIED);
        assertSame(replay, UiSurfaceCompositor.validateDestinations(primary, replay));
    }

    @Test
    void rejectsFeedbackAgainstEitherDestination() {
        var primary = new Destination(view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false), AlphaEncoding.OPAQUE);
        var replay = new Destination(view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false), AlphaEncoding.PREMULTIPLIED);
        assertThrows(IllegalArgumentException.class, () -> UiSurfaceCompositor.validateSource(primary.view(), primary, replay));
        assertThrows(IllegalArgumentException.class, () -> UiSurfaceCompositor.validateSource(
                view(replay.view().texture(), 0, 320, 180, false), primary, replay));
        assertDoesNotThrow(() -> UiSurfaceCompositor.validateSource(
                view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false), primary, replay));
    }

    @Test
    void mismatchedExtentClosedViewsAndNonBaseMipsFailAdmission() {
        var storage = texture(GpuFormat.RGBA8_UNORM);
        var primary = new Destination(view(storage, 0, 320, 180, false), AlphaEncoding.OPAQUE);
        assertThrows(IllegalArgumentException.class, () -> UiSurfaceCompositor.validateDestinations(primary,
                new Destination(view(texture(GpuFormat.RGBA8_UNORM), 0, 160, 90, false), AlphaEncoding.OPAQUE)));
        assertThrows(IllegalArgumentException.class, () -> UiSurfaceCompositor.validateSource(
                view(storage, 1, 320, 180, false), primary, null));
        assertThrows(IllegalArgumentException.class, () -> UiSurfaceCompositor.validateSource(
                view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, true), primary, null));
        assertThrows(IllegalArgumentException.class, () -> UiSurfaceCompositor.validateSource(
                view(texture(GpuFormat.RGBA16_FLOAT), 0, 320, 180, false), primary, null));
    }

    @Test
    void coverageScratchUsesDistinctKeysAndPhysicalCompatibility() {
        var first = UiCoverageMask.descriptor(320, 180, false);
        var second = UiCoverageMask.descriptor(320, 180, true);
        assertNotEquals(first.logicalKey(), second.logicalKey());
        assertEquals(first.compatibilityKey(), second.compatibilityKey());
        try (var source = new UiIsolatedSourceStack().enter()) {
            assertNotEquals(first.logicalKey(), source.descriptor(320, 180).logicalKey());
            assertNotEquals(second.logicalKey(), source.descriptor(320, 180).logicalKey());
        }
        assertNotEquals(first.compatibilityKey(), UiCoverageMask.descriptor(640, 360, false).compatibilityKey());
    }

    @Test
    void multiscaleScratchSeparatesFormatsExtentsAndLiveReduction() {
        var reduced = UiMultiscaleFilter.descriptor(160, 181, GpuFormat.RGBA8_UNORM, false);
        var filtered = UiMultiscaleFilter.descriptor(160, 181, GpuFormat.RGBA8_UNORM, true);
        var energy = UiMultiscaleFilter.descriptor(160, 181, GpuFormat.RGBA16_FLOAT, false);
        var next = UiMultiscaleFilter.descriptor(80, 181, GpuFormat.RGBA8_UNORM, false);
        assertEquals(4, java.util.Set.of(reduced.logicalKey(), filtered.logicalKey(),
                energy.logicalKey(), next.logicalKey()).size());
        assertEquals(reduced.compatibilityKey(), filtered.compatibilityKey());
        assertNotEquals(reduced.compatibilityKey(), energy.compatibilityKey());
        assertNotEquals(reduced.compatibilityKey(), next.compatibilityKey());
        assertNotEquals(reduced.logicalKey(), UiCoverageMask.descriptor(160, 181, false).logicalKey());
        assertNotEquals(energy.logicalKey(), UiBloomPass.descriptor(160, 181, 0).logicalKey());
    }

    @Test
    void spatialScratchCountSeparatesInnerAndOuterLiveResults() {
        var inner = new UiSpatialEffect(UiSpatialEffect.Kind.SHADOW, UiSpatialEffect.Placement.INNER,
                new UiCoverageFilter(2f, 0f), 0f, 0f, -1, 1f).resolve(320, 180, 320f, 180f);
        var outer = new UiSpatialEffect(UiSpatialEffect.Kind.SHADOW, UiSpatialEffect.Placement.OUTER,
                new UiCoverageFilter(2f, 0f), 0f, 0f, -1, 1f).resolve(320, 180, 320f, 180f);
        assertEquals(0, UiSpatialLayers.scratchCount(List.of()));
        assertEquals(1, UiSpatialLayers.scratchCount(List.of(inner)));
        assertEquals(2, UiSpatialLayers.scratchCount(List.of(inner, inner, inner)));
        assertEquals(2, UiSpatialLayers.scratchCount(List.of(outer, outer)));
        assertEquals(3, UiSpatialLayers.scratchCount(List.of(inner, outer)));
    }

    @Test
    void spatialLayerScratchDoesNotAliasCoverageOrOtherLayerKeys() {
        var a = UiSpatialLayers.descriptor(320, 180, 0);
        var b = UiSpatialLayers.descriptor(320, 180, 1);
        var c = UiSpatialLayers.descriptor(320, 180, 2);
        assertEquals(3, java.util.Set.of(a.logicalKey(), b.logicalKey(), c.logicalKey()).size());
        assertNotEquals(a.logicalKey(), UiCoverageMask.descriptor(320, 180, false).logicalKey());
        assertEquals(a.compatibilityKey(), c.compatibilityKey());
        assertThrows(IllegalArgumentException.class, () -> UiSpatialLayers.descriptor(320, 180, 3));
    }

    @Test
    void spatialScratchRejectsAliasBeforeGpuWork() {
        var source = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var alias = view(source.texture(), 0, 320, 180, false);
        var layer = new UiSpatialEffect(UiSpatialEffect.Kind.SHADOW, UiSpatialEffect.Placement.INNER,
                new UiCoverageFilter(0f, 0f), 0f, 0f, -1, 1f).resolve(320, 180, 320f, 180f);
        assertThrows(IllegalArgumentException.class,
                () -> UiSpatialLayers.render(source, null, null, List.of(alias), List.of(), List.of(layer)));
    }

    @Test
    void spatialMasksAndScratchRejectPairwiseAliasesBeforeGpuWork() {
        var source = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var maskStorage = texture(GpuFormat.RGBA8_UNORM);
        var secondMaskStorage = texture(GpuFormat.RGBA8_UNORM);
        var scratchStorage = texture(GpuFormat.RGBA8_UNORM);
        var maskA = view(maskStorage, 0, 320, 180, false);
        var maskB = view(secondMaskStorage, 0, 320, 180, false);
        var scratchA = view(scratchStorage, 0, 320, 180, false);
        var scratchB = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var layer = new UiSpatialEffect(UiSpatialEffect.Kind.SHADOW, UiSpatialEffect.Placement.INNER,
                new UiCoverageFilter(2f, 0f), 0f, 0f, -1, 1f).resolve(320, 180, 320f, 180f);
        var layers = List.of(layer, layer);

        assertThrows(IllegalArgumentException.class, () -> UiSpatialLayers.render(source,
                view(source.texture(), 0, 320, 180, false), maskB, List.of(scratchA, scratchB), List.of(), layers));
        assertThrows(IllegalArgumentException.class, () -> UiSpatialLayers.render(source,
                maskA, view(maskStorage, 0, 320, 180, false), List.of(scratchA, scratchB), List.of(), layers));
        assertThrows(IllegalArgumentException.class, () -> UiSpatialLayers.render(source,
                maskA, maskB, List.of(view(maskStorage, 0, 320, 180, false), scratchB), List.of(), layers));
        assertThrows(IllegalArgumentException.class, () -> UiSpatialLayers.render(source,
                maskA, maskB, List.of(view(source.texture(), 0, 320, 180, false), scratchB), List.of(), layers));
        assertThrows(IllegalArgumentException.class, () -> UiSpatialLayers.render(source,
                maskA, maskB, List.of(scratchA, view(scratchStorage, 0, 320, 180, false)), List.of(), layers));
    }

    @Test
    void glowAllocatesOnlyIndependentFloatEnergyScratch() {
        var glow = glow(UiSpatialEffect.Placement.OUTER, 2f);
        assertEquals(0, UiSpatialLayers.scratchCount(List.of(glow)));
        assertEquals(0, UiSpatialLayers.emissionScratchCount(List.of()));
        assertEquals(1, UiSpatialLayers.emissionScratchCount(List.of(glow)));
        assertEquals(2, UiSpatialLayers.emissionScratchCount(List.of(glow, glow, glow)));
        var first = UiSpatialLayers.emissionDescriptor(320, 180, 0);
        var second = UiSpatialLayers.emissionDescriptor(320, 180, 1);
        assertEquals(GpuFormat.RGBA16_FLOAT, first.colorFormat());
        assertNotEquals(first.logicalKey(), second.logicalKey());
        assertNotEquals(first.compatibilityKey(), UiSpatialLayers.descriptor(320, 180, 0).compatibilityKey());
        assertThrows(IllegalArgumentException.class, () -> UiSpatialLayers.emissionDescriptor(320, 180, 2));
    }

    @Test
    void energyRejectsLdrFallbackWrongMipAndScratchAliasesBeforeGpuWork() {
        var source = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var energy = view(texture(GpuFormat.RGBA16_FLOAT), 0, 320, 180, false);
        var alias = view(energy.texture(), 0, 320, 180, false);
        var layer = glow(UiSpatialEffect.Placement.OUTER, 2f);
        assertDoesNotThrow(() -> UiSpatialLayers.requireEmissionLayout(source, energy));
        assertThrows(IllegalArgumentException.class, () -> UiSpatialLayers.requireEmissionLayout(source, source));
        assertThrows(IllegalArgumentException.class, () -> UiSpatialLayers.requireEmissionLayout(source,
                view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false)));
        assertThrows(IllegalArgumentException.class, () -> UiSpatialLayers.requireEmissionLayout(source,
                view(energy.texture(), 1, 320, 180, false)));
        assertThrows(IllegalArgumentException.class, () -> UiSpatialLayers.requireEmissionLayout(source,
                view(energy.texture(), 0, 160, 90, false)));
        assertThrows(IllegalArgumentException.class, () -> UiSpatialLayers.render(source, null, null,
                List.of(), List.of(energy, alias), List.of(layer, layer)));
    }

    @Test
    void outerLightRequiresExteriorTransportOnEveryDestination() {
        var outer = glow(UiSpatialEffect.Placement.OUTER, 1f);
        var inner = glow(UiSpatialEffect.Placement.INNER, 1f);
        var normal = new UiCompositeSpec(new UiCompositeSpec.Blend(UiBackdropBlendMode.NORMAL, 1f), 1f);
        assertDoesNotThrow(() -> UiSurfaceCompositor.validateEmissionContract(List.of(outer), true, normal));
        assertThrows(IllegalArgumentException.class, () -> UiSurfaceCompositor.validateEmissionContract(List.of(outer), false, normal));
        assertDoesNotThrow(() -> UiSurfaceCompositor.validateEmissionContract(List.of(inner), false, normal));
    }

    @Test
    void lightDoesNotEnterDestinationOnlyInvertOrOverflowEnergy() {
        var light = glow(UiSpatialEffect.Placement.INNER, 16f);
        var invert = new UiCompositeSpec(new UiCompositeSpec.DestinationInvert(1f), 1f);
        var normal = new UiCompositeSpec(new UiCompositeSpec.Blend(UiBackdropBlendMode.NORMAL, 1f), 1f);
        assertThrows(IllegalArgumentException.class, () -> UiSurfaceCompositor.validateEmissionContract(List.of(light), true, invert));
        assertDoesNotThrow(() -> UiSurfaceCompositor.validateEmissionContract(java.util.Collections.nCopies(16, light), true, normal));
        assertThrows(IllegalArgumentException.class, () -> UiSurfaceCompositor.validateEmissionContract(java.util.Collections.nCopies(17, light), true, normal));
    }

    @Test
    void activeSpatialLayersFiltersWithoutStreamsAndSnapshotsInput() {
        var activeShadow = new UiSpatialEffect(UiSpatialEffect.Kind.SHADOW, UiSpatialEffect.Placement.OUTER,
                new UiCoverageFilter(1f, 0f), 0f, 0f, 0xFF112233, 1f);
        var activeGlow = new UiSpatialEffect(UiSpatialEffect.Kind.GLOW, UiSpatialEffect.Placement.INNER,
                new UiCoverageFilter(1f, 0f), 0f, 0f, 0xFF00FF00, 1f);
        var zeroIntensity = new UiSpatialEffect(UiSpatialEffect.Kind.SHADOW, UiSpatialEffect.Placement.OUTER,
                new UiCoverageFilter(1f, 0f), 0f, 0f, 0xFF112233, 0f);
        var transparent = new UiSpatialEffect(UiSpatialEffect.Kind.SHADOW, UiSpatialEffect.Placement.OUTER,
                new UiCoverageFilter(1f, 0f), 0f, 0f, 0x00112233, 1f);
        var blackGlow = new UiSpatialEffect(UiSpatialEffect.Kind.GLOW, UiSpatialEffect.Placement.INNER,
                new UiCoverageFilter(1f, 0f), 0f, 0f, 0xFF000000, 1f);

        assertTrue(UiSurfaceCompositor.activeSpatialLayers(List.of()).isEmpty());
        assertTrue(UiSurfaceCompositor.activeSpatialLayers(List.of(zeroIntensity, transparent, blackGlow)).isEmpty());
        assertEquals(List.of(activeShadow, activeGlow),
                UiSurfaceCompositor.activeSpatialLayers(List.of(activeShadow, activeGlow)));

        List<UiSpatialEffect> source = new ArrayList<>(List.of(
                zeroIntensity, activeShadow, blackGlow, activeGlow, transparent));
        List<UiSpatialEffect> active = UiSurfaceCompositor.activeSpatialLayers(source);
        assertEquals(List.of(activeShadow, activeGlow), active);
        assertThrows(UnsupportedOperationException.class, () -> active.add(activeShadow));
        source.set(0, activeGlow);
        source.remove(activeShadow);
        assertEquals(List.of(activeShadow, activeGlow), active);
        assertThrows(NullPointerException.class, () -> UiSurfaceCompositor.activeSpatialLayers(null));
        assertThrows(NullPointerException.class, () -> UiSurfaceCompositor.activeSpatialLayers(
                Arrays.asList(activeShadow, null)));
    }

    @Test
    void resolveSpatialLayersResolvesViewportOnceInAuthoringOrder() {
        var viewport = new ViewportContext(640, 360, 2f, 320f, 180f, 2f,
                ViewportContext.ProjectionMode.SCALED, new Matrix4f());
        var shadow = new UiSpatialEffect(UiSpatialEffect.Kind.SHADOW, UiSpatialEffect.Placement.OUTER,
                new UiCoverageFilter(2f, 0f), 0f, 0f, 0xFF112233, 1f);
        var glow = new UiSpatialEffect(UiSpatialEffect.Kind.GLOW, UiSpatialEffect.Placement.INNER,
                new UiCoverageFilter(1.5f, 0f), 3f, 4f, 0x80FFFFFF, 2f);

        List<UiSpatialEffect.Resolved> resolved = UiSurfaceCompositor.resolveSpatialLayers(
                160, 90, viewport, List.of(shadow, glow));
        assertEquals(List.of(shadow.resolve(160, 90, 320f, 180f), glow.resolve(160, 90, 320f, 180f)), resolved);
        assertEquals(3f * (160 / 320f), resolved.get(1).offsetX());
        assertEquals(-4f * (90 / 180f), resolved.get(1).offsetY());
        assertThrows(UnsupportedOperationException.class, () -> resolved.add(resolved.get(0)));
        assertTrue(UiSurfaceCompositor.resolveSpatialLayers(160, 90, viewport, List.of()).isEmpty());
    }

    private static UiSpatialEffect.Resolved glow(UiSpatialEffect.Placement placement, float intensity) {
        return new UiSpatialEffect(UiSpatialEffect.Kind.GLOW, placement, new UiCoverageFilter(0f, 0f),
                0f, 0f, -1, intensity).resolve(320, 180, 320f, 180f);
    }

    @Test
    void nestedSourcesHaveDistinctKeysAndSiblingsReuseTheirSlot() {
        var stack = new UiIsolatedSourceStack();
        try (var root = stack.enter()) {
            var rootDescriptor = root.descriptor(320, 180);
            String childKey;
            try (var child = stack.enter()) {
                childKey = child.descriptor(320, 180).logicalKey();
                assertNotEquals(rootDescriptor.logicalKey(), childKey);
                try (var grandchild = stack.enter()) {
                    assertNotEquals(childKey, grandchild.descriptor(320, 180).logicalKey());
                }
            }
            try (var sibling = stack.enter()) {
                assertEquals(childKey, sibling.descriptor(320, 180).logicalKey());
            }
            assertEquals(rootDescriptor, root.descriptor(320, 180));
        }
    }

    @Test
    void nestedSourceCannotAliasAncestorAndFailureRestoresDepth() {
        var stack = new UiIsolatedSourceStack();
        var storage = texture(GpuFormat.RGBA8_UNORM);
        String rootKey;
        try (var root = stack.enter()) {
            rootKey = root.descriptor(320, 180).logicalKey();
            root.bind(view(storage, 0, 320, 180, false), null, null);
            assertThrows(IllegalArgumentException.class, () -> {
                try (var child = stack.enter()) {
                    child.bind(view(storage, 0, 320, 180, false), null, null);
                }
            });
            assertEquals(rootKey, root.descriptor(320, 180).logicalKey());
        }
        try (var next = stack.enter()) {
            assertEquals(rootKey, next.descriptor(320, 180).logicalKey());
        }
    }

    @Test
    void liveChildPreventsOutOfOrderParentRelease() {
        var stack = new UiIsolatedSourceStack();
        try (var root = stack.enter()) {
            try (var child = stack.enter()) {
                assertThrows(IllegalStateException.class, root::close);
            }
            assertDoesNotThrow(root::close);
        }
    }

    @Test
    void onlyTopBoundSourceCanReceiveDirectLowering() {
        var stack = new UiIsolatedSourceStack();
        var rootView = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var childView = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        assertFalse(stack.isCurrent(rootView));
        try (var root = stack.enter()) {
            assertFalse(stack.isCurrent(rootView));
            root.bind(rootView, null, null);
            assertTrue(stack.isCurrent(rootView));
            try (var child = stack.enter()) {
                assertFalse(stack.isCurrent(rootView));
                child.bind(childView, rootView, null);
                assertTrue(stack.isCurrent(childView));
                assertFalse(stack.isCurrent(rootView));
            }
            assertFalse(stack.isCurrent(childView));
            assertTrue(stack.isCurrent(rootView));
        }
        assertFalse(stack.isCurrent(rootView));
    }

    @Test
    void liveCompositionProtectsDestinationAndReplayFromNestedSourceReads() {
        var stack = new UiIsolatedSourceStack();
        var parent = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var replay = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var source = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        try (var root = stack.enter()) {
            root.bind(source, parent, replay);
            assertTrue(stack.protects(parent));
            assertTrue(stack.protects(replay));
            assertTrue(stack.protects(source));
            try (var child = stack.enter()) {
                assertThrows(IllegalArgumentException.class, () -> child.bind(parent, source, null));
                assertTrue(stack.protects(replay));
                assertFalse(stack.protects(view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false)));
            }
        }
        assertFalse(stack.protects(parent));
        assertFalse(stack.protects(replay));
    }

    @Test
    void isolatedAlphaStorageRejectsNonSourceOverBlend() {
        assertTrue(UiSurfaceCompositor.supportsSourceOver(
                com.mojang.renderpearl.api.pipeline.BlendFunction.TRANSLUCENT));
        assertTrue(UiSurfaceCompositor.supportsSourceOver(
                com.mojang.renderpearl.api.pipeline.BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA));
        assertFalse(UiSurfaceCompositor.supportsSourceOver(
                combatant.client.render.engine.pipeline.BlendFunctions.ALPHA_ADDITIVE));
        assertFalse(UiSurfaceCompositor.supportsSourceOver(null));
    }

    @Test
    void bloomRequiresExteriorTransportBeforeRecording() {
        var bloom = new UiBloom(0.5f, 0.1f, 4f, 1f);
        var blend = new UiCompositeSpec(new UiCompositeSpec.Blend(UiBackdropBlendMode.NORMAL, 1f), 1f);
        assertDoesNotThrow(() -> UiSurfaceCompositor.validateBloomContract(bloom, true, blend));
        assertThrows(IllegalArgumentException.class,
                () -> UiSurfaceCompositor.validateBloomContract(bloom, false, blend));
        assertThrows(IllegalArgumentException.class, () -> UiSurfaceCompositor.validateBloomContract(bloom,
                true, new UiCompositeSpec(new UiCompositeSpec.DestinationInvert(1f), 1f)));
        assertDoesNotThrow(() -> UiSurfaceCompositor.validateBloomContract(new UiBloom(0.5f, 0.1f, 4f, 0f),
                false, blend));
    }

    @Test
    void bloomScratchRequiresIndependentFullSizeFloatTargets() {
        var source = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var first = view(texture(GpuFormat.RGBA16_FLOAT), 0, 320, 180, false);
        var second = view(texture(GpuFormat.RGBA16_FLOAT), 0, 320, 180, false);
        var emission = view(texture(GpuFormat.RGBA16_FLOAT), 0, 320, 180, false);
        assertDoesNotThrow(() -> UiBloomPass.validate(source, source, emission, first, second));
        assertThrows(IllegalArgumentException.class, () -> UiBloomPass.validate(source, source, first, first, second));
        assertThrows(IllegalArgumentException.class, () -> UiBloomPass.validate(source, source, emission, first,
                view(first.texture(), 0, 320, 180, false)));
        assertThrows(IllegalArgumentException.class, () -> UiBloomPass.validate(source, source, emission, first,
                view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false)));
        assertThrows(IllegalArgumentException.class, () -> UiBloomPass.validate(source, source, emission, first,
                view(texture(GpuFormat.RGBA16_FLOAT), 0, 160, 90, false)));
        var a = UiBloomPass.descriptor(320, 180, 0);
        var b = UiBloomPass.descriptor(320, 180, 1);
        assertEquals(GpuFormat.RGBA16_FLOAT, a.colorFormat());
        assertNotEquals(a.logicalKey(), b.logicalKey());
        assertNotEquals(a.logicalKey(), UiSpatialLayers.emissionDescriptor(320, 180, 0).logicalKey());
        assertEquals(a.compatibilityKey(), b.compatibilityKey());
        assertThrows(IllegalArgumentException.class, () -> UiBloomPass.descriptor(320, 180, 2));
    }

    @Test
    void explicitColorEnergyPairsValidateIndependentReplayAndAliasContracts() {
        var color = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var energy = view(texture(GpuFormat.RGBA16_FLOAT), 0, 320, 180, false);
        var otherColor = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var otherEnergy = view(texture(GpuFormat.RGBA16_FLOAT), 0, 320, 180, false);
        var pair = new Destination(color, AlphaEncoding.PREMULTIPLIED, energy);
        var replay = new Destination(otherColor, AlphaEncoding.PREMULTIPLIED, otherEnergy);
        assertTrue(pair.carriesExteriorLight());
        assertTrue(new Destination(color, AlphaEncoding.OPAQUE).carriesExteriorLight());
        assertFalse(new Destination(color, AlphaEncoding.PREMULTIPLIED).carriesExteriorLight());
        assertSame(replay, UiSurfaceCompositor.validateDestinations(pair, replay));
        assertNull(UiSurfaceCompositor.validateDestinations(pair,
                new Destination(view(color.texture(), 0, 320, 180, false), AlphaEncoding.PREMULTIPLIED,
                        view(energy.texture(), 0, 320, 180, false))));
        assertThrows(IllegalArgumentException.class, () -> UiSurfaceCompositor.validateDestinations(pair,
                new Destination(color, AlphaEncoding.PREMULTIPLIED)));
        assertThrows(IllegalArgumentException.class, () -> UiSurfaceCompositor.validateDestinations(pair,
                new Destination(otherColor, AlphaEncoding.PREMULTIPLIED, energy)));
        assertThrows(IllegalArgumentException.class, () -> new Destination(color, AlphaEncoding.PREMULTIPLIED, color));
    }

    @Test
    void nestedEnergyLeasesProtectAncestorsAndGateRawDirectRecording() {
        var stack = new UiIsolatedSourceStack();
        var rootColor = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var rootEnergy = view(texture(GpuFormat.RGBA16_FLOAT), 0, 320, 180, false);
        var childColor = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var childEnergy = view(texture(GpuFormat.RGBA16_FLOAT), 0, 320, 180, false);
        var pair = new Destination(rootColor, AlphaEncoding.PREMULTIPLIED, rootEnergy);
        try (var root = stack.enter()) {
            root.bind(rootColor, null, null);
            root.bindEmission(rootEnergy);
            var descriptor = root.emissionDescriptor(320, 180);
            assertTrue(stack.directWritable(pair));
            assertNull(root.writtenEmission());
            assertTrue(stack.protects(rootEnergy));
            assertThrows(IllegalArgumentException.class, () -> stack.requireDestinationPair(new Destination(rootColor, AlphaEncoding.PREMULTIPLIED)));
            assertThrows(IllegalArgumentException.class, () -> stack.requireDestinationPair(new Destination(rootColor, AlphaEncoding.OPAQUE, rootEnergy)));
            try (var child = stack.enter()) {
                child.bind(childColor, rootColor, null);
                child.protectDestinations(pair, null);
                assertNotEquals(descriptor.logicalKey(), child.emissionDescriptor(320, 180).logicalKey());
                assertThrows(IllegalArgumentException.class, () -> child.bindEmission(rootEnergy));
                child.bindEmission(childEnergy);
                assertTrue(stack.isCurrentEmission(childEnergy));
                assertFalse(stack.isCurrentEmission(rootEnergy));
                assertThrows(IllegalArgumentException.class, () -> stack.requireDestinationPair(pair));
                child.enterOutput();
                assertDoesNotThrow(() -> stack.requireDestinationPair(pair));
                assertThrows(IllegalArgumentException.class, () -> stack.requireDestinationPair(
                        new Destination(rootColor, AlphaEncoding.PREMULTIPLIED, childEnergy)));
                stack.noteEmissionWrite(rootEnergy);
            }
            assertSame(rootEnergy, root.writtenEmission());
            assertTrue(stack.hasWrittenEmission(rootColor));
            assertFalse(stack.directWritable(pair));
            assertFalse(stack.protects(childEnergy));
        }
        assertFalse(stack.protects(rootEnergy));
    }

    @Test
    void emissionTransportValidatesIndependentInputsBeforeWrites() {
        var coverage = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var incoming = view(texture(GpuFormat.RGBA16_FLOAT), 0, 320, 180, false);
        var previous = view(texture(GpuFormat.RGBA16_FLOAT), 0, 320, 180, false);
        var scratch = view(texture(GpuFormat.RGBA16_FLOAT), 0, 320, 180, false);
        assertDoesNotThrow(() -> UiEmissionTransport.validate(coverage, incoming, previous, scratch));
        assertDoesNotThrow(() -> UiEmissionTransport.validate(coverage, null, previous, scratch));
        assertThrows(IllegalArgumentException.class, () -> UiEmissionTransport.validate(coverage, incoming, previous, incoming));
        assertThrows(IllegalArgumentException.class, () -> UiEmissionTransport.validate(coverage, incoming, previous, previous));
        assertThrows(IllegalArgumentException.class, () -> UiEmissionTransport.validate(coverage, previous, previous, scratch));
        assertThrows(IllegalArgumentException.class, () -> UiEmissionTransport.validate(coverage, incoming, previous,
                view(texture(GpuFormat.RGBA16_FLOAT), 0, 160, 90, false)));
        var a = UiEmissionTransport.descriptor(320, 180, false);
        var b = UiEmissionTransport.descriptor(320, 180, true);
        assertEquals(GpuFormat.RGBA16_FLOAT, a.colorFormat());
        assertEquals(a.compatibilityKey(), b.compatibilityKey());
        assertNotEquals(a.logicalKey(), b.logicalKey());
        assertNotEquals(a.logicalKey(), UiBloomPass.descriptor(320, 180, 0).logicalKey());
    }

    @Test
    void nestedCompositionRejectsAncestorSourcesAndReservedDestinationPairs() {
        var stack = new UiIsolatedSourceStack();
        var source = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var childSource = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var parent = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var parentEnergy = view(texture(GpuFormat.RGBA16_FLOAT), 0, 320, 180, false);
        var replay = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var replayEnergy = view(texture(GpuFormat.RGBA16_FLOAT), 0, 320, 180, false);
        var sourcePair = new Destination(source, AlphaEncoding.PREMULTIPLIED);
        var parentPair = new Destination(parent, AlphaEncoding.PREMULTIPLIED, parentEnergy);
        var replayPair = new Destination(replay, AlphaEncoding.PREMULTIPLIED, replayEnergy);
        try (var root = stack.enter()) {
            root.bind(source, parent, replay);
            root.protectDestinations(parentPair, replayPair);
            assertDoesNotThrow(() -> stack.requireDestinationPair(sourcePair));
            assertThrows(IllegalArgumentException.class,
                    () -> stack.requireDestinationPair(new Destination(source, AlphaEncoding.OPAQUE)));
            assertThrows(IllegalArgumentException.class,
                    () -> stack.requireDestinationPair(parentPair));
            try (var child = stack.enter()) {
                child.bind(childSource, source, null);
                child.protectDestinations(sourcePair, null);
                assertDoesNotThrow(() -> stack.requireDestinationPair(
                        new Destination(childSource, AlphaEncoding.PREMULTIPLIED)));
                assertThrows(IllegalArgumentException.class,
                        () -> stack.requireDestinationPair(sourcePair));
                assertThrows(IllegalArgumentException.class,
                        () -> stack.requireDestinationPair(parentPair));
                assertThrows(IllegalArgumentException.class,
                        () -> stack.requireDestinationPair(replayPair));
                child.enterOutput();
                assertDoesNotThrow(() -> stack.requireDestinationPair(sourcePair));
                assertThrows(IllegalArgumentException.class, () -> stack.requireDestinationPair(parentPair));
                assertThrows(IllegalArgumentException.class, () -> stack.requireDestinationPair(replayPair));
            }
            root.enterOutput();
            assertDoesNotThrow(() -> stack.requireDestinationPair(parentPair));
            assertDoesNotThrow(() -> stack.requireDestinationPair(replayPair));
            assertThrows(IllegalArgumentException.class,
                    () -> stack.requireDestinationPair(new Destination(parent, AlphaEncoding.PREMULTIPLIED)));
            assertThrows(IllegalArgumentException.class,
                    () -> stack.requireDestinationPair(new Destination(parent, AlphaEncoding.OPAQUE, parentEnergy)));
            assertThrows(IllegalArgumentException.class,
                    () -> stack.requireDestinationPair(new Destination(parent, AlphaEncoding.PREMULTIPLIED, replayEnergy)));
        }
    }

    @Test
    void preparedCompositeRejectsAnOccupiedIsolatedSourceBeforeAnyWork() {
        var target = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var activeSource = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var primary = new Destination(target, AlphaEncoding.OPAQUE);
        var spec = new UiCompositeSpec(new UiCompositeSpec.Blend(UiBackdropBlendMode.NORMAL, 1f), 1f);
        var stack = UiSurfaceCompositor.activeSourceStack();
        try (var lease = stack.enter()) {
            lease.bind(activeSource, null, null);
            assertTrue(stack.protects(activeSource));
            assertThrows(IllegalArgumentException.class, () -> UiSurfaceCompositor.compositePrepared(
                    activeSource, AlphaEncoding.PREMULTIPLIED, primary, null, spec));
        }
        assertFalse(stack.protects(activeSource));
        assertDoesNotThrow(() -> UiSurfaceCompositor.discardTransientState());
    }

    @Test
    void frameDiscardAbortsActiveLeasesAndReleasesTheirPairs() {
        var stack = UiSurfaceCompositor.activeSourceStack();
        var source = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var energy = view(texture(GpuFormat.RGBA16_FLOAT), 0, 320, 180, false);
        var destination = new Destination(source, AlphaEncoding.PREMULTIPLIED, energy);
        try (var lease = stack.enter()) {
            lease.bind(source, null, null);
            lease.bindEmission(energy);
            assertTrue(stack.protects(source));
            assertTrue(stack.protects(energy));
            assertDoesNotThrow(() -> stack.requireDestinationPair(destination));
            UiBlurResources.onFrameDiscarded();
            assertFalse(stack.protects(source));
            assertFalse(stack.protects(energy));
            assertFalse(stack.isCurrent(source));
        }
        assertFalse(stack.protects(source));
        assertFalse(stack.isCurrent(source));
        assertDoesNotThrow(() -> UiBlurResources.onFrameDiscarded());
    }

    private static GpuTexture texture(GpuFormat format) {
        return (GpuTexture) Proxy.newProxyInstance(GpuTexture.class.getClassLoader(),
                new Class<?>[]{GpuTexture.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getFormat" -> format;
                    case "isClosed" -> false;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static GpuTextureView view(GpuTexture texture, int mip, int width, int height, boolean closed) {
        return (GpuTextureView) Proxy.newProxyInstance(GpuTextureView.class.getClassLoader(),
                new Class<?>[]{GpuTextureView.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "texture" -> texture;
                    case "isClosed" -> closed;
                    case "baseMipLevel" -> mip;
                    case "getWidth" -> width;
                    case "getHeight" -> height;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }
}
