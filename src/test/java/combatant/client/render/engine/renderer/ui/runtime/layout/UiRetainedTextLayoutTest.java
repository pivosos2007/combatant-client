/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.layout;

import combatant.client.render.engine.renderer.ui.runtime.core.UiEnvironment;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiPropLayoutDependency;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.render.UiTextRenderer;
import combatant.client.render.engine.renderer.ui.runtime.style.UiAlign;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.text.TextRenderer;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiRetainedTextLayoutTest {
    private final UiTextRenderer renderer = new UiTextRenderer();
    private final UiLayoutEngine engine = new UiLayoutEngine(renderer);
    private final TextRenderer font = (TextRenderer) Proxy.newProxyInstance(
            TextRenderer.class.getClassLoader(), new Class<?>[]{TextRenderer.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "getWidth" -> {
                    String text = (String) args[0];
                    int end = args.length == 3 ? (int) args[1] : text.length();
                    yield (double) text.codePointCount(0, end);
                }
                case "getHeight" -> 10.0;
                case "beginSize", "end" -> null;
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> throw new AssertionError(method.getName());
            });

    private static UiNodeSpec spec(String key, UiNodeType type, UiStyle style,
                                   Map<String, Object> props, UiNodeSpec... children) {
        return UiNodeSpec.fromDetachedSnapshot(key, type, UiProps.fromDetachedSnapshot(props),
                style, "", null, Map.of(), Map.of(), List.of(children));
    }

    private static UiNode mount(UiNodeSpec spec) {
        return new UiReconciler().reconcile(null, spec);
    }

    private static UiNodeSpec text(UiStyle style) {
        return spec("text", UiNodeType.TEXT, style, Map.of("text", "abc def"));
    }

    @Test void finalContentWidthAndTranslationReuse() {
        UiNode node = mount(text(UiStyle.builder().padding(1).whiteSpace("normal").build()));
        engine.layout(node, font, 0, 0, 5, 50);
        var first = node.preparedText();
        assertNotNull(first);
        assertEquals(3f, first.request().contentWidth(), .001f);
        assertEquals(List.of("abc", "def"), first.layout().lines().stream().map(UiTextRenderer.TextLine::text).toList());
        engine.layout(node, font, 30, 40, 5, 50);
        assertSame(first, node.preparedText());
        engine.layout(node, font, 0, 0, 9, 50);
        var wider = node.preparedText();
        assertNotSame(first, wider);
        assertEquals(7f, wider.request().contentWidth(), .001f);
        assertEquals(1, wider.layout().lines().size());
    }

    @Test void allocatedProbeDoesNotReplacePublishedText() {
        UiNode node = mount(text(UiStyle.builder().whiteSpace("normal").build()));
        engine.layout(node, font, 0, 0, 7, 40);
        var first = node.preparedText();
        assertNotNull(first);
        var probe = node.measureText(renderer, font, 3, true);
        assertEquals(2, probe.layout().lines().size());
        assertSame(first, node.preparedText());
    }

    @Test void zeroAndUnboundedRemainDifferent() {
        UiNode node = mount(text(UiStyle.builder().textOverflow("ellipsis").build()));
        engine.layout(node, font, 0, 0, Float.POSITIVE_INFINITY, 50);
        assertEquals("abc def", node.preparedText().layout().lines().getFirst().text());
        engine.layout(node, font, 0, 0, 0, 50);
        assertEquals(0f, node.preparedText().request().contentWidth());
        assertEquals("", node.preparedText().layout().lines().getFirst().text());
    }

    @Test void localeAndTypographyInvalidateAndRebuild() {
        UiNode node = mount(text(UiStyle.DEFAULT));
        engine.layout(node, font, 0, 0, 20, 50);
        var first = node.preparedText();
        node.refreshEnvironmentTree(UiEnvironment.EMPTY.with(UiEnvironment.LOCALE, Locale.JAPANESE)
                .with(UiEnvironment.TYPOGRAPHY, "test-profile"), true);
        assertNull(node.preparedText());
        engine.layout(node, font, 0, 0, 20, 50);
        assertNotSame(first, node.preparedText());
        assertEquals(Locale.JAPANESE, node.preparedText().request().locale());
        assertEquals("test-profile", node.preparedText().request().typography());
    }

    @Test void rowShrinkRemeasuresDirectWrappedTextHeight() {
        var rowStyle = UiStyle.builder().align(UiAlign.START).build();
        var textStyle = UiStyle.builder().whiteSpace("normal").shrink(1).build();
        UiNode root = mount(spec("row", UiNodeType.ROW, rowStyle, Map.of(), text(textStyle)));
        engine.layout(root, font, 0, 0, 3, Float.POSITIVE_INFINITY);
        UiNode child = root.children().getFirst();
        assertEquals(3f, child.bounds().width(), .001f);
        assertEquals(20f, root.bounds().height(), .001f);
        assertEquals(20f, child.bounds().height(), .001f);
        assertEquals(2, child.preparedText().layout().lines().size());
    }

    @Test void backendOverridesAreLayoutInputs() {
        assertTrue(UiPropLayoutDependency.affectsLayout(UiNodeType.TEXT, "textBackend"));
        assertTrue(UiPropLayoutDependency.affectsLayout(UiNodeType.TEXT, "backend"));
        assertFalse(UiPropLayoutDependency.affectsLayout(UiNodeType.TEXT, "textGlowColor"));
        UiNode node = mount(text(UiStyle.DEFAULT));
        engine.layout(node, font, 0, 0, 20, 40);
        assertNotNull(node.preparedText());
        node.setProps(UiProps.fromDetachedSnapshot(Map.of("text", "changed")));
        assertNull(node.preparedText());
        engine.layout(node, font, 0, 0, 20, 40);
        assertEquals("changed", node.preparedText().request().text());
    }
}
