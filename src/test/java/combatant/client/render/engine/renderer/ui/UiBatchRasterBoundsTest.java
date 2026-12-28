/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import org.junit.jupiter.api.Test;

import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.batch.UiRenderDescriptor;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.ui.material.UiMaterialLightingSpec;
import combatant.client.render.engine.ui.material.UiSurfaceMaterialSpec;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class UiBatchRasterBoundsTest {
    @Test
    void touchingOrOverlappingRasterCoverageCannotBeCrossed() {
        UiBatchRasterBounds bounds = new UiBatchRasterBounds();
        bounds.set(0, 0, 10, 10);
        assertFalse(bounds.disjoint(10, 0, 20, 10));
        assertFalse(bounds.disjoint(9, 9, 20, 20));
        assertFalse(bounds.disjoint(1, 1, 2, 2));
        assertTrue(bounds.disjoint(10.01f, 0, 20, 10));
        assertTrue(bounds.disjoint(0, -20, 10, -1));
    }

    @Test
    void appendedCoverageExpandsTheWholePhysicalBatch() {
        UiBatchRasterBounds bounds = new UiBatchRasterBounds();
        bounds.set(0, 0, 10, 10);
        assertTrue(bounds.disjoint(15, 15, 25, 25));
        bounds.include(20, 20, 30, 30);
        assertFalse(bounds.disjoint(15, 15, 25, 25));
        assertTrue(bounds.disjoint(31, 31, 40, 40));
    }

    @Test
    void unknownCoverageNeverBecomesKnownByAppendingOnePrimitive() {
        UiBatchRasterBounds bounds = new UiBatchRasterBounds();
        assertFalse(bounds.disjoint(100, 100, 200, 200));
        bounds.set(0, 0, 10, 10);
        bounds.clear();
        bounds.include(0, 0, 5, 5);
        assertFalse(bounds.disjoint(100, 100, 200, 200));
        bounds.set(0, 0, 5, 5);
        assertTrue(bounds.disjoint(100, 100, 200, 200));
        bounds.include(Float.NaN, 0, 5, 5);
        assertFalse(bounds.disjoint(100, 100, 200, 200));
    }

    @Test
    void rejectsNonFiniteAndDegenerateBounds() {
        assertFalse(UiBatchRasterBounds.valid(0, 0, 0, 10));
        assertFalse(UiBatchRasterBounds.valid(1, 0, 0, 10));
        assertFalse(UiBatchRasterBounds.valid(0, 0, 10, Float.POSITIVE_INFINITY));
        assertFalse(UiBatchRasterBounds.valid(Float.NaN, 0, 10, 10));
        assertTrue(UiBatchRasterBounds.valid(-20, -20, -10, -10));
        UiBatchRasterBounds bounds = new UiBatchRasterBounds();
        bounds.set(0, 0, 10, 10);
        assertFalse(bounds.disjoint(20, 20, Float.POSITIVE_INFINITY, 30));
    }

    @Test
    void outsideCullsOnlyKnownBoundsOutsideViewportOrScissor() {
        var viewport = new ViewportContext(1000, 500, 1f, 1000f, 500f, 1f, null, null);
        var none = new UiClipDecision.Decision(UiClipDecision.Mode.NONE, null, UiClipSnapshot.NONE);
        UiBatchRasterBounds bounds = new UiBatchRasterBounds();
        assertFalse(bounds.outside(none, viewport));

        bounds.set(1100, 100, 1200, 200);
        assertTrue(bounds.outside(none, viewport));
        bounds.set(900, 100, 950, 200);
        assertFalse(bounds.outside(none, viewport));

        var scissored = new UiClipDecision.Decision(UiClipDecision.Mode.NONE,
                new combatant.client.render.engine.rhi.scissor.GlobalScissorState.Snapshot(100, 100, 200, 200),
                UiClipSnapshot.NONE);
        bounds.set(350, 150, 400, 200);
        assertTrue(bounds.outside(scissored, viewport));
        bounds.set(150, 150, 250, 200);
        assertFalse(bounds.outside(scissored, viewport));

        bounds.clear();
        assertFalse(bounds.outside(none, viewport));
    }

    @Test
    void materialBatchesCanBeReorderedAcrossDisjointGeometryOnly() {
        UiRenderDescriptor material = UiBatchDescriptors.MATERIAL_PRIMITIVE;
        UiSurfaceMaterialSpec.Mode mode = UiSurfaceMaterialSpec.Mode.values()[0];
        DrawBatch target = materialBatch(material, 0, 0, 10, 10, mode, UiMaterialLightingSpec.Source.NONE);
        DrawBatch disjoint = geometryBatch(UiBatchDescriptors.PRIMITIVE, 50, 50, 60, 60);
        List<Object> order = List.of(target, disjoint);

        assertSame(target, UiBatchRasterBounds.findMaterial(order, material, mode,
                UiMaterialLightingSpec.Source.NONE, UiScissorSnapshot.NONE, UiClipSnapshot.NONE,
                UiEffectChain.NONE, 70, 70, 80, 80, null));

        List<Object> overlapping = List.of(target, geometryBatch(UiBatchDescriptors.PRIMITIVE, 70, 70, 80, 80));
        assertNull(UiBatchRasterBounds.findMaterial(overlapping, material, mode,
                UiMaterialLightingSpec.Source.NONE, UiScissorSnapshot.NONE, UiClipSnapshot.NONE,
                UiEffectChain.NONE, 75, 75, 85, 85, null));

        DrawBatch unknown = new DrawBatch(UiBatchDescriptors.PRIMITIVE);
        unknown.begin(null, null, UiScissorSnapshot.NONE, UiClipSnapshot.NONE);
        List<Object> unknownBarrier = List.of(target, unknown);
        assertNull(UiBatchRasterBounds.findMaterial(unknownBarrier, material, mode,
                UiMaterialLightingSpec.Source.NONE, UiScissorSnapshot.NONE, UiClipSnapshot.NONE,
                UiEffectChain.NONE, 70, 70, 80, 80, null));

        assertNull(UiBatchRasterBounds.findMaterial(order, UiBatchDescriptors.MATERIAL_SCENE_PRIMITIVE,
                mode, UiMaterialLightingSpec.Source.NONE, UiScissorSnapshot.NONE, UiClipSnapshot.NONE,
                UiEffectChain.NONE, 70, 70, 80, 80, null));
        assertTrue(UiBatchRasterBounds.supports(material));
        assertTrue(UiBatchRasterBounds.supports(UiBatchDescriptors.MATERIAL_TEXTURED_PRIMITIVE));
        assertFalse(UiBatchRasterBounds.supports(UiBatchDescriptors.MATERIAL_SCENE_PRIMITIVE));
    }

    @Test
    void texturedMaterialBatchRequiresMatchingMaterialMode() {
        UiRenderDescriptor material = UiBatchDescriptors.MATERIAL_TEXTURED_PRIMITIVE;
        UiSurfaceMaterialSpec.Mode[] modes = UiSurfaceMaterialSpec.Mode.values();
        UiSurfaceMaterialSpec.Mode firstMode = modes[0];
        UiSurfaceMaterialSpec.Mode secondMode = modes.length > 1 ? modes[1] : modes[0];
        DrawBatch target = materialBatch(material, 0, 0, 10, 10, firstMode, UiMaterialLightingSpec.Source.NONE);
        List<Object> order = List.of(target);

        assertSame(target, UiBatchRasterBounds.findMaterial(order, material, firstMode,
                UiMaterialLightingSpec.Source.NONE, UiScissorSnapshot.NONE, UiClipSnapshot.NONE,
                UiEffectChain.NONE, 70, 70, 80, 80, null));
        if (firstMode != secondMode) {
            assertNull(UiBatchRasterBounds.findMaterial(order, material, secondMode,
                    UiMaterialLightingSpec.Source.NONE, UiScissorSnapshot.NONE, UiClipSnapshot.NONE,
                    UiEffectChain.NONE, 70, 70, 80, 80, null));
        }
        assertNull(UiBatchRasterBounds.findMaterial(order, material, firstMode,
                UiMaterialLightingSpec.Source.CURRENT_TARGET, UiScissorSnapshot.NONE, UiClipSnapshot.NONE,
                UiEffectChain.NONE, 70, 70, 80, 80, null));
    }

    private static DrawBatch materialBatch(UiRenderDescriptor type, float left, float top, float right, float bottom,
                                           UiSurfaceMaterialSpec.Mode mode, UiMaterialLightingSpec.Source source) {
        DrawBatch batch = geometryBatch(type, left, top, right, bottom);
        batch.materialMode = mode;
        batch.materialLightingSource = source;
        return batch;
    }

    private static DrawBatch geometryBatch(UiRenderDescriptor type, float left, float top, float right, float bottom) {
        DrawBatch batch = new DrawBatch(type);
        batch.begin(null, null, UiScissorSnapshot.NONE, UiClipSnapshot.NONE);
        batch.rasterBounds.set(left, top, right, bottom);
        return batch;
    }
}
