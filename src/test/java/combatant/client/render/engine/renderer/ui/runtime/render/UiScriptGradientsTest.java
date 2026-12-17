/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.primitive.UiPaintComponent;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptEngineProvider;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptGradients;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptMaterialMetadata;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptSurfaceTree;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptComponent;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptModuleId;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptTestModules;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptRenderContext;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiStrokeAlignment;
import combatant.client.render.engine.ui.geometry.impl.UiAnalyticOutline;
import combatant.client.render.engine.ui.material.UiGradient;
import combatant.client.render.engine.ui.material.UiGradientDescriptor;
import combatant.client.render.engine.ui.material.UiGradientStops;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiTintBandMaterial;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

final class UiScriptGradientsTest {
    private static String library(String name) throws Exception {
        try (var stream = Objects.requireNonNull(UiScriptGradientsTest.class.getResourceAsStream(
                "/assets/combatant/ui/api/" + name))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test void actualScriptCandidateLowersToIndependentNativeBoxSlots() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/gradient.js");
        var module = UiScriptTestModules.load(Map.of(
                UiScriptModuleId.of("combatant:api/range.js"), library("range.js"),
                UiScriptModuleId.of("combatant:api/paint.js"), library("paint.js"),
                UiScriptModuleId.of("combatant:api/gradient.js"), library("gradient.js"), entry, """
                import { gradient } from '../api/gradient.js';
                export function render(ctx) {
                  const root = ui.panel({key:'box',style:{width:200,height:80,borderWidth:3},
                    meta:{marker:'keep'},children:[ui.text('label')]});
                  const stops = [{color:'#000000'},{color:'#80FF0000',at:.25},
                    {color:'#00FF00',at:.25},{color:'#FFFFFF'}];
                  if (ctx.props.mode === 'mixed') {
                    stops[1].at = {fraction:.25,px:10};
                    stops[2].at = {fraction:.25,px:10};
                  }
                  const bg = gradient.background(gradient.linear(stops,{angle:0}));
                  const border = gradient.border(gradient.radial(stops,{radiusX:.75,radiusY:.5}));
                  if (ctx.props.mode === 'absent') return root;
                  const both = ui.modify(root,bg,border);
                  if (ctx.props.mode === 'invalid') return {...both,meta:{...both.meta,gradientPaint:{
                    ...both.meta.gradientPaint,border:{...both.meta.gradientPaint.border,radiusX:0}}}};
                  if (ctx.props.mode === 'forged') return {...root,props:{borderPaint:{}}};
                  if (ctx.props.mode === 'nested') return ui.panel({key:'outer',children:[both]});
                  if (ctx.props.mode === 'combined') return {...both,meta:{...both.meta,overrides:{}}};
                  return both;
                }
                """), entry);
        try (var engine = UiScriptEngineProvider.javet(); var instance = engine.openInstance()) {
            var context = new UiScriptRenderContext(1, 0, 0, 200, 80, UiProps.of("mode", "normal"));
            var script = UiScriptComponent.bind(instance, module);
            var component = UiScriptGradients.bind(script, true, true);
            var detached = script.render(context);
            assertTrue(detached.isDetachedSnapshot());
            assertThrows(IllegalArgumentException.class, () -> UiScriptGradients.project(detached, true, false));
            var root = UiScriptGradients.project(detached, true, true);
            assertFalse(root.isDetachedSnapshot());
            assertEquals("keep", root.metadata().get("marker"));
            assertSame(detached.children().getFirst(), root.children().getFirst());
            assertFalse(detached.props().containsKey("backgroundPaint"));
            var reconciler = new UiReconciler();
            var mounted = reconciler.reconcile(null, root);
            var background = assertInstanceOf(UiGradientDescriptor.Binding.class, mounted.props().get("backgroundPaint"));
            var border = assertInstanceOf(UiGradientDescriptor.Binding.class, mounted.props().get("borderPaint"));
            assertNotSame(background, border);
            var paint = UiBoxRenderer.nativeBackgroundPaint(background, -1, UiRect.of(10,20,200,80), 1, .5f);
            assertInstanceOf(UiGradient.Linear.class, paint.gradient().domain());
            var stops = paint.gradient().stops();
            assertEquals(4, stops.count());
            assertEquals(.25f, stops.position(1));
            assertEquals(.25f, stops.position(2));
            assertEquals(0x40ff0000, stops.color(1));
            assertEquals(0x8000ff00, stops.sampleArgb(.25));
            var draw = assertInstanceOf(UiPaintComponent.PaintOperation.class,
                    UiBoxRenderer.nativeBorderOperation(border, new UiBounds(10,20,200,80), 8, 3, 1, 1));
            assertInstanceOf(UiGradient.Radial.class, draw.paint().gradient().domain());
            var outline = assertInstanceOf(UiAnalyticOutline.class, draw.geometry());
            assertEquals(UiStrokeAlignment.INSIDE, outline.alignment());
            assertEquals(3f, outline.thickness());
            for (String mode : List.of("invalid", "forged", "nested", "combined")) {
                assertThrows(IllegalArgumentException.class, () -> reconciler.reconcile(mounted,
                        component.render(new UiScriptRenderContext(2, 0, 0, 200, 80, UiProps.of("mode", mode)))));
                assertSame(background, mounted.props().get("backgroundPaint"));
                assertSame(border, mounted.props().get("borderPaint"));
            }
            var mixed = component.render(new UiScriptRenderContext(3, 0, 0, 200, 80, UiProps.of("mode", "mixed")));
            var mixedBg = assertInstanceOf(UiGradientDescriptor.Binding.class, mixed.props().get("backgroundPaint"));
            var mixedBorder = assertInstanceOf(UiGradientDescriptor.Binding.class, mixed.props().get("borderPaint"));
            // Actual transport -> decoder -> native reference geometry. With scale 2, the
            // 200-unit render width corresponds to 100 logical units.
            var mixedPaint = UiBoxRenderer.nativeBackgroundPaint(mixedBg, -1, UiRect.of(10,20,200,80), 2, 1);
            assertEquals(.35f, mixedPaint.gradient().stops().position(1), 1e-6f);
            assertEquals(.35f, mixedPaint.gradient().stops().position(2), 1e-6f);
            assertEquals(0xff00ff00, mixedPaint.gradient().stops().sampleArgb(mixedPaint.gradient().stops().position(2)));
            var resized = UiBoxRenderer.nativeBackgroundPaint(mixedBg, -1, UiRect.of(10,20,400,80), 2, 1);
            assertEquals(.30f, resized.gradient().stops().position(1), 1e-6f);
            var mixedDraw = assertInstanceOf(UiPaintComponent.PaintOperation.class,
                    UiBoxRenderer.nativeBorderOperation(mixedBorder, new UiBounds(10,20,200,80), 8, 3, 2, 1));
            assertEquals(.25f + 10f/75f, mixedDraw.paint().gradient().stops().position(1), 1e-6f);
            var absent = component.render(new UiScriptRenderContext(4, 0, 0, 200, 80, UiProps.of("mode", "absent")));
            assertTrue(absent.isDetachedSnapshot());
            assertSame(absent, UiScriptGradients.project(absent, true, true));
            assertSame(mounted, reconciler.reconcile(mounted, absent));
            assertFalse(mounted.props().containsKey("backgroundPaint"));
            assertFalse(mounted.props().containsKey("borderPaint"));
        }
    }

    @Test void scriptShapePaintPublishesThroughTheKeyedTree() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/shape-gradient.js");
        var module = UiScriptTestModules.load(Map.of(
                UiScriptModuleId.of("combatant:api/range.js"), library("range.js"),
                UiScriptModuleId.of("combatant:api/paint.js"), library("paint.js"),
                UiScriptModuleId.of("combatant:api/gradient.js"), library("gradient.js"), entry, """
                import { gradient } from '../api/gradient.js';
                export function render(ctx) {
                  const stops = [{color:'#000000'}, {color:'#80FF0000',at:.25}, {color:'#FFFFFF'}];
                  const shape = ui.shape({key:'shape', props:{shape:ctx.props.shape,strokeWidth:3},
                    style:{width:100,height:50}});
                  return ui.panel({key:'root',children:[ui.modify(shape,
                    gradient.fill(gradient.linear(stops,{angle:0})),
                    gradient.stroke(gradient.radial(stops)))]});
                }
                """), entry);
        try (var engine = UiScriptEngineProvider.javet(); var instance = engine.openInstance()) {
            var script = UiScriptComponent.bind(instance, module);
            var detached = script.render(new UiScriptRenderContext(1, 0, 0, 100, 50, UiProps.of("shape", "box")));
            assertTrue(detached.isDetachedSnapshot());
            var path = List.of(new UiScriptSurfaceTree.Segment("root", UiNodeType.PANEL),
                    new UiScriptSurfaceTree.Segment("shape", UiNodeType.SHAPE));
            var grants = Map.of(path, new UiScriptSurfaceTree.Grant(null, false, false, false, true, true));
            var registry = new UiAssetRegistry();
            var projected = UiScriptSurfaceTree.project(registry, detached, grants);
            var shape = projected.children().getFirst();
            var fill = assertInstanceOf(UiGradientDescriptor.Binding.class, shape.props().get("fill"));
            var stroke = assertInstanceOf(UiGradientDescriptor.Binding.class, shape.props().get("stroke"));
            var bounds = UiRect.of(0, 0, 100, 50);
            assertInstanceOf(UiGradient.Linear.class, fill.resolve(bounds, 1, 1).gradient().domain());
            assertInstanceOf(UiGradient.Radial.class, stroke.resolve(bounds, 1, 1).gradient().domain());
            assertEquals(.25f, fill.resolve(bounds, 1, 1).gradient().stops().position(1));
            assertFalse(detached.children().getFirst().props().containsKey("fill"));
            var bad = script.render(new UiScriptRenderContext(2, 0, 0, 100, 50, UiProps.of("shape", "rounded")));
            assertThrows(IllegalArgumentException.class, () -> UiScriptSurfaceTree.project(registry, bad, grants));
        }
    }

