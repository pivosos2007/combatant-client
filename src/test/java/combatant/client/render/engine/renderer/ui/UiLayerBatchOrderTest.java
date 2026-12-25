/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRenderContext;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRenderer;
import combatant.client.render.engine.renderer.ui.runtime.render.UiTextRenderer;
import combatant.client.render.engine.renderer.ui.runtime.style.UiLayerClip;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.text.TextRenderer;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class UiLayerBatchOrderTest {
    private static UiNodeSpec spec(String key, UiNodeType type, UiStyle style, UiProps props, UiNodeSpec... children) {
        return new UiNodeSpec(key, type, props, style, "", List.of(children));
    }

    private static UiNodeSpec shape(String key, String shape, int fill, UiStyle style, UiProps extra) {
        java.util.LinkedHashMap<String, Object> props = new java.util.LinkedHashMap<>();
        props.put("shape", shape);
        props.put("fill", fill);
        props.putAll(extra.values());
        return new UiNodeSpec(key, UiNodeType.SHAPE, new UiProps(props), style, "", List.of());
    }

    private static UiNode root(UiNodeSpec... children) {
        return UiNode.fromSpec(new UiNodeSpec("root", UiNodeType.ROOT, UiProps.of("interactive", false),
                UiStyle.DEFAULT, "", List.of(children)));
    }

    private static TextRenderer fakeFont() {
        return (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
                new Class<?>[]{TextRenderer.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getWidth" -> {
                        String text = (String) args[0];
                        yield (double) text.codePointCount(0, text.length());
                    }
                    case "getHeight" -> 10.0;
                    case "beginSize", "end" -> null;
                    case "render", "renderGlow", "renderQuadGradient", "renderHorizontalFadeClipped" -> 0.0;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new AssertionError(method.getName());
                });
    }

    @SuppressWarnings("unchecked")
    private static List<Deferred2DSubmit> recorded() throws ReflectiveOperationException {
        Field field = UiDeferredScheduler.class.getDeclaredField("RECORDING");
        field.setAccessible(true);
        return List.copyOf((List<Deferred2DSubmit>) field.get(null));
    }

    private static List<String> drawSequence(List<Deferred2DSubmit> queue) {
        List<String> out = new ArrayList<>();
        for (Deferred2DSubmit submit : queue) {
            if (!(submit instanceof DeferredOrderedSubmit ordered) || ordered.batcher() == null) continue;
            for (Object entry : ordered.batcher().order) {
                if (entry instanceof DrawBatch batch) out.add(batch.type.toString());
                else if (entry instanceof TextBatch) out.add("text");
                else if (entry instanceof ItemBatch) out.add("item");
            }
        }
        return out;
    }

    private static List<DeferredOrderedSubmit> orderedSubmits(List<Deferred2DSubmit> queue) {
        List<DeferredOrderedSubmit> result = new ArrayList<>();
        for (Deferred2DSubmit submit : queue) {
            if (submit instanceof DeferredOrderedSubmit ordered && ordered.batcher() != null
                    && !ordered.batcher().order.isEmpty()) result.add(ordered);
        }
        return result;
    }

    private static void deferredRender(Runnable action) throws Exception {
        var ui = CombatantRenderSystem.ui();
        UiDeferredScheduler.discardPending();
        ui.discardPending();
        Field viewportField = ViewportContext.class.getDeclaredField("current");
        viewportField.setAccessible(true);
        Object previousViewport = viewportField.get(null);
        viewportField.set(null, new ViewportContext(400, 300, 1, 400, 300, 1,
                ViewportContext.ProjectionMode.CUSTOM, new Matrix4f()));
        try {
            UiDeferredScheduler.beginExtractFrame();
            action.run();
        } finally {
            UiDeferredScheduler.discardPending();
            ui.discardPending();
            viewportField.set(null, previousViewport);
        }
    }

    private static void renderDeferred(UiNode tree, UiRenderer.EffectResolver resolver) {
        var ui = CombatantRenderSystem.ui();
        var renderer = new UiRenderer(new UiTextRenderer());
        if (resolver != null) renderer.setEffectResolver(resolver);
        var context = new UiRenderContext(ui.drawContext(), fakeFont(), null, 0f);
        ui.batcher().begin();
        renderer.render(tree, context);
        ui.endLayer();
    }

    private static void renderDeferred(UiNode tree) {
        renderDeferred(tree, null);
    }

    @Test
    void opaqueFrontLayerIsolatedAfterBackShapesTextAndEffects() throws Exception {
        deferredRender(() -> {
            try {
                List<String> visits = new ArrayList<>();
                UiStyle backStyle = UiStyle.builder().layer(true).zIndex(0).build();
                UiStyle frontStyle = UiStyle.builder().layer(true).zIndex(1).build();
                UiNode tree = root(
                        spec("back", UiNodeType.PANEL, backStyle, UiProps.EMPTY,
                                shape("back-base", "rounded", 0xFFAA3322, UiStyle.DEFAULT, UiProps.EMPTY),
                                shape("back-glow", "rounded-glow", 0x80FFCC44, UiStyle.DEFAULT,
                                        new UiProps(Map.of("radius", 8, "glow", 6, "softness", 4))),
                                spec("back-text", UiNodeType.TEXT, UiStyle.builder().fontSize(14).build(),
                                        UiProps.of("text", "Back layer"))),
                        spec("front", UiNodeType.PANEL, frontStyle, UiProps.EMPTY,
                                shape("front-base", "rounded", 0xFF2244FF, UiStyle.DEFAULT, UiProps.EMPTY)));
                UiNode back = tree.children().get(0), front = tree.children().get(1);
                tree.setBounds(new UiBounds(0, 0, 240, 180));
                back.setBounds(new UiBounds(20, 20, 180, 100));
                front.setBounds(new UiBounds(20, 60, 180, 100));
                back.children().get(0).setBounds(new UiBounds(20, 20, 180, 100));
                back.children().get(1).setBounds(new UiBounds(20, 20, 180, 100));
                back.children().get(2).setBounds(new UiBounds(32, 32, 140, 24));
                front.children().getFirst().setBounds(new UiBounds(20, 60, 180, 100));
                renderDeferred(tree, (node, bounds) -> {
                    visits.add(node.key());
                    return null;
                });

                List<Deferred2DSubmit> queue = recorded();
                List<String> draws = drawSequence(queue);
                assertTrue(draws.contains("glow"), "effect layer draw must be recorded: " + draws);
                assertTrue(draws.contains("shape"), "shape layer draws must be recorded: " + draws);
                List<DeferredOrderedSubmit> ordered = orderedSubmits(queue);
                assertEquals(2, ordered.size(), "each direct layer needs its own ordered batch barrier");
                assertNotSame(ordered.get(0).batcher(), ordered.get(1).batcher());
                // Back layer owns shape + glow before the front layer's opaque shape.
                assertTrue(drawSequence(List.of(ordered.get(0))).containsAll(List.of("shape", "glow")));
                assertEquals(List.of("shape"), drawSequence(List.of(ordered.get(1))));

                // EffectResolver visits prove text is drawn in its layer slot before the front layer.
                int backShape = visits.indexOf("back-base");
                int backGlow = visits.indexOf("back-glow");
                int backText = visits.indexOf("back-text");
                int frontShape = visits.indexOf("front-base");
                assertTrue(backShape >= 0 && backShape < backGlow && backGlow < backText
                        && backText < frontShape, "layer shape/text/effect visit order: " + visits);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        });
    }

    @Test
    void zIndexAuthoringOrdersSubmissionSequenceEvenWhenTreeOrderIsReversed() throws Exception {
        deferredRender(() -> {
            try {
                UiStyle backStyle = UiStyle.builder().layer(true).zIndex(0).build();
                UiStyle frontStyle = UiStyle.builder().layer(true).zIndex(3).build();
                UiNode tree = root(
                        spec("front", UiNodeType.PANEL, frontStyle, UiProps.EMPTY,
                                shape("front-base", "rounded-glow", 0xFF00FF00, UiStyle.DEFAULT,
                                        new UiProps(Map.of("radius", 8, "glow", 6, "softness", 4)))),
                        spec("back", UiNodeType.PANEL, backStyle, UiProps.EMPTY,
                                shape("back-base", "rect", 0xFFFF0000, UiStyle.DEFAULT, UiProps.EMPTY)));
                tree.setBounds(new UiBounds(0, 0, 100, 100));
                tree.children().get(0).setBounds(new UiBounds(30, 0, 50, 50));
                tree.children().get(0).children().getFirst().setBounds(new UiBounds(30, 0, 50, 50));
                tree.children().get(1).setBounds(new UiBounds(0, 0, 50, 50));
                tree.children().get(1).children().getFirst().setBounds(new UiBounds(0, 0, 50, 50));
                renderDeferred(tree);
                List<DeferredOrderedSubmit> ordered = orderedSubmits(recorded());
                assertEquals(2, ordered.size());
                // Tree lists the front (z=3) layer first, but the back (z=0) shape batch submits first.
                assertEquals(List.of("shape"), drawSequence(List.of(ordered.get(0))));
                assertEquals(List.of("glow"), drawSequence(List.of(ordered.get(1))));
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        });
    }

    @Test
    void translucentLayerQueuesIsolatedCompositeInsteadOfInlineContent() throws Exception {
        deferredRender(() -> {
            try {
                UiStyle layerStyle = UiStyle.builder().layer(true).opacity(0.5f).build();
                UiNode tree = root(
                        spec("card", UiNodeType.PANEL, layerStyle, UiProps.EMPTY,
                                shape("fill", "rounded", 0xFFFF0000, UiStyle.DEFAULT, UiProps.EMPTY),
                                spec("label", UiNodeType.TEXT, UiStyle.builder().fontSize(14).build(),
                                        UiProps.of("text", "fade"))));
                tree.setBounds(new UiBounds(0, 0, 200, 100));
                tree.children().getFirst().setBounds(new UiBounds(10, 10, 120, 60));
                tree.children().getFirst().children().get(0).setBounds(new UiBounds(10, 10, 120, 60));
                tree.children().getFirst().children().get(1).setBounds(new UiBounds(20, 20, 80, 20));
                renderDeferred(tree);
                List<Deferred2DSubmit> queue = recorded();
                long actions = queue.stream().filter(DeferredActionSubmit.class::isInstance).count();
                assertEquals(1, actions, "translucent layer must enqueue one isolated composite action");
                assertTrue(drawSequence(queue).isEmpty(), "layer content must not be recorded inline with folded alpha");
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        });
    }

    @Test
    void layerClipAnalyticSnapshotIsAttachedToBatchWithoutStencil() throws Exception {
        deferredRender(() -> {
            try {
                UiStyle style = UiStyle.builder().layer(true).radius(18)
                        .layerClip(UiLayerClip.ROUNDED).build();
                UiNode tree = root(
                        spec("card", UiNodeType.PANEL, style, UiProps.EMPTY,
                                shape("fill", "rounded", 0xFF112233, UiStyle.DEFAULT, UiProps.EMPTY)));
                tree.setBounds(new UiBounds(0, 0, 200, 100));
                tree.children().getFirst().setBounds(new UiBounds(10, 10, 120, 60));
                tree.children().getFirst().children().getFirst().setBounds(new UiBounds(10, 10, 120, 60));
                renderDeferred(tree);
                boolean clipped = false;
                for (Deferred2DSubmit submit : recorded()) {
                    if (!(submit instanceof DeferredOrderedSubmit ordered) || ordered.batcher() == null) continue;
                    for (Object entry : ordered.batcher().order) {
                        if (entry instanceof DrawBatch batch && batch.clipSnapshot.active()) {
                            clipped = true;
                            assertEquals(1, batch.clipSnapshot.primitives().size());
                            assertTrue(batch.clipSnapshot.usesAnalyticPipeline());
                        }
                    }
                }
                assertTrue(clipped, "rounded layer clip must lower to analytic clip snapshot, never stencil");
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        });
    }
}
