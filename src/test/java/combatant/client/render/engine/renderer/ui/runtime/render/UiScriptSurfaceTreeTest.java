/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.draw.UiBlurSpec;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptBackdropBlur;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptGradients;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptMaterials;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptSurface;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptSurfaceTree;
import combatant.client.render.engine.renderer.ui.runtime.style.UiInlineStyle;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiGradientDescriptor;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.material.UiTintBandMaterial;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType.*;
import static org.junit.jupiter.api.Assertions.*;

final class UiScriptSurfaceTreeTest {
    private static final Map<String, Object> BLUR = Map.of("backdropBlur", Map.of(
            "radius", 12, "brightness", .75, "opacity", .5, "mask", Map.of("from", 0, "to", 1, "angle", 90)));
    private static final Map<String, Object> MATERIAL = Map.of("overrides", Map.of("intensity", .25));
    private static final UiScriptSurfaceTree.Grant BACKDROP = new UiScriptSurfaceTree.Grant(null, true, false, false, false, false);

    private static UiNodeSpec node(String key, UiNodeType type, Map<String, ?> meta, UiNodeSpec... children) {
        return node(key, type, UiProps.EMPTY, meta, children);
    }

    private static UiNodeSpec node(String key, UiNodeType type, UiProps props, Map<String, ?> meta,
                                   UiNodeSpec... children) {
        return UiNodeSpec.fromDetachedSnapshot(key, type, props, UiStyle.DEFAULT, "", UiInlineStyle.EMPTY,
                Map.of(), meta, List.of(children));
    }

    private static UiScriptSurfaceTree.Segment key(String key, UiNodeType type) {
        return new UiScriptSurfaceTree.Segment(key, type);
    }

    private static List<UiScriptSurfaceTree.Segment> path(String key) {
        return List.of(key("root", ROOT), key(key, PANEL));
    }

    private static UiNodeSpec root(UiNodeSpec... children) {
        return node("root", ROOT, Map.of(), children);
    }