    @Test void scriptShapeMaterialAndStrokeUseOneOwnerCandidate() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/shape-material-stroke.js");
        var module = UiScriptTestModules.load(Map.of(
                UiScriptModuleId.of("combatant:api/range.js"), library("range.js"),
                UiScriptModuleId.of("combatant:api/paint.js"), library("paint.js"),
                UiScriptModuleId.of("combatant:api/gradient.js"), library("gradient.js"),
                UiScriptModuleId.of("combatant:api/materials.js"), library("materials.js"), entry, """
                import { gradient } from '../api/gradient.js';
                import { materials } from '../api/materials.js';
                export function render(ctx) {
                  const family = materials.define(ctx.props.material);
                  const stroke = gradient.stroke(gradient.linear([{color:'#000000'},{color:'#FFFFFF'}]));
                  const shape = ui.shape({key:'shape',props:{shape:'hexagon',fill:'#ffffff',strokeWidth:3},
                    style:{width:100,height:50}});
                  const material = family.shape({intensity:.25});
                  const node = !ctx.props.enabled ? ui.modify(shape,stroke) : ctx.props.reverse
                    ? ui.modify(shape,stroke,material) : ui.modify(shape,material,stroke);
                  return ui.panel({key:'root',children:[node]});
                }
                """), entry);
        var definition = UiTintBandMaterial.DEFINITION;
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition,
                UiMaterialContract.Inputs.NONE::equals);
        var metadata = UiScriptMaterialMetadata.describe(admission);
        var registry = new UiAssetRegistry();
        var path = List.of(new UiScriptSurfaceTree.Segment("root", UiNodeType.PANEL),
                new UiScriptSurfaceTree.Segment("shape", UiNodeType.SHAPE));
        var grants = Map.of(path, new UiScriptSurfaceTree.Grant(admission, false, false, false, false, true));
        try (var engine = UiScriptEngineProvider.javet(); var instance = engine.openInstance()) {
            var script = UiScriptComponent.bind(instance, module);
            var detached = script.render(new UiScriptRenderContext(1, 0, 0, 100, 50,
                    new UiProps(Map.of("material", metadata, "enabled", true, "reverse", false))));
            assertTrue(detached.isDetachedSnapshot());
            assertFalse(detached.children().getFirst().props().containsKey("material"));
            var reconciler = new UiReconciler();
            var mounted = reconciler.reconcile(null, UiScriptSurfaceTree.project(registry, detached, grants));
            var shape = mounted.children().getFirst();
            assertInstanceOf(UiRetainedMaterial.class, shape.props().get("material"));
            var stroke = assertInstanceOf(UiGradientDescriptor.Binding.class, shape.props().get("stroke"));
            assertEquals(-1, stroke.resolve(UiRect.of(0,0,100,50), 1, 1).gradient().stops().color(1));
            var reversed = script.render(new UiScriptRenderContext(2, 0, 0, 100, 50,
                    new UiProps(Map.of("material", metadata, "enabled", true, "reverse", true))));
            assertSame(mounted, reconciler.reconcile(mounted, UiScriptSurfaceTree.project(registry, reversed, grants)));
            assertSame(shape, mounted.children().getFirst());
            assertInstanceOf(UiRetainedMaterial.class, shape.props().get("material"));
            assertInstanceOf(UiGradientDescriptor.Binding.class, shape.props().get("stroke"));
            var removed = script.render(new UiScriptRenderContext(3, 0, 0, 100, 50,
                    new UiProps(Map.of("material", metadata, "enabled", false, "reverse", false))));
            assertSame(mounted, reconciler.reconcile(mounted, UiScriptSurfaceTree.project(registry, removed, grants)));
            assertSame(shape, mounted.children().getFirst());
            assertFalse(shape.props().containsKey("material"));
            assertInstanceOf(UiGradientDescriptor.Binding.class, shape.props().get("stroke"));
        }
    }

    @Test void mixedStopTransportUsesExactFieldsAndDefersSizeDependentPlacement() {
        var stops = List.of(Map.of("color", "#FF000000", "at", 0),
                Map.of("color", "#FFFFFFFF", "at", Map.of("fraction", .5, "px", -10)));
        var linear = new HashMap<String, Object>(Map.of("kind", "linear", "angle", 0, "offset", 0,
                "spread", "pad", "interpolation", "straight-srgb", "stops", stops));
        var descriptor = UiScriptGradients.decode(linear);
        assertEquals(.4f, descriptor.resolve(UiRect.of(0,0,100,50), 1).gradient().stops().position(1), 1e-6f);
        assertEquals(0f, descriptor.resolve(UiRect.of(0,0,10,50), 1).gradient().stops().position(1));
        var repeating = new HashMap<>(linear);
        repeating.put("spread", "repeat");
        assertThrows(IllegalArgumentException.class, () -> UiScriptGradients.decode(repeating));
        var conic = Map.of("kind", "conic", "centerX", .5, "centerY", .5, "angle", 0,
                "spread", "pad", "interpolation", "straight-srgb", "stops", stops);
        assertThrows(IllegalArgumentException.class, () -> UiScriptGradients.decode(conic));
        for (var position : List.of(Map.of("px", 1), Map.of("fraction", 0),
                Map.of("fraction", 0, "px", 1, "extra", true), Map.of("fraction", 0, "px", "1"),
                Map.of("fraction", 0, "px", Double.POSITIVE_INFINITY))) {
            var bad = new HashMap<>(linear);
            bad.put("stops", List.of(Map.of("color", "#FFFFFFFF", "at", position)));
            assertThrows(IllegalArgumentException.class, () -> UiScriptGradients.decode(bad));
        }
    }

    /** Raw detached transport must not erase a coordinate smaller than binary32. */
    @Test void decoderRejectsUnderflowWithoutDroppingCoordinates() {
        var descriptor = new HashMap<String, Object>(Map.of("kind", "linear", "angle", 0, "offset", 0,
                "spread", "pad", "interpolation", "straight-srgb", "stops", List.of(
                        Map.of("color", "#FF000000", "at", 0), Map.of("color", "#FFFFFFFF", "at", 1))));
        for (double value : new double[]{Double.MIN_VALUE, -Double.MIN_VALUE, 1e-50}) {
            var domain = new HashMap<>(descriptor);
            domain.put("offset", value);
            assertThrows(IllegalArgumentException.class, () -> UiScriptGradients.decode(domain));
            for (Object at : List.of(value, Map.of("fraction", 0, "px", value))) {
                var stops = new HashMap<>(descriptor);
                stops.put("stops", List.of(Map.of("color", "#FFFFFFFF", "at", at)));
                assertThrows(IllegalArgumentException.class, () -> UiScriptGradients.decode(stops));
            }
        }
        descriptor.put("offset", Float.MIN_VALUE);
        assertDoesNotThrow(() -> UiScriptGradients.decode(descriptor));
        descriptor.put("offset", -0d);
        assertDoesNotThrow(() -> UiScriptGradients.decode(descriptor));
    }

    @Test void decoderRejectsMalformedTransportWithoutInventingFallbacks() {
        var conic = new HashMap<String, Object>(Map.of("kind", "conic", "centerX", .5, "centerY", .5,
                "angle", 90, "spread", "repeat", "interpolation", "straight-srgb", "stops", List.of(
                        Map.of("color", "#FF000000", "at", 0), Map.of("color", "#FFFFFFFF", "at", .5))));
        var paint = UiScriptGradients.decode(conic).resolve(UiRect.of(0,0,100,50), 1);
        assertInstanceOf(UiGradient.Conic.class, paint.gradient().domain());
        assertEquals(UiGradientStops.Spread.REPEAT, paint.gradient().stops().spread());
        assertEquals(UiGradientStops.Interpolation.STRAIGHT_SRGB, paint.gradient().stops().interpolation());
        for (var entry : Map.of("kind", "mesh", "spread", "mirror", "angle", "90", "centerX", Double.NaN,
                "interpolation", "lab", "stops", List.of()).entrySet()) {
            var bad = new HashMap<>(conic);
            bad.put(entry.getKey(), entry.getValue());
            assertThrows(IllegalArgumentException.class, () -> UiScriptGradients.decode(bad));
        }
        conic.put("stops", List.of(Map.of("color", "#FF000000", "at", 0), Map.of("color", "#FFFFFFFF", "at", 0)));
        assertThrows(IllegalArgumentException.class, () -> UiScriptGradients.decode(conic));
    }
}
