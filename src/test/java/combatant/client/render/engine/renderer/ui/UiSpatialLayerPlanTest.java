/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendMode;
import combatant.client.render.engine.ui.effect.UiCompositeSpec;
import combatant.client.render.engine.ui.effect.UiCoverageFilter;
import combatant.client.render.engine.ui.effect.UiSpatialEffect;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UiSpatialLayerPlanTest {
    private static final ViewportContext VIEWPORT = new ViewportContext(640, 360, 2f, 320f, 180f, 2f,
            ViewportContext.ProjectionMode.SCALED, new Matrix4f());

    @Test
    void resolvedPlanMatchesListGeometryCountsAndStaleComparisons() {
        UiSpatialEffect outerShadow = new UiSpatialEffect(UiSpatialEffect.Kind.SHADOW,
                UiSpatialEffect.Placement.OUTER, new UiCoverageFilter(2f, 0.5f),
                3f, 4f, 0xFF112233, 0.6f);
        UiSpatialEffect innerShadow = new UiSpatialEffect(UiSpatialEffect.Kind.SHADOW,
                UiSpatialEffect.Placement.INNER, new UiCoverageFilter(1.5f, 0.25f),
                -2f, 1f, 0x80223344, 1f);
        UiSpatialEffect glow = new UiSpatialEffect(UiSpatialEffect.Kind.GLOW,
                UiSpatialEffect.Placement.OUTER, new UiCoverageFilter(1.25f, -0.3f),
                0f, 0f, 0xFFFFFFFF, 2f);
        List<UiSpatialEffect> layers = List.of(outerShadow, innerShadow, glow);
        List<UiSpatialEffect.Resolved> resolved = UiSurfaceCompositor.resolveSpatialLayers(
                160, 90, VIEWPORT, layers);
        var plan = new UiSpatialLayerPlan();

        plan.resolve(160, 90, VIEWPORT, layers);

        assertEquals(layers.size(), plan.size());
        assertTrue(plan.matches(resolved));
        assertFalse(plan.isEmpty());
        assertEquals(UiSpatialLayers.scratchCount(resolved), UiSpatialLayers.scratchCount(plan));
        assertEquals(UiSpatialLayers.emissionScratchCount(resolved), UiSpatialLayers.emissionScratchCount(plan));
        for (int index = 0; index < layers.size(); index++) {
            var expected = resolved.get(index);
            assertEquals(expected.effect(), plan.effect(index));
            assertEquals(expected.support().radiusX(), plan.radiusX(index), 0f);
            assertEquals(expected.support().radiusY(), plan.radiusY(index), 0f);
            assertEquals(expected.support().spreadX(), plan.spreadX(index), 0f);
            assertEquals(expected.support().spreadY(), plan.spreadY(index), 0f);
            assertEquals(expected.support().identity(), plan.supportIdentity(index));
            assertEquals(expected.offsetX(), plan.offsetX(index), 0f);
            assertEquals(expected.offsetY(), plan.offsetY(index), 0f);
        }

        assertFalse(plan.matches(UiSurfaceCompositor.resolveSpatialLayers(320, 180, VIEWPORT, layers)));
        UiSpatialEffect inactive = new UiSpatialEffect(UiSpatialEffect.Kind.SHADOW,
                UiSpatialEffect.Placement.OUTER, new UiCoverageFilter(1f, 0f),
                0f, 0f, 0xFF112233, 0f);
        List<UiSpatialEffect> mixed = List.of(outerShadow, inactive, innerShadow, glow);
        List<UiSpatialEffect.Resolved> activeResolved = UiSurfaceCompositor.resolveSpatialLayers(
                160, 90, VIEWPORT, UiSurfaceCompositor.activeSpatialLayers(mixed));
        plan.resolve(160, 90, VIEWPORT, mixed);
        assertTrue(plan.matches(activeResolved));
        assertEquals(3, plan.size());
        assertTrue(plan.matchesResolution(160, 90, VIEWPORT));
        assertFalse(plan.matchesResolution(320, 180, VIEWPORT));
        var larger = new ArrayList<UiSpatialEffect>(layers);
        for (int index = 0; index < 6; index++) larger.add(innerShadow);
        plan.resolve(160, 90, VIEWPORT, larger);
        assertTrue(plan.matches(UiSurfaceCompositor.resolveSpatialLayers(160, 90, VIEWPORT, larger)));
        plan.resolve(160, 90, VIEWPORT, List.of(innerShadow));
        assertTrue(plan.matches(UiSurfaceCompositor.resolveSpatialLayers(160, 90, VIEWPORT, List.of(innerShadow))));
        plan.clear();
        assertTrue(plan.isEmpty());
        assertEquals(0, plan.size());
    }

    @Test
    void planValidationMatchesResolvedEmissionContract() {
        UiSpatialEffect inner = new UiSpatialEffect(UiSpatialEffect.Kind.GLOW,
                UiSpatialEffect.Placement.INNER, new UiCoverageFilter(0f, 0f), 0f, 0f, 0xFFFFFFFF, 16f);
        UiSpatialEffect outer = new UiSpatialEffect(UiSpatialEffect.Kind.GLOW,
                UiSpatialEffect.Placement.OUTER, new UiCoverageFilter(0f, 0f), 0f, 0f, 0xFFFFFFFF, 1f);
        var plan = new UiSpatialLayerPlan();
        var normal = new UiCompositeSpec(new UiCompositeSpec.Blend(UiBackdropBlendMode.NORMAL, 1f), 1f);

        plan.resolve(160, 90, VIEWPORT, List.of(inner));
        UiSurfaceCompositor.validateEmissionContract(plan, false, normal);
        plan.resolve(160, 90, VIEWPORT, List.of(outer));
        assertThrows(IllegalArgumentException.class,
                () -> UiSurfaceCompositor.validateEmissionContract(plan, false, normal));
        var sixteen = plan16Layers(inner);
        plan.resolve(160, 90, VIEWPORT, sixteen);
        UiSurfaceCompositor.validateEmissionContract(plan, true, normal);
        assertEquals(16, plan.size());
        var seventeen = new ArrayList<UiSpatialEffect>(sixteen);
        seventeen.add(inner);
        plan.resolve(160, 90, VIEWPORT, seventeen);
        assertThrows(IllegalArgumentException.class,
                () -> UiSurfaceCompositor.validateEmissionContract(plan, true, normal));
        assertEquals(17, plan.size());
    }

    @Test
    void failedResolveClearsPartialStorageAndAllowsReuse() {
        UiSpatialEffect valid = new UiSpatialEffect(UiSpatialEffect.Kind.SHADOW,
                UiSpatialEffect.Placement.INNER, new UiCoverageFilter(1f, 0.25f),
                0f, 0f, 0xFF112233, 1f);
        UiSpatialEffect invalidOffset = new UiSpatialEffect(UiSpatialEffect.Kind.SHADOW,
                UiSpatialEffect.Placement.OUTER, new UiCoverageFilter(1f, 0f),
                1000f, 0f, 0xFF112233, 1f);
        var plan = new UiSpatialLayerPlan();

        assertThrows(IllegalArgumentException.class,
                () -> plan.resolve(160, 90, VIEWPORT, List.of(valid, invalidOffset)));
        assertTrue(plan.isEmpty());
        assertEquals(0, plan.size());

        plan.resolve(160, 90, VIEWPORT, List.of(valid));
        assertTrue(plan.matches(UiSurfaceCompositor.resolveSpatialLayers(160, 90, VIEWPORT, List.of(valid))));

        assertThrows(NullPointerException.class,
                () -> plan.resolve(160, 90, VIEWPORT, java.util.Arrays.asList(valid, null)));
        assertTrue(plan.isEmpty());
        plan.resolve(160, 90, VIEWPORT, List.of(valid));
        assertEquals(1, plan.size());
    }

    private static List<UiSpatialEffect> plan16Layers(UiSpatialEffect layer) {
        var result = new ArrayList<UiSpatialEffect>(16);
        for (int index = 0; index < 16; index++) result.add(layer);
        return result;
    }
}