    @Test void distinctGrantsSurviveReorderAndShareUnchangedBranches() {
        var definition = UiTintBandMaterial.DEFINITION;
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition,
                UiMaterialContract.Inputs.NONE::equals);
        var registry = new UiAssetRegistry();
        var text = node("label", TEXT, Map.of());
        var material = node("material", PANEL, MATERIAL, text);
        var blur = node("blur", PANEL, BLUR);
        var neutral = node("plain", PANEL, Map.of());
        var grants = Map.of(path("material"), new UiScriptSurfaceTree.Grant(admission, false, false, false, false, false),
                path("blur"), BACKDROP);
        var first = root(material, blur, neutral);
        var projected = UiScriptSurfaceTree.project(registry, first, grants);
        assertFalse(projected.isDetachedSnapshot());
        assertSame(text, projected.children().getFirst().children().getFirst());
        assertSame(neutral, projected.children().get(2));
        assertInstanceOf(UiRetainedMaterial.class, projected.children().getFirst().props().get("backgroundMaterial"));
        assertInstanceOf(UiBlurSpec.class, projected.children().get(1).props().get("backdropBlur"));
        assertTrue(first.isDetachedSnapshot());
        assertFalse(material.props().containsKey("backgroundMaterial"));
        assertFalse(blur.props().containsKey("backdropBlur"));
        var reordered = UiScriptSurfaceTree.project(registry, root(blur, neutral, material), grants);
        assertInstanceOf(UiBlurSpec.class, reordered.children().getFirst().props().get("backdropBlur"));
        assertSame(neutral, reordered.children().get(1));
        assertInstanceOf(UiRetainedMaterial.class, reordered.children().get(2).props().get("backgroundMaterial"));
        var empty = root(neutral);
        assertSame(empty, UiScriptSurfaceTree.project(registry, empty, grants));
        assertThrows(IllegalArgumentException.class, () -> UiScriptSurfaceTree.project(registry, projected, grants));
    }

    @Test void missingAmbiguousAndForgedPathsCannotAcquireSurfaceSlots() {
        var registry = new UiAssetRegistry();
        var blur = node("blur", PANEL, BLUR);
        assertThrows(IllegalArgumentException.class, () -> UiScriptSurfaceTree.project(registry, root(blur), Map.of()));
        assertThrows(IllegalArgumentException.class, () -> UiScriptSurfaceTree.project(registry,
                root(node("wrapper", PANEL, Map.of(), blur)), Map.of(path("blur"), BACKDROP)));
        assertThrows(IllegalArgumentException.class, () -> UiScriptSurfaceTree.project(registry,
                root(blur, node("blur", TEXT, Map.of())), Map.of(path("blur"), BACKDROP)));
        assertThrows(IllegalArgumentException.class, () -> UiScriptSurfaceTree.project(registry,
                root(node("", PANEL, Map.of(), blur)), Map.of(path("blur"), BACKDROP)));
        var forged = node("forged", PANEL, UiProps.fromDetachedSnapshot(Map.of("blurMask", Map.of())), Map.of());
        assertThrows(IllegalArgumentException.class, () -> UiScriptSurfaceTree.project(registry, root(forged), Map.of()));
        assertThrows(IllegalArgumentException.class, () -> UiScriptSurfaceTree.project(registry,
                root(node("blur", PANEL, MATERIAL)), Map.of(path("blur"), BACKDROP)));
        var nestedPath = List.of(key("root", ROOT), key("wrapper", PANEL), key("blur", PANEL));
        var nested = root(node("wrapper", PANEL, Map.of(), blur));
        var admitted = UiScriptSurfaceTree.project(registry, nested, Map.of(nestedPath, BACKDROP));
        assertInstanceOf(UiBlurSpec.class, admitted.children().getFirst().children().getFirst().props().get("backdropBlur"));
        assertFalse(admitted.children().getFirst().isDetachedSnapshot());
    }

    @Test void failedSiblingAndRevocationDoNotReplaceLastGoodTree() {
        var definition = UiTintBandMaterial.DEFINITION;
        var live = new AtomicReference<>(definition);
        var revoke = new AtomicBoolean(false);
        var firstAdmission = new UiMaterialContract.Admission<>(definition, live::get,
                UiMaterialContract.Inputs.NONE::equals);
        var secondAdmission = new UiMaterialContract.Admission<>(definition, () -> definition, inputs -> {
            if (revoke.get()) live.set(null);
            return UiMaterialContract.Inputs.NONE.equals(inputs);
        });
        var registry = new UiAssetRegistry();
        var first = node("first", PANEL, MATERIAL);
        var second = node("second", PANEL, MATERIAL);
        var grants = Map.of(path("first"), new UiScriptSurfaceTree.Grant(firstAdmission, false, false, false, false, false),
                path("second"), new UiScriptSurfaceTree.Grant(secondAdmission, false, false, false, false, false));
        var reconciler = new UiReconciler();
        var mounted = reconciler.reconcile(null, UiScriptSurfaceTree.project(registry, root(first, second), grants));
        var retainedFirst = mounted.children().getFirst().props().get("backgroundMaterial");
        var retainedSecond = mounted.children().get(1).props().get("backgroundMaterial");
        assertInstanceOf(UiRetainedMaterial.class, retainedFirst);
        assertInstanceOf(UiRetainedMaterial.class, retainedSecond);
        var invalid = node("second", PANEL, Map.of("overrides", Map.of("intensity", 2)));
        assertThrows(IllegalArgumentException.class, () -> reconciler.reconcile(mounted,
                UiScriptSurfaceTree.project(registry, root(first, invalid), grants)));
        assertFalse(first.props().containsKey("backgroundMaterial"));
        assertSame(retainedFirst, mounted.children().getFirst().props().get("backgroundMaterial"));
        assertSame(retainedSecond, mounted.children().get(1).props().get("backgroundMaterial"));
        // Both admitted separately, but the second policy revokes the first during
        // projection. Revalidate every used material before returning any new tree.
        revoke.set(true);
        assertThrows(IllegalArgumentException.class, () -> reconciler.reconcile(mounted,
                UiScriptSurfaceTree.project(registry, root(first, second), grants)));
        assertFalse(second.props().containsKey("backgroundMaterial"));
        assertSame(retainedFirst, mounted.children().getFirst().props().get("backgroundMaterial"));
        assertSame(retainedSecond, mounted.children().get(1).props().get("backgroundMaterial"));
    }

    private static Map<String, Object> gradient() {
        return Map.of("kind", "linear", "angle", 0, "offset", 0, "spread", "pad",
                "interpolation", "premultiplied-srgb", "stops", List.of(
                        Map.of("color", "#FF000000", "at", 0), Map.of("color", "#FFFFFFFF", "at", 1)));
    }

    @Test void gradientSlotsComposeOnlyWithIndependentNativeSurfaceRoutes() {
        var registry = new UiAssetRegistry();
        var definition = UiTintBandMaterial.DEFINITION;
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition,
                UiMaterialContract.Inputs.NONE::equals);
        var box = node("box", PANEL, Map.of("gradientPaint", Map.of("background", gradient(), "border", gradient()),
                "backdropBlur", BLUR.get("backdropBlur")));
        var material = node("material", PANEL, Map.of("overrides", MATERIAL.get("overrides"),
                "backdropBlur", BLUR.get("backdropBlur"), "gradientPaint", Map.of("border", gradient())));
        var grants = Map.of(path("box"), new UiScriptSurfaceTree.Grant(null, true, true, true, false, false),
                path("material"), new UiScriptSurfaceTree.Grant(admission, true, false, true, false, false));
        var neutral = node("label", TEXT, Map.of());
        var original = root(box, material, neutral);
        var projected = UiScriptSurfaceTree.project(registry, original, grants);
        var a = projected.children().getFirst();
        var b = projected.children().get(1);
        var background = assertInstanceOf(UiGradientDescriptor.Binding.class, a.props().get("backgroundPaint"));
        var border = assertInstanceOf(UiGradientDescriptor.Binding.class, a.props().get("borderPaint"));
        assertNotSame(background, border);
        assertInstanceOf(UiBlurSpec.class, a.props().get("backdropBlur"));
        assertInstanceOf(UiRetainedMaterial.class, b.props().get("backgroundMaterial"));
        assertInstanceOf(UiBlurSpec.class, b.props().get("backdropBlur"));
        assertInstanceOf(UiGradientDescriptor.Binding.class, b.props().get("borderPaint"));
        assertFalse(b.props().containsKey("backgroundPaint"));
        assertSame(neutral, projected.children().get(2));
        assertTrue(original.isDetachedSnapshot());
        assertFalse(box.props().containsKey("backgroundPaint"));
        var fill = UiBoxRenderer.nativeBackgroundPaint(background, null, UiRect.of(0, 0, 200, 80), 1, 1);
        assertNotNull(fill);
        assertNotNull(fill.gradient());
        assertNotNull(UiBoxRenderer.nativeBorderOperation(border, new UiBounds(0,0,200,80), 8, 2, 1, 1));
        assertNotNull(UiBoxRenderer.nativeBackdropBlurOperation(a.props().get("backdropBlur"),
                a.props().get("blurMask"), new UiBounds(0,0,200,80), 8, 1, 1));

        var reconciler = new UiReconciler();
        var mounted = reconciler.reconcile(null, projected);
        var mountedBox = mounted.children().getFirst();
        var mountedBorder = mountedBox.props().get("borderPaint");
        var forged = node("material", PANEL, UiProps.fromDetachedSnapshot(Map.of("borderPaint", Map.of())), Map.of());
        var conflict = node("material", PANEL, Map.of("overrides", MATERIAL.get("overrides"),
                "gradientPaint", Map.of("background", gradient())));
        var expanded = Map.of(path("box"), grants.get(path("box")),
                path("material"), new UiScriptSurfaceTree.Grant(admission, true, true, true, false, false));
        assertThrows(IllegalArgumentException.class, () -> reconciler.reconcile(mounted,
                UiScriptSurfaceTree.project(registry, root(box, conflict), expanded)));
        assertThrows(IllegalArgumentException.class, () -> UiScriptSurfaceTree.project(registry, root(box, forged), grants));
        assertThrows(IllegalArgumentException.class, () -> UiScriptSurfaceTree.project(registry, root(box),
                Map.of(path("box"), new UiScriptSurfaceTree.Grant(null, true, true, false, false, false))));
        assertSame(mountedBorder, mountedBox.props().get("borderPaint"));
        var removed = node("box", PANEL, Map.of("backdropBlur", BLUR.get("backdropBlur")));
        var updated = reconciler.reconcile(mounted, UiScriptSurfaceTree.project(registry, root(removed, material), grants));
        assertSame(mountedBox, updated.children().getFirst());
        assertFalse(mountedBox.props().containsKey("backgroundPaint"));
        assertFalse(mountedBox.props().containsKey("borderPaint"));
        assertInstanceOf(UiBlurSpec.class, mountedBox.props().get("backdropBlur"));
    }

    @Test void shapePaintUsesIndependentExactOwnerGrantsAndNativeAdmission() {
        var registry = new UiAssetRegistry();
        var shapePath = List.of(key("root", ROOT), key("shape", SHAPE));
        var grants = Map.of(shapePath, new UiScriptSurfaceTree.Grant(null, false, false, false, true, true));
        var meta = Map.<String, Object>of("gradientPaint", Map.of("fill", gradient(), "stroke", gradient()));
        var reconciler = new UiReconciler();
        var source = node("shape", SHAPE, UiProps.fromDetachedSnapshot(Map.of("shape", "box", "strokeWidth", 3)), meta);
        var candidate = root(source);
        var projected = UiScriptSurfaceTree.project(registry, candidate, grants);
        assertFalse(projected.isDetachedSnapshot());
        assertFalse(source.props().containsKey("fill"));
        var mounted = reconciler.reconcile(null, projected);
        var mountedShape = mounted.children().getFirst();
        var fill = assertInstanceOf(UiGradientDescriptor.Binding.class, mountedShape.props().get("fill"));
        var stroke = assertInstanceOf(UiGradientDescriptor.Binding.class, mountedShape.props().get("stroke"));
        assertNotSame(fill, stroke);
        assertEquals(-1, fill.resolve(UiRect.of(0, 0, 100, 50), 1, 1).gradient().stops().color(1));
        for (String shape : List.of("squircle", "hexagon", "compound-sdf")) {
            var other = node("shape", SHAPE, UiProps.fromDetachedSnapshot(Map.of("shape", shape)), meta);
            assertInstanceOf(UiGradientDescriptor.Binding.class,
                    UiScriptSurfaceTree.project(registry, root(other), grants).children().getFirst().props().get("fill"));
        }
        for (Map<String, Object> props : List.<Map<String, Object>>of(
                Map.of("shape", "rounded"), Map.of("shape", "box", "startColor", -1),
                Map.of("shape", "box", "strokeReactive", Map.of()), Map.of("shape", "box", "fill", -1),
                Map.of("shape", "hexagon", "materialMode", "ice"))) {
            var rejected = node("shape", SHAPE, UiProps.fromDetachedSnapshot(props), meta);
            assertThrows(IllegalArgumentException.class, () -> reconciler.reconcile(mounted,
                    UiScriptSurfaceTree.project(registry, root(rejected), grants)));
            assertSame(fill, mountedShape.props().get("fill"));
            assertSame(stroke, mountedShape.props().get("stroke"));
        }
        assertThrows(IllegalArgumentException.class, () -> UiScriptSurfaceTree.project(registry, candidate,
                Map.of(shapePath, new UiScriptSurfaceTree.Grant(null, false, true, true, true, false))));
        assertThrows(IllegalArgumentException.class, () -> UiScriptSurfaceTree.project(registry, candidate,
                Map.of(path("shape"), new UiScriptSurfaceTree.Grant(null, false, false, false, true, true))));
        var wrongChannel = node("shape", SHAPE, source.props(), Map.of("gradientPaint", Map.of("background", gradient())));
        assertThrows(IllegalArgumentException.class, () -> UiScriptSurfaceTree.project(registry, root(wrongChannel), grants));
        var strokeOnly = node("shape", SHAPE, UiProps.fromDetachedSnapshot(Map.of("shape", "box", "fill", -1)),
                Map.of("gradientPaint", Map.of("stroke", gradient())));
        assertSame(mounted, reconciler.reconcile(mounted, UiScriptSurfaceTree.project(registry, root(strokeOnly), grants)));
        assertSame(mountedShape, mounted.children().getFirst());
        assertEquals(-1, mountedShape.props().get("fill"));
        assertInstanceOf(UiGradientDescriptor.Binding.class, mountedShape.props().get("stroke"));
    }

    @Test void rootOnlyRoutesRefuseEveryUnconsumedSurfaceDeclarationAndNativeSlot() {
        var registry = new UiAssetRegistry();
        var definition = UiTintBandMaterial.DEFINITION;
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition,
                UiMaterialContract.Inputs.NONE::equals);
        var gradientMeta = Map.<String, Object>of("gradientPaint", Map.of("background", gradient()));
        var neutral = node("neutral", PANEL, Map.of());
        assertSame(neutral, UiScriptBackdropBlur.project(neutral));
        assertSame(neutral, UiScriptSurface.project(registry, admission, neutral));
        assertSame(neutral, UiScriptGradients.project(neutral, true, true));
        for (var meta : List.of(BLUR, MATERIAL, gradientMeta)) {
            var nested = node("outer", PANEL, Map.of(), node("child", PANEL, meta));
            assertThrows(IllegalArgumentException.class, () -> UiScriptBackdropBlur.project(nested));
            assertThrows(IllegalArgumentException.class, () -> UiScriptSurface.project(registry, admission, nested));
            assertThrows(IllegalArgumentException.class, () -> UiScriptGradients.project(nested, true, true));
            assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.projectBackground(
                    registry, admission, nested, Map.of()));
            assertTrue(nested.isDetachedSnapshot());
            assertEquals(meta, nested.children().getFirst().metadata());
        }
        var both = node("outer", PANEL, Map.of("backdropBlur", BLUR.get("backdropBlur"),
                "gradientPaint", gradientMeta.get("gradientPaint")));
        assertThrows(IllegalArgumentException.class, () -> UiScriptBackdropBlur.project(both));
        assertThrows(IllegalArgumentException.class, () -> UiScriptSurface.project(registry, admission, both));
        assertThrows(IllegalArgumentException.class, () -> UiScriptGradients.project(both, true, true));
        assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.projectBackground(registry, admission, both, Map.of()));
        for (String slot : List.of("backgroundMaterial", "backgroundPaint", "borderPaint", "backdropBlur", "blurMask")) {
            var forged = node("outer", PANEL, Map.of(), node("child", PANEL,
                    UiProps.fromDetachedSnapshot(Map.of(slot, Map.of())), Map.of()));
            assertThrows(IllegalArgumentException.class, () -> UiScriptBackdropBlur.project(forged));
            assertThrows(IllegalArgumentException.class, () -> UiScriptSurface.project(registry, admission, forged));
            assertThrows(IllegalArgumentException.class, () -> UiScriptGradients.project(forged, true, true));
            assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.projectBackground(registry, admission, forged, Map.of()));
            assertThrows(IllegalArgumentException.class, () -> UiScriptSurfaceTree.project(registry, forged, Map.of()));
        }
        assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.projectBackground(registry, admission,
                node("label", TEXT, Map.of()), Map.of()));
        assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.projectBackground(registry, admission,
                node("ripple", PANEL, UiProps.fromDetachedSnapshot(Map.of("materialRippleSurface", true)), Map.of()), Map.of()));
        // The complete keyed route still admits independent declarations on descendants.
        var admitted = UiScriptSurfaceTree.project(registry, root(node("child", PANEL, gradientMeta)),
                Map.of(path("child"), new UiScriptSurfaceTree.Grant(null, false, true, false, false, false)));
        assertInstanceOf(UiGradientDescriptor.Binding.class, admitted.children().getFirst().props().get("backgroundPaint"));
    }

    /** Conflicting detached paint channels must be rejected before invoking a material
     * owner's input policy, even when both individual slots have valid grants. */
    @Test void materialFillConflictDoesNotInvokeOwnerInputPolicy() {
        var definition = UiTintBandMaterial.DEFINITION;
        var called = new AtomicBoolean(false);
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition,
                inputs -> { called.set(true); return true; });
        var registry = new UiAssetRegistry();
        for (var type : List.of(PANEL, SHAPE)) {
            var props = type == SHAPE ? UiProps.fromDetachedSnapshot(Map.of("shape", "hexagon")) : UiProps.EMPTY;
            var channel = type == SHAPE ? "fill" : "background";
            var grant = new UiScriptSurfaceTree.Grant(admission, false, true, true, true, true);
            var grants = Map.of(List.of(key("root", ROOT), key("surface", type)), grant);
            for (var paint : List.of(gradient(), Map.of("kind", "invalid"))) {
                var candidate = node("surface", type, props, Map.of("overrides", Map.of(),
                        "gradientPaint", Map.of(channel, paint)));
                called.set(false);
                var rejection = assertThrows(IllegalArgumentException.class, () -> UiScriptSurfaceTree.project(
                        registry, root(candidate), grants));
                assertTrue(rejection.getMessage().contains("combined native paint admission"));
                assertFalse(called.get());
                assertTrue(candidate.isDetachedSnapshot());
            }
        }
    }

    @Test void shapeMaterialUsesExactGrantAndIndependentStroke() {
        var registry = new UiAssetRegistry();
        var definition = UiTintBandMaterial.DEFINITION;
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition,
                UiMaterialContract.Inputs.NONE::equals);
        var shapePath = List.of(key("root", ROOT), key("shape", SHAPE));
        var grants = Map.of(shapePath, new UiScriptSurfaceTree.Grant(admission, false, false, false, false, true));
        var meta = Map.<String, Object>of("overrides", Map.of("intensity", .25),
                "gradientPaint", Map.of("stroke", gradient()));
        var props = UiProps.fromDetachedSnapshot(Map.of("shape", "hexagon", "fill", -1, "strokeWidth", 2));
        var original = node("shape", SHAPE, props, meta);
        var reconciler = new UiReconciler();
        var mounted = reconciler.reconcile(null, UiScriptSurfaceTree.project(registry, root(original), grants));
        var shape = mounted.children().getFirst();
        var material = assertInstanceOf(UiRetainedMaterial.class, shape.props().get("material"));
        var stroke = assertInstanceOf(UiGradientDescriptor.Binding.class, shape.props().get("stroke"));
        assertEquals(-1, shape.props().get("fill"));
        assertFalse(original.props().containsKey("material"));
        assertFalse(original.props().containsKey("stroke"));
        for (String name : List.of("box", "squircle", "compound-sdf")) {
            var candidate = node("shape", SHAPE, UiProps.fromDetachedSnapshot(Map.of("shape", name, "fill", -1)), MATERIAL);
            assertInstanceOf(UiRetainedMaterial.class, UiScriptSurfaceTree.project(registry,
                    root(candidate), grants).children().getFirst().props().get("material"));
        }
        var bad = List.of(
                node("shape", SHAPE, UiProps.fromDetachedSnapshot(Map.of("shape", "rounded")), MATERIAL),
                node("shape", SHAPE, UiProps.fromDetachedSnapshot(Map.of("shape", "hexagon", "materialMode", "ice")), MATERIAL),
                node("shape", SHAPE, UiProps.fromDetachedSnapshot(Map.of("shape", "hexagon", "material", Map.of())), MATERIAL),
                node("shape", SHAPE, UiProps.fromDetachedSnapshot(Map.of("shape", "hexagon")),
                        Map.of("overrides", Map.of(), "gradientPaint", Map.of("fill", gradient()))),
                node("shape", SHAPE, props, Map.of("overrides", Map.of("intensity", 2))));
        for (var candidate : bad) {
            assertThrows(IllegalArgumentException.class, () -> reconciler.reconcile(mounted,
                    UiScriptSurfaceTree.project(registry, root(candidate), grants)));
            assertSame(material, shape.props().get("material"));
            assertSame(stroke, shape.props().get("stroke"));
        }
        assertThrows(IllegalArgumentException.class, () -> UiScriptSurfaceTree.project(registry, root(original),
                Map.of(shapePath, new UiScriptSurfaceTree.Grant(null, false, false, false, false, true))));
        assertThrows(IllegalArgumentException.class, () -> UiScriptSurfaceTree.project(registry, root(original),
                Map.of(shapePath, new UiScriptSurfaceTree.Grant(admission, false, false, false, false, false))));
        // Even a granted fill slot cannot bypass the material lowerer's paint restriction.
        var combinedFill = node("shape", SHAPE, UiProps.fromDetachedSnapshot(Map.of("shape", "hexagon")),
                Map.of("overrides", Map.of(), "gradientPaint", Map.of("fill", gradient())));
        assertThrows(IllegalArgumentException.class, () -> UiScriptSurfaceTree.project(registry, root(combinedFill),
                Map.of(shapePath, new UiScriptSurfaceTree.Grant(admission, false, false, false, true, true))));
        var strokeOnly = node("shape", SHAPE, props, Map.of("gradientPaint", Map.of("stroke", gradient())));
        var next = UiScriptSurfaceTree.project(registry, root(strokeOnly), grants);
        assertFalse(next.children().getFirst().props().containsKey("material"));
        assertInstanceOf(UiGradientDescriptor.Binding.class, next.children().getFirst().props().get("stroke"));
    }
}
