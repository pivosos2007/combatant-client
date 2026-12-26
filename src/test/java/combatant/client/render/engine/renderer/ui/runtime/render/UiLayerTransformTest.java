/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiEnvironment;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.debug.UiRuntimeValidation;
import combatant.client.render.engine.renderer.ui.runtime.style.UiInlineStyle;
import combatant.client.render.engine.renderer.ui.runtime.style.UiLayerClip;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.renderer.ui.runtime.style.UiTransformOrigin;
import combatant.client.render.engine.ui.effect.UiCompositeSpec;
import combatant.client.render.engine.ui.geometry.UiShape;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class UiLayerTransformTest {
    private static UiNode node(String key, UiNodeType type, UiStyle style, UiProps props, UiNodeSpec... children) {
        return UiNode.fromSpec(new UiNodeSpec(key, type, props, style, "", List.of(children)));
    }

    private static UiNodeSpec spec(String key, UiStyle style, UiProps props, UiNodeSpec... children) {
        return new UiNodeSpec(key, UiNodeType.PANEL, props, style, "", List.of(children));
    }

    private static List<String> enterOrder(UiRenderProgram tape) {
        List<String> order = new ArrayList<>();
        for (int pc = 0; pc < tape.length; pc++) {
            if (tape.operation[pc] == UiRenderProgram.ENTER) order.add(tape.nodes[pc].key());
        }
        return order;
    }

    @Test
    void parsesLayerTransformAndClipContract() {
        UiStyle style = new UiInlineStyle(Map.ofEntries(
                Map.entry("layer", true),
                Map.entry("zIndex", -7),
                Map.entry("layerClip", "rounded"),
                Map.entry("translateX", 12.5),
                Map.entry("translateY", -4),
                Map.entry("scale", 0.9),
                Map.entry("transformOriginX", "left"),
                Map.entry("transformOriginY", "25%")
        )).apply(UiStyle.DEFAULT);
        assertTrue(style.layer());
        assertEquals(-7, style.zIndex());
        assertEquals(UiLayerClip.ROUNDED, style.layerClip());
        assertEquals(12.5f, style.translateX());
        assertEquals(-4f, style.translateY());
        assertEquals(0.9f, style.scale());
        assertEquals(new UiTransformOrigin(0f, true), style.transformOriginX());
        assertEquals(new UiTransformOrigin(0.25f, true), style.transformOriginY());

        UiStyle numeric = new UiInlineStyle(Map.of("transformOriginX", 18, "transformOriginY", "bottom"))
                .apply(UiStyle.DEFAULT);
        assertEquals(new UiTransformOrigin(18f, false), numeric.transformOriginX());
        assertEquals(new UiTransformOrigin(1f, true), numeric.transformOriginY());
        assertEquals(18f, numeric.transformOriginX().resolve(100f));
        assertEquals(40f, numeric.transformOriginY().resolve(40f));
        assertFalse(UiStyle.DEFAULT.layer());
        assertEquals(0, UiStyle.DEFAULT.zIndex());
        assertEquals(UiLayerClip.NONE, UiStyle.DEFAULT.layerClip());
        assertEquals(1f, UiStyle.DEFAULT.scale());
    }

    @Test
    void rejectsInvalidLayerAndTransformInputs() {
        record Invalid(String key, Object value, boolean layer) { }
        List<Invalid> cases = List.of(
                new Invalid("scale", 0f, false),
                new Invalid("scale", -1f, false),
                new Invalid("scale", Double.NaN, false),
                new Invalid("zIndex", 1.5, true),
                new Invalid("zIndex", 100_001, true),
                new Invalid("zIndex", 1, false),
                new Invalid("layerClip", "rounded", false),
                new Invalid("layerClip", "bogus", true),
                new Invalid("transformOriginX", "20em", false),
                new Invalid("transformOriginY", "left", false),
                new Invalid("translateX", Double.POSITIVE_INFINITY, false),
                new Invalid("layer", "yes", false)
        );
        for (Invalid invalid : cases) {
            Map<String, Object> raw = new HashMap<>();
            raw.put(invalid.key(), invalid.value());
            if (invalid.layer() && !"layer".equals(invalid.key())) raw.put("layer", true);
            if (UiRuntimeValidation.enabled()) {
                assertThrows(IllegalArgumentException.class,
                        () -> new UiInlineStyle(raw).apply(UiStyle.DEFAULT), invalid.toString());
            } else {
                UiStyle style = assertDoesNotThrow(() -> new UiInlineStyle(raw).apply(UiStyle.DEFAULT));
                if ("scale".equals(invalid.key())) assertEquals(1f, style.scale());
                if ("translateX".equals(invalid.key())) assertEquals(0f, style.translateX());
                if ("zIndex".equals(invalid.key())) assertEquals(0, style.zIndex());
                if ("layerClip".equals(invalid.key())) assertEquals(UiLayerClip.NONE, style.layerClip());
                if ("transformOriginX".equals(invalid.key()) || "transformOriginY".equals(invalid.key())) {
                    assertEquals(UiTransformOrigin.CENTER, "transformOriginX".equals(invalid.key())
                            ? style.transformOriginX() : style.transformOriginY());
                }
            }
        }
        if (UiRuntimeValidation.enabled()) {
            // Unknown enum values fail earlier in the inline-style constructor.
            assertThrows(IllegalArgumentException.class,
                    () -> new UiInlineStyle(Map.of("layerClip", "bogus")));
        }
    }

    @Test
    void paintAnimationPropsComposeWithStyleTransform() {
        UiStyle style = UiStyle.builder().width(100).height(40).translateX(2f).translateY(3f).scale(0.5f).build();
        UiProps props = new UiProps(Map.of("paintTranslateX", 5f, "paintTranslateY", -1f, "paintScale", 2f));
        UiBounds bounds = new UiBounds(10, 20, 100, 40);
        UiNode node = node("paint", UiNodeType.PANEL, style, props);
        node.setBounds(bounds);
        UiLayerTransform.NodeTransform transform = UiLayerTransform.resolve(node, bounds, 0L);
        assertEquals(7f, transform.translateX(), 0.0001f);
        assertEquals(2f, transform.translateY(), 0.0001f);
        assertEquals(1f, transform.scale(), 0.0001f);
    }

    @Test
    void resolvesOriginAndComposesUniformTransformWithParentContext() {
        UiStyle style = UiStyle.builder()
                .layer(true)
                .width(100).height(50)
                .translateX(10).translateY(-3)
                .scale(2)
                .transformOriginX(UiTransformOrigin.CENTER)
                .transformOriginY(UiTransformOrigin.CENTER)
                .build();
        UiBounds bounds = new UiBounds(10, 20, 100, 40);
        UiNode layer = node("layer", UiNodeType.PANEL, style, UiProps.EMPTY);
        layer.setBounds(bounds);
        UiLayerTransform.NodeTransform local = UiLayerTransform.resolve(layer, bounds, 0L);
        assertEquals(60f, local.originX());
        assertEquals(40f, local.originY());
        assertEquals(-30f, local.applyX(10f));
        assertEquals(-3f, local.applyY(20f));
        assertEquals(10f, local.inverseX(-30f), 0.0001f);
        assertEquals(20f, local.inverseY(-3f), 0.0001f);

        var context = new UiRenderContext(null, null, null, 0f, UiProjectionMode.CURRENT, 1f,
                new UiRenderTransform(100f, 50f, 2f), null);
        UiBounds transformed = UiLayerTransform.apply(layer, new UiBounds(0, 0, 100, 50), context, 0L)
                .renderBounds(new UiBounds(0, 0, 100, 50));
        // Local: origin (50,25), t=(10,-3), scale 2 -> combined scale 4,
        // tx = 100 + 2*(50*(1-2)+10) = 20, ty = 50 + 2*(25*(1-2)-3) = -6.
        assertEquals(20f, transformed.x(), 0.0001f);
        assertEquals(-6f, transformed.y(), 0.0001f);
        assertEquals(400f, transformed.width(), 0.0001f);
        assertEquals(200f, transformed.height(), 0.0001f);
    }

    @Test
    void layerClipUsesTransformedAnalyticContourAndRoundedHitGeometry() {
        UiBounds bounds = new UiBounds(0, 0, 100, 100);
        var context = new UiRenderContext(null, null, null, 0f, UiProjectionMode.CURRENT, 1f,
                new UiRenderTransform(5f, 0f, 2f), null);
        UiShape rounded = UiLayerTransform.layerClipShape(UiLayerClip.ROUNDED, bounds, 10f, context);
        assertNotNull(rounded);
        assertEquals(5f, rounded.bounds().x(), 0.0001f);
        assertEquals(0f, rounded.bounds().y(), 0.0001f);
        assertEquals(200f, rounded.bounds().width(), 0.0001f);
        assertEquals(200f, rounded.bounds().height(), 0.0001f);
        UiShape bound = UiLayerTransform.layerClipShape(UiLayerClip.BOUNDS, bounds, 0f, context);
        assertNotNull(bound);
        assertEquals(rounded.bounds().width(), bound.bounds().width(), 0.0001f);
        assertNull(UiLayerTransform.layerClipShape(UiLayerClip.NONE, bounds, 10f, context));

        assertFalse(UiLayerTransform.roundedContains(bounds, 20f, 2f, 2f));
        assertFalse(UiLayerTransform.roundedContains(bounds, 20f, 1f, 10f));
        assertTrue(UiLayerTransform.roundedContains(bounds, 20f, 1f, 50f));
        assertTrue(UiLayerTransform.roundedContains(bounds, 20f, 10f, 10f));
        assertTrue(UiLayerTransform.roundedContains(bounds, 20f, 50f, 50f));
        assertTrue(UiLayerTransform.roundedContains(bounds, 0f, 0f, 0f));
    }

    @Test
    void reactiveTransformSignalHonorsReducedMotion() {
        var runtime = new UiRuntime();
        try {
            Map<String, Object> props = Map.of(
                    "stateValues", Map.of("expand", 0.0f),
                    "stateMotions", Map.of("expand", Map.of("durationMs", 1000, "easing", "linear")),
                    "translateYTo", -20f, "translateYSignal", "expand",
                    "scaleTo", 0.8f, "scaleSignal", "expand");
            runtime.setTree(UiNodeSpec.root(spec("card", UiStyle.builder().layer(true).build(),
                    new UiProps(props))));
            UiNode card = runtime.root().children().getFirst();
            UiBounds bounds = new UiBounds(10, 20, 100, 40);
            card.setBounds(bounds);
            assertTrue(UiLayerTransform.resolve(card, bounds, 0L).identity());
            card.patchProp("stateValues", Map.of("expand", 1.0f));
            assertEquals(0f, UiLayerTransform.resolve(card, bounds, 10_000_000L).translateY(), 0.05f);
            var half = UiLayerTransform.resolve(card, bounds, 510_000_000L);
            assertEquals(-10f, half.translateY(), 0.05f);
            assertEquals(0.9f, half.scale(), 0.005f);

            runtime.setEnvironment(UiEnvironment.EMPTY.with(UiEnvironment.REDUCED_MOTION, true));
            var snapped = UiLayerTransform.resolve(card, bounds, 520_000_000L);
            assertEquals(-20f, snapped.translateY(), 0.001f);
            assertEquals(0.8f, snapped.scale(), 0.001f);
        } finally {
            runtime.releaseDocument();
        }
    }

    private static UiNodeSpec detached(String key, UiNodeType type, UiProps props, UiStyle style,
                                       UiNodeSpec... children) {
        return UiNodeSpec.fromDetachedSnapshot(key, type, props, style, "", UiInlineStyle.EMPTY,
                Map.of(), Map.of(), List.of(children));
    }

    @Test
    void paintOnlyStyleChangesKeepLayoutAndTapeWhileZIndexReordersTape() {
        var runtime = new UiRuntime();
        try {
            UiStyle backStyle = UiStyle.builder().layer(true).zIndex(0).build();
            UiStyle base = UiStyle.builder().layer(true).zIndex(1).build();
            runtime.setTree(detached("root", UiNodeType.ROOT, UiProps.EMPTY, UiStyle.DEFAULT,
                    detached("back", UiNodeType.PANEL, UiProps.EMPTY, backStyle),
                    detached("card", UiNodeType.PANEL, UiProps.EMPTY, base)));
            long layout = runtime.layoutRevision();
            long program = runtime.renderProgramRevision();
            assertEquals(List.of("root", "back", "card"), enterOrder(UiRenderProgram.compile(runtime.root())));

            UiStyle transformed = UiStyle.builder().layer(true).zIndex(1)
                    .translateX(12).translateY(-8).scale(0.9f).layerClip(UiLayerClip.ROUNDED).build();
            runtime.setTree(detached("root", UiNodeType.ROOT, UiProps.EMPTY, UiStyle.DEFAULT,
                    detached("back", UiNodeType.PANEL, UiProps.EMPTY, backStyle),
                    detached("card", UiNodeType.PANEL, UiProps.EMPTY, transformed)));
            assertEquals(layout, runtime.layoutRevision());
            assertEquals(program, runtime.renderProgramRevision());

            UiStyle reordered = UiStyle.builder().layer(true).zIndex(-2)
                    .translateX(12).translateY(-8).scale(0.9f).layerClip(UiLayerClip.ROUNDED).build();
            runtime.setTree(detached("root", UiNodeType.ROOT, UiProps.EMPTY, UiStyle.DEFAULT,
                    detached("back", UiNodeType.PANEL, UiProps.EMPTY, backStyle),
                    detached("card", UiNodeType.PANEL, UiProps.EMPTY, reordered)));
            assertEquals(layout, runtime.layoutRevision());
            assertEquals(program + 1, runtime.renderProgramRevision());
            assertEquals(List.of("root", "card", "back"), enterOrder(UiRenderProgram.compile(runtime.root())));
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test
    void layerSupportRejectsSceneDependentSubtreesAndLiveEditorPaint() {
        UiStyle plain = UiStyle.DEFAULT;
        UiNode plainLayer = node("card", UiNodeType.PANEL, UiStyle.builder().layer(true).build(), UiProps.EMPTY,
                new UiNodeSpec("fill", UiNodeType.SHAPE, UiProps.of("shape", "rounded"), plain, "", List.of()),
                new UiNodeSpec("text", UiNodeType.TEXT, UiProps.of("text", "hi"), plain, "", List.of()),
                new UiNodeSpec("glow", UiNodeType.SHAPE, UiProps.of("shape", "rounded-glow"), plain, "", List.of()));
        assertFalse(UiLayerSupport.requiresDirectFallback(plainLayer));

        UiNode clipped = node("clipped", UiNodeType.PANEL,
                UiStyle.builder().clip(true).overflow(combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow.HIDDEN).build(),
                UiProps.EMPTY);
        assertTrue(UiLayerSupport.requiresDirectFallback(node("layer", UiNodeType.PANEL, plain, UiProps.EMPTY,
                new UiNodeSpec(clipped.key(), clipped.type(), UiProps.EMPTY, clipped.style(), "", List.of()))));
        UiNode roundedLayer = node("rounded-layer", UiNodeType.PANEL,
                UiStyle.builder().layer(true).layerClip(UiLayerClip.ROUNDED).radius(28f).build(), UiProps.EMPTY);
        assertTrue(UiLayerSupport.requiresDirectFallback(roundedLayer));
        UiNode scissorLayer = node("scissor-layer", UiNodeType.PANEL,
                UiStyle.builder().layer(true).clip(true).build(), UiProps.EMPTY);
        assertTrue(UiLayerSupport.requiresDirectFallback(scissorLayer));

        UiNode blurred = node("blur", UiNodeType.PANEL, UiStyle.builder().blur(true).build(), UiProps.EMPTY);
        assertTrue(UiLayerSupport.requiresDirectFallback(node("layer", UiNodeType.PANEL, plain, UiProps.EMPTY,
                new UiNodeSpec(blurred.key(), blurred.type(), UiProps.EMPTY, blurred.style(), "", List.of()))));

        UiNode glass = node("glass", UiNodeType.PANEL, UiStyle.builder().liquidGlass(true).build(), UiProps.EMPTY);
        assertTrue(UiLayerSupport.requiresDirectFallback(glass));
        assertTrue(UiLayerSupport.requiresDirectFallback(node("item", UiNodeType.ITEM, plain, UiProps.EMPTY)));
        assertTrue(UiLayerSupport.requiresDirectFallback(node("image", UiNodeType.IMAGE, plain, UiProps.EMPTY)));
        UiNode sceneMaterial = node("material", UiNodeType.SHAPE, plain,
                new UiProps(Map.of("materialMode", "porcelain", "materialSceneLighting", true)));
        assertTrue(UiLayerSupport.requiresDirectFallback(sceneMaterial));

        UiNode editor = node("editor", UiNodeType.TEXT, plain, UiProps.of("text", "draft"));
        assertTrue(UiLayerSupport.containsNode(node("host", UiNodeType.PANEL, plain, UiProps.EMPTY,
                new UiNodeSpec("row", UiNodeType.ROW, UiProps.EMPTY, plain, "", List.of())), editor) == false);
        UiNode parent = node("host", UiNodeType.PANEL, plain, UiProps.EMPTY,
                new UiNodeSpec("editor", UiNodeType.TEXT, UiProps.of("text", "draft"), plain, "", List.of()));
        assertTrue(UiLayerSupport.containsNode(parent, parent.children().getFirst()));
    }

    @Test
    void styleBuilderClampsZIndexAndKeepsTransformsFiniteAndPositive() {
        UiStyle max = UiStyle.builder().layer(true).zIndex(200_000)
                .translateX(Float.NaN).translateY(Float.POSITIVE_INFINITY).scale(-2f).build();
        assertEquals(UiStyle.MAX_Z_INDEX, max.zIndex());
        assertEquals(0f, max.translateX());
        assertEquals(0f, max.translateY());
        assertEquals(1f, max.scale());
        assertEquals(UiStyle.MIN_Z_INDEX, UiStyle.builder().zIndex(-200_000).build().zIndex());
        assertEquals(1f, UiStyle.builder().scale(Float.NaN).build().scale());
    }

    @Test
    void layerCompositeSpecCarriesWholeLayerOpacity() {
        UiCompositeSpec half = UiRenderer.layerCompositeSpec(0.5f);
        assertEquals(0.5f, half.opacity());
        assertFalse(half.identity());
        assertTrue(UiRenderer.layerCompositeSpec(0f).identity());
        assertEquals(0f, UiRenderer.layerCompositeSpec(Float.NaN).opacity());
    }
}
