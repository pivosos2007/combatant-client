/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRenderTransform;
import combatant.client.render.engine.renderer.ui.runtime.style.UiAlign;
import combatant.client.render.engine.renderer.ui.runtime.style.UiAlignContent;
import combatant.client.render.engine.renderer.ui.runtime.style.UiFlexWrap;
import combatant.client.render.engine.renderer.ui.runtime.style.UiJustify;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Shared A2.3 authored scenario through actual Javet and native layout.
 *
 * <p>This fixture records the authored tree and logical/render-space bounds only. It does not
 * prove GPU command suppression or parent scissor restoration; those remain joint D1/D2 checks.</p>
 */
final class UiScriptClipWrapScrollAuthoringTest {
    private static final double[] SCALES = {1.0, 1.25, 2.0};

    private static String fixtureSource() throws Exception {
        try (var stream = Objects.requireNonNull(UiScriptClipWrapScrollAuthoringTest.class
                .getResourceAsStream("/assets/combatant/ui/test/clip-wrap-scroll-fixture.js"))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static UiScriptModule fixtureModule() throws Exception {
        var fixture = UiScriptModuleId.of("combatant:test/clip-wrap-scroll-fixture.js");
        var sources = new HashMap<UiScriptModuleId, String>();
        for (String file : new String[]{"layout-size.js", "layout.js"}) {
            sources.put(UiScriptModuleId.of("combatant:api/" + file), UiScriptTestModules.apiSource(file));
        }
        sources.put(fixture, fixtureSource());
        return UiScriptTestModules.load(sources, fixture);
    }

    private static UiNodeSpec child(UiNodeSpec root, String key) {
        return root.children().stream().filter(child -> key.equals(child.key())).findFirst().orElseThrow();
    }

    private static UiNode child(UiNode root, String key) {
        return root.children().stream().filter(child -> key.equals(child.key())).findFirst().orElseThrow();
    }

    private static void near(String label, double expected, double actual) {
        assertTrue(Math.abs(expected - actual) <= 0.0002 * Math.max(1.01, Math.abs(expected)),
                () -> label + ": expected " + expected + " but was " + actual);
    }

    private static void bounds(UiNode node, double x, double y, double width, double height) {
        near(node.key() + ".x", x, node.bounds().x());
        near(node.key() + ".y", y, node.bounds().y());
        near(node.key() + ".width", width, node.bounds().width());
        near(node.key() + ".height", height, node.bounds().height());
    }

    private static boolean intersects(UiBounds left, UiBounds right) {
        return Math.min(left.x() + left.width(), right.x() + right.width()) > Math.max(left.x(), right.x())
                && Math.min(left.y() + left.height(), right.y() + right.height()) > Math.max(left.y(), right.y());
    }

    @Test void fixtureRecordsExpectedTreeThroughJavetAtAllScales() throws Exception {
        var module = fixtureModule();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            int frame = 1;
            for (double scale : SCALES) {
                var result = instance.renderTracked(module, new UiScriptRenderContext(frame++, 0, 0, 168, 64,
                        UiProps.fromDetachedSnapshot(Map.of("scale", scale))));
                assertTrue(result.success(), () -> String.valueOf(result.error()));
                var root = result.root();
                assertEquals(UiNodeType.STACK, root.type());
                assertEquals("root", root.key());
                assertEquals("clip-wrap-scroll", root.metadata().get("scene"));
                near("root.meta.scale", scale, ((Number) root.metadata().get("scale")).doubleValue());
                assertEquals(List.of("clip", "sibling"), root.children().stream().map(UiNodeSpec::key).toList());

                var clip = child(root, "clip");
                assertEquals(UiNodeType.STACK, clip.type());
                assertEquals("hidden", clip.inlineStyle().values().get("overflow"));
                assertEquals("absolute", clip.inlineStyle().values().get("position"));
                near("clip.x", 12, ((Number) clip.inlineStyle().values().get("left")).doubleValue());
                near("clip.y", 8, ((Number) clip.inlineStyle().values().get("top")).doubleValue());
                near("clip.w", 96, ((Number) clip.inlineStyle().values().get("width")).doubleValue());
                near("clip.h", 48, ((Number) clip.inlineStyle().values().get("height")).doubleValue());
                assertEquals(1, clip.children().size());

                var hidden = child(clip, "hidden");
                assertEquals(UiNodeType.STACK, hidden.type());
                assertEquals("hidden", hidden.inlineStyle().values().get("overflow"));
                assertEquals(Boolean.TRUE, hidden.inlineStyle().values().get("clip"));
                near("hidden.w", 76, ((Number) hidden.inlineStyle().values().get("width")).doubleValue());
                near("hidden.h", 32, ((Number) hidden.inlineStyle().values().get("height")).doubleValue());
                assertEquals(List.of("scroll", "empty-rect"),
                        hidden.children().stream().map(UiNodeSpec::key).toList());

                var scroll = child(hidden, "scroll");
                assertEquals(UiNodeType.SCROLL, scroll.type());
                var scrollStyle = scroll.inlineStyle().values();
                assertEquals("scroll-y", scrollStyle.get("overflow"));
                assertEquals(Boolean.TRUE, scrollStyle.get("clip"));
                assertEquals("absolute", scrollStyle.get("position"));
                near("scroll.w", 76, ((Number) scrollStyle.get("width")).doubleValue());
                near("scroll.h", 32, ((Number) scrollStyle.get("height")).doubleValue());
                assertEquals("flex", scrollStyle.get("display"));
                assertEquals("none", scrollStyle.get("gridtemplatecolumns"));
                assertEquals("none", scrollStyle.get("gridtemplaterows"));
                assertEquals("row", scrollStyle.get("flexdirection"));
                assertEquals("wrap", scrollStyle.get("flexwrap"));
                near("scroll.gap", 4, ((Number) scrollStyle.get("gap")).doubleValue());
                near("scroll.lineGap", 2, ((Number) scrollStyle.get("linegap")).doubleValue());
                assertEquals("start", scrollStyle.get("alignitems"));
                assertEquals("start", scrollStyle.get("justifycontent"));
                assertEquals("start", scrollStyle.get("aligncontent"));
                assertEquals(List.of("item:a", "item:b", "item:c", "item:d", "item:e"),
                        scroll.children().stream().map(UiNodeSpec::key).toList());
                for (var item : scroll.children()) {
                    assertEquals(UiNodeType.SHAPE, item.type());
                    near("item intrinsicWidth", 32, item.props().number("intrinsicWidth", -1));
                    near("item intrinsicHeight", 12, item.props().number("intrinsicHeight", -1));
                    assertTrue(item.children().isEmpty());
                }

                var empty = child(hidden, "empty-rect");
                assertEquals(UiNodeType.SHAPE, empty.type());
                assertEquals("box", empty.props().get("shape"));
                assertEquals("absolute", empty.inlineStyle().values().get("position"));
                near("empty.left", 120, ((Number) empty.inlineStyle().values().get("left")).doubleValue());
                near("empty.top", 80, ((Number) empty.inlineStyle().values().get("top")).doubleValue());
                near("empty.w", 18, ((Number) empty.inlineStyle().values().get("width")).doubleValue());
                near("empty.h", 10, ((Number) empty.inlineStyle().values().get("height")).doubleValue());
                assertTrue(empty.children().isEmpty());

                var sibling = child(root, "sibling");
                assertEquals(UiNodeType.PANEL, sibling.type());
                assertEquals("#FF22AA44", sibling.inlineStyle().values().get("backgroundcolor"));
                assertEquals("absolute", sibling.inlineStyle().values().get("position"));
                near("sibling.left", 116, ((Number) sibling.inlineStyle().values().get("left")).doubleValue());
                near("sibling.top", 8, ((Number) sibling.inlineStyle().values().get("top")).doubleValue());
                near("sibling.w", 40, ((Number) sibling.inlineStyle().values().get("width")).doubleValue());
                near("sibling.h", 24, ((Number) sibling.inlineStyle().values().get("height")).doubleValue());
                assertTrue(sibling.children().isEmpty());
            }
        }
    }

    @Test void wrappedScrollEmptyChildAndSiblingMatchNativeLayoutAcrossScales() throws Exception {
        var module = fixtureModule();
        var runtime = new UiRuntime();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            int frame = 1;
            for (double scale : SCALES) {
                var result = instance.renderTracked(module, new UiScriptRenderContext(frame++, 0, 0, 168, 64,
                        UiProps.fromDetachedSnapshot(Map.of("scale", scale))));
                assertTrue(result.success(), () -> String.valueOf(result.error()));
                runtime.setTree(result.root());
                runtime.layout(null, 0, 0, 168, 64);
                var root = runtime.root();
                bounds(root, 0, 0, 168, 64);

                var clip = child(root, "clip");
                bounds(clip, 12, 8, 96, 48);
                assertEquals(UiOverflow.HIDDEN, clip.style().overflow());
                assertTrue(clip.style().clip());
                assertTrue(clip.style().absolute());

                var hidden = child(clip, "hidden");
                bounds(hidden, 16, 12, 76, 32);
                assertEquals(UiOverflow.HIDDEN, hidden.style().overflow());
                assertTrue(hidden.style().clip());
                assertTrue(hidden.style().absolute());

                var scroll = child(hidden, "scroll");
                bounds(scroll, 16, 12, 76, 32);
                assertEquals(UiOverflow.SCROLL_Y, scroll.style().overflow());
                assertTrue(scroll.style().clip());
                assertEquals(UiFlexWrap.WRAP, scroll.style().flexWrap());
                near("scroll.gap", 4, scroll.style().gap());
                near("scroll.lineGap", 2, scroll.style().lineGap());
                assertEquals(UiAlign.START, scroll.style().align());
                assertEquals(UiJustify.START, scroll.style().justify());
                assertEquals(UiAlignContent.START, scroll.style().alignContent());
                assertTrue(scroll.state().contentHeight() > scroll.bounds().height(),
                        "wrapped lines must exceed the scroll viewport height");
                assertEquals(List.of("item:a", "item:b", "item:c", "item:d", "item:e"),
                        scroll.children().stream().map(UiNode::key).toList());
                bounds(scroll.children().get(0), 16, 12, 32, 12);
                bounds(scroll.children().get(1), 52, 12, 32, 12);
                bounds(scroll.children().get(2), 16, 26, 32, 12);
                bounds(scroll.children().get(3), 52, 26, 32, 12);
                bounds(scroll.children().get(4), 16, 40, 32, 12);

                var empty = child(hidden, "empty-rect");
                bounds(empty, 136, 92, 18, 10);
                assertFalse(intersects(hidden.bounds(), empty.bounds()),
                        "empty child rectangle must not intersect its clipped parent");
                var transform = new UiRenderTransform(0f, 0f, (float) scale);
                assertFalse(intersects(transform.bounds(hidden.bounds()), transform.bounds(empty.bounds())),
                        "empty child intersection must remain empty at scale " + scale);

                var sibling = child(root, "sibling");
                bounds(sibling, 116, 8, 40, 24);
                assertFalse(sibling.style().clip());
                assertEquals(UiOverflow.VISIBLE, sibling.style().overflow());
                var siblingRender = transform.bounds(sibling.bounds());
                near("sibling render x", 116 * scale, siblingRender.x());
                near("sibling render y", 8 * scale, siblingRender.y());
                near("sibling render w", 40 * scale, siblingRender.width());
                near("sibling render h", 24 * scale, siblingRender.height());
            }
        } finally {
            runtime.releaseDocument();
        }
    }
}
