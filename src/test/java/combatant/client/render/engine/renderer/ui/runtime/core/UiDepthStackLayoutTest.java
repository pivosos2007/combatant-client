/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.render.UiLayerTransform;
import combatant.client.render.engine.renderer.ui.runtime.render.UiReactiveVisual;
import combatant.client.render.engine.renderer.ui.runtime.style.UiAlign;
import combatant.client.render.engine.renderer.ui.runtime.style.UiJustify;
import combatant.client.render.engine.renderer.ui.runtime.style.UiLayerClip;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.renderer.ui.runtime.style.UiTransformOrigin;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiDepthStackLayoutTest {
    private static final Map<String, Object> FRAME_MOTION =
            Map.of("durationMs", 400L, "easing", "linear");

    private static final Map<String, Object> LAYER_MOTION =
            Map.of("durationMs", 400L, "easing", "linear");

    private static UiNodeSpec item(String key, float height, float progress) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("depthProgress", progress);
        UiNodeSpec card = new UiNodeSpec("stack:item:" + key + ":card", UiNodeType.PANEL, UiProps.EMPTY,
                UiStyle.builder().width(200f).height(height).build(), "", List.of());
        return new UiNodeSpec("stack:item:" + key, UiNodeType.PANEL, new UiProps(Map.of(
                "stateValues", values,
                "stateMotions", Map.of("depthProgress", FRAME_MOTION),
                "opacityReactive", Map.of("base", 0f, "terms", Map.of("depthProgress", 1f)))),
                UiStyle.builder().width(200f).build(), "",
                List.of(card));
    }

    private static UiNodeSpec layeredItem(String key, float height, float depthScale, int zIndex) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("depthProgress", 1f);
        values.put("depthScale", depthScale);
        UiNodeSpec card = new UiNodeSpec("stack:item:" + key + ":card", UiNodeType.PANEL, UiProps.EMPTY,
                UiStyle.builder().width(200f).height(height).build(), "", List.of());
        return new UiNodeSpec("stack:item:" + key, UiNodeType.PANEL, new UiProps(Map.of(
                "scaleTo", 1f,
                "scaleSignal", "depthScale",
                "stateValues", values,
                "stateMotions", Map.of("depthProgress", FRAME_MOTION, "depthScale", FRAME_MOTION),
                "opacityReactive", Map.of("base", 0f, "terms", Map.of("depthProgress", 1f)))),
                UiStyle.builder().width(200f).layer(true).zIndex(zIndex).scale(0.5f)
                        .transformOriginX(UiTransformOrigin.CENTER)
                        .transformOriginY(new UiTransformOrigin(0f, true)).build(), "",
                List.of(card));
    }

    private static UiNodeSpec tree(float expanded, float secondProgress) {
        Map<String, Object> depth = new LinkedHashMap<>();
        depth.put("depthExpanded", expanded);
        UiNodeSpec stack = new UiNodeSpec("stack", UiNodeType.STACK, new UiProps(Map.of(
                "depthStack", true, "depthGap", 12f, "depthPeek", 12f,
                "depthDurationMs", 400f, "depthEasing", "linear",
                "stateValues", depth,
                "stateMotions", Map.of("depthExpanded", FRAME_MOTION))),
                UiStyle.builder().width(200f).build(), "",
                List.of(item("a", 80f, 1f), item("b", 96f, secondProgress)));
        return new UiNodeSpec("root", UiNodeType.ROOT, UiProps.EMPTY,
                UiStyle.builder().align(UiAlign.START).justify(UiJustify.START).build(), "", List.of(stack));
    }

    private static UiNode find(UiNode node, String key) {
        if (key.equals(node.key())) return node;
        for (UiNode child : node.children()) {
            UiNode found = find(child, key);
            if (found != null) return found;
        }
        return null;
    }

    @Test
    void depthStackFansFullHeightLayersThroughNativeMotion() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(tree(0f, 1f));
            runtime.layout(null, 0, 0, 720, 400);
            UiNode stack = find(runtime.root(), "stack");
            UiNode a = find(runtime.root(), "stack:item:a");
            UiNode cardA = find(runtime.root(), "stack:item:a:card");
            UiNode b = find(runtime.root(), "stack:item:b");
            assertNotNull(stack);
            assertNotNull(a);
            assertNotNull(cardA);
            assertNotNull(b);
            // Collapsed: underlying card keeps natural height; its layer wrapper exposes
            // only the 12px band above the front layer.
            assertBounds(stack, 0f, 0f, 200f, 108f);
            assertBounds(a, 0f, 0f, 200f, 80f);
            assertBounds(cardA, 0f, 0f, 200f, 80f);
            assertBounds(b, 0f, 12f, 200f, 96f);
            assertTrue(a.bounds().y() + a.bounds().height() > b.bounds().y(),
                    "back layer overlaps behind the front layer without clipping");
            assertFalse(a.style().clip());
            assertFalse(runtime.root().state().takeLayoutMotionActive());

            stack.patchProps(Map.of("stateValues", Map.of("depthExpanded", 1f)));
            assertTrue(stack.measureDirty(), "state target change invalidates layout");
            runtime.layout(null, 0, 0, 720, 400);
            assertTrue(runtime.root().state().takeLayoutMotionActive());
            assertBounds(stack, 0f, 0f, 200f, 188f);
            assertTrue(a.bounds().y() > 0f, "back layer translates toward expanded slot: " + a.bounds().y());
            assertEquals(80f, a.bounds().height(), 0.05f, "back layer keeps full height while translating");

            // Advance retained motion past completion; the next layout samples the settled target.
            UiReactiveVisual.signal(stack, "depthExpanded", System.nanoTime() + 500_000_000L);
            runtime.layout(null, 0, 0, 720, 400);
            assertBounds(stack, 0f, 0f, 200f, 188f);
            assertBounds(a, 0f, 0f, 200f, 80f);
            assertBounds(cardA, 0f, 0f, 200f, 80f);
            assertBounds(b, 0f, 92f, 200f, 96f);
            assertEquals(12f, b.bounds().y() - (a.bounds().y() + a.bounds().height()), 0.01f,
                    "expanded layers separate by the authored gap");
            runtime.layout(null, 0, 0, 720, 400);
            assertFalse(stack.assignmentDirty(), "settled motion stops relayout");
            assertFalse(runtime.root().state().takeLayoutMotionActive());
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test
    void itemProgressFadesWholeLayerWithoutMovingGeometry() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(tree(0f, 0f));
            runtime.layout(null, 0, 0, 720, 400);
            UiNode stack = find(runtime.root(), "stack");
            UiNode front = find(runtime.root(), "stack:item:b");
            assertBounds(stack, 0f, 0f, 200f, 108f);
            assertBounds(front, 0f, 12f, 200f, 96f);
            assertEquals(0f, UiReactiveVisual.opacity(front), 1e-6f, "hidden item fades from progress zero");

            long started = System.nanoTime();
            front.patchProps(Map.of("stateValues", Map.of("depthProgress", 1f)));
            UiReactiveVisual.signal(front, "depthProgress", started + 1_000_000L);
            UiReactiveVisual.signal(front, "depthProgress", started + 200_000_000L);
            runtime.layout(null, 0, 0, 720, 400);
            assertBounds(stack, 0f, 0f, 200f, 108f);
            assertBounds(front, 0f, 12f, 200f, 96f);
            float middleOpacity = UiReactiveVisual.opacity(front);
            assertTrue(middleOpacity > 0f && middleOpacity < 0.75f,
                    "entering layer fades opacity without moving: " + middleOpacity);

            UiReactiveVisual.signal(front, "depthProgress", started + 500_000_000L);
            runtime.layout(null, 0, 0, 720, 400);
            assertBounds(stack, 0f, 0f, 200f, 108f);
            assertBounds(front, 0f, 12f, 200f, 96f);
            assertEquals(1f, UiReactiveVisual.opacity(front), 1e-6f, "finished item is fully opaque");
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test
    void layeredDepthStackUsesZOrderAndRetainedScaleTransforms() {
        UiNodeSpec stack = new UiNodeSpec("stack", UiNodeType.STACK, new UiProps(Map.of(
                "depthStack", true, "depthGap", 12f, "depthPeek", 44f, "depthCornerRadius", 16f,
                "depthDurationMs", 400f, "depthEasing", "linear",
                "stateValues", new LinkedHashMap<>(Map.of("depthExpanded", 0f)),
                "stateMotions", Map.of("depthExpanded", FRAME_MOTION))),
                UiStyle.builder().width(200f).build(), "",
                List.of(layeredItem("a", 80f, 0.92f, 0),
                        layeredItem("b", 96f, 1f, 1)));
        UiNodeSpec rootSpec = new UiNodeSpec("root", UiNodeType.ROOT, UiProps.EMPTY,
                UiStyle.builder().align(UiAlign.START).justify(UiJustify.START).build(), "",
                List.of(stack));
        var runtime = new UiRuntime();
        try {
            runtime.setTree(rootSpec);
            runtime.layout(null, 0, 0, 720, 400);
            UiNode stackNode = find(runtime.root(), "stack");
            UiNode back = find(runtime.root(), "stack:item:a");
            UiNode front = find(runtime.root(), "stack:item:b");
            assertNotNull(stackNode);
            assertNotNull(back);
            assertNotNull(front);
            assertBounds(stackNode, 0f, 0f, 200f, 140f);
            assertBounds(back, 0f, 0f, 200f, 80f);
            assertBounds(front, 0f, 44f, 200f, 96f);
            assertTrue(back.style().layer(), "back item is a retained layer");
            assertEquals(0, back.style().zIndex(), "back layer z-order");
            assertEquals(1, front.style().zIndex(), "front layer z-order");
            assertEquals(UiLayerClip.NONE, back.style().layerClip(), "layers never clip cards");
            assertFalse(back.style().clip());
            assertEquals(0.5f, back.style().scale(), 0.0001f, "layer keeps fixed scale floor");
            assertEquals(1f, back.props().number("scaleTo", 0f), 0.0001f);
            assertEquals("depthScale", back.props().string("scaleSignal", ""));
            assertEquals(0f, back.style().transformOriginY().resolve(80f), 0.001f,
                    "top origin keeps the peek edge anchored");
            long started = System.nanoTime();
            UiLayerTransform.NodeTransform collapsed = UiLayerTransform.resolve(back, back.bounds(), started);
            assertEquals(0.96f, collapsed.scale(), 0.0001f, "collapsed transform blends authored floor by signal");
            assertEquals(0f, collapsed.applyY(back.bounds().y()), 0.001f, "top edge stays anchored");

            stackNode.patchProps(Map.of("stateValues", Map.of("depthExpanded", 1f)));
            back.patchProps(Map.of("stateValues", Map.of("depthProgress", 1f, "depthScale", 1f)));
            runtime.layout(null, 0, 0, 720, 400);
            UiReactiveVisual.signal(back, "depthScale", started + 1_000_000L);
            UiReactiveVisual.signal(back, "depthScale", started + 200_000_000L);
            UiLayerTransform.NodeTransform middle = UiLayerTransform.resolve(back, back.bounds(),
                    started + 200_000_000L);
            assertTrue(middle.scale() > 0.96f && middle.scale() < 1f,
                    "expanding layer interpolates scale without moving layout: " + middle.scale());
            assertEquals(80f, back.bounds().height(), 0.05f, "scaled layers keep full layout height");

            back.patchProps(Map.of("stateValues", Map.of("depthProgress", 1f, "depthScale", 0.84f)));
            UiReactiveVisual.signal(back, "depthScale", started + 500_000_000L);
            UiReactiveVisual.signal(back, "depthScale", started + 900_000_000L);
            UiLayerTransform.NodeTransform promoted = UiLayerTransform.resolve(back, back.bounds(),
                    started + 900_000_000L);
            assertEquals(0.92f, promoted.scale(), 0.0001f,
                    "depth change retargets scale through retained motion instead of snapping");

            back.patchProps(Map.of("stateValues", Map.of("depthProgress", 1f, "depthScale", 1f)));
            UiReactiveVisual.signal(back, "depthScale", started + 1_000_000_000L);
            UiReactiveVisual.signal(back, "depthScale", started + 1_400_000_000L);
            UiReactiveVisual.signal(stackNode, "depthExpanded", System.nanoTime() + 500_000_000L);
            runtime.layout(null, 0, 0, 720, 400);
            UiLayerTransform.NodeTransform expanded = UiLayerTransform.resolve(back, back.bounds(),
                    started + 1_400_000_000L);
            assertEquals(1f, expanded.scale(), 0.0001f, "expanded back layer reaches full scale");
            assertBounds(stackNode, 0f, 0f, 200f, 188f);
            assertBounds(front, 0f, 92f, 200f, 96f);
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test
    void anchoredFrontStaysVisibleWithinViewportWithoutVerticalJump() {
        UiNodeSpec stack = new UiNodeSpec("stack", UiNodeType.STACK, new UiProps(Map.of(
                "depthStack", true, "depthGap", 12f, "depthPeek", 12f,
                "depthDurationMs", 400f, "depthEasing", "linear",
                "stateValues", new LinkedHashMap<>(Map.of("depthExpanded", 0f)),
                "stateMotions", Map.of("depthExpanded", FRAME_MOTION))),
                UiStyle.builder().width(200f).absolute(true).offsetX(400f).offsetBottom(24f).build(), "",
                List.of(item("a", 80f, 1f), item("b", 96f, 0f)));
        UiNodeSpec rootSpec = new UiNodeSpec("root", UiNodeType.ROOT, UiProps.EMPTY, UiStyle.DEFAULT, "",
                List.of(stack));
        var runtime = new UiRuntime();
        try {
            runtime.setTree(rootSpec);
            runtime.layout(null, 0, 0, 720, 400);
            UiNode stackNode = find(runtime.root(), "stack");
            UiNode front = find(runtime.root(), "stack:item:b");
            assertBounds(stackNode, 400f, 268f, 200f, 108f);
            assertBounds(front, 400f, 280f, 200f, 96f);
            assertTrue(front.bounds().y() + front.bounds().height() <= 400f,
                    "front layer remains fully visible inside the viewport");
            assertEquals(0f, UiReactiveVisual.opacity(front), 1e-6f, "hidden item fades from progress zero");

            long started = System.nanoTime();
            front.patchProps(Map.of("stateValues", Map.of("depthProgress", 1f)));
            UiReactiveVisual.signal(front, "depthProgress", started + 1_000_000L);
            UiReactiveVisual.signal(front, "depthProgress", started + 200_000_000L);
            runtime.layout(null, 0, 0, 720, 400);
            assertBounds(front, 400f, 280f, 200f, 96f);
            float middleOpacity = UiReactiveVisual.opacity(front);
            assertTrue(middleOpacity > 0f && middleOpacity < 0.75f,
                    "front fades in place: " + middleOpacity);

            UiReactiveVisual.signal(front, "depthProgress", started + 500_000_000L);
            runtime.layout(null, 0, 0, 720, 400);
            assertBounds(stackNode, 400f, 268f, 200f, 108f);
            assertBounds(front, 400f, 280f, 200f, 96f);
            assertEquals(1f, UiReactiveVisual.opacity(front), 1e-6f, "finished item is fully opaque");
        } finally {
            runtime.releaseDocument();
        }
    }

    private static void assertBounds(UiNode node, float x, float y, float width, float height) {
        assertNotNull(node);
        assertEquals(x, node.bounds().x(), 0.05f, node.key() + " x");
        assertEquals(y, node.bounds().y(), 0.05f, node.key() + " y");
        assertEquals(width, node.bounds().width(), 0.05f, node.key() + " width");
        assertEquals(height, node.bounds().height(), 0.05f, node.key() + " height");
    }
}
