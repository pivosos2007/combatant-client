/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.text.TextEffectSpec;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.TextSizing;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UiTextRendererCacheTest {
    @Test
    void heightCacheSeparatesShadowsAndHandlesDirectMappedCollisions() {
        UiTextRenderer uiText = new UiTextRenderer();
        StubRenderer font = new StubRenderer();
        UiStyle base = UiStyle.builder().fontSize(12f).textShadow(false).build();
        UiStyle shadowed = UiStyle.builder(base).textShadow(true).build();

        float h1 = uiText.measureHeight(font.proxy, "a", base);
        float h2 = uiText.measureHeight(font.proxy, "b", base);
        assertEquals(h1, h2, 0.0f);
        assertEquals(1, font.heightCalls);

        float hs = uiText.measureHeight(font.proxy, "a", shadowed);
        assertTrue(hs > h1);
        assertEquals(2, font.heightCalls);

        int slot = UiTextRenderer.heightCacheSlot(font.proxy, 12f, false);
        float collidingSize = -1f;
        for (int i = 1; i < 200_000 && collidingSize < 0f; i++) {
            float candidate = 12f + i * 0.05f;
            if (UiTextRenderer.heightCacheSlot(font.proxy, candidate, false) == slot) {
                collidingSize = candidate;
            }
        }
        assertTrue(collidingSize > 0f, "expected a direct-mapped height cache collision");
        UiStyle collidingStyle = UiStyle.builder().fontSize(collidingSize).textShadow(false).build();
        float hc = uiText.measureHeight(font.proxy, "c", collidingStyle);
        assertTrue(hc != h1);
        assertEquals(3, font.heightCalls);

        assertEquals(h1, uiText.measureHeight(font.proxy, "a", base), 0.0f);
        assertEquals(4, font.heightCalls);
    }

    @Test
    void singleEmptyAndMultilineLayoutsRemainImmutableAndAccurate() {
        UiTextRenderer uiText = new UiTextRenderer();
        StubRenderer font = new StubRenderer();
        UiStyle style = UiStyle.builder().fontSize(12f).whiteSpace("normal").build();

        UiTextRenderer.TextLayout empty = uiText.layout(font.proxy, "", style, 100f);
        assertTrue(empty.lines().isEmpty());
        assertFalse(empty.multiline());
        assertThrows(UnsupportedOperationException.class,
                () -> empty.lines().add(new UiTextRenderer.TextLine("x", 1f)));

        UiTextRenderer.TextLayout single = uiText.layout(font.proxy, "hello   world", style, Float.POSITIVE_INFINITY);
        assertEquals(1, single.lines().size());
        assertFalse(single.multiline());
        assertEquals("hello world", single.lines().getFirst().text());
        assertThrows(UnsupportedOperationException.class,
                () -> single.lines().add(new UiTextRenderer.TextLine("x", 1f)));

        UiStyle preWrap = UiStyle.builder().fontSize(12f).whiteSpace("pre-wrap").build();
        UiTextRenderer.TextLayout multi = uiText.layout(font.proxy, "one\ntwo", preWrap, 100f);
        assertEquals(2, multi.lines().size());
        assertTrue(multi.multiline());
        assertEquals("one", multi.lines().get(0).text());
        assertEquals("two", multi.lines().get(1).text());
    }

    @Test
    void disabledTextEffectFastPathReturnsSharedNoneAndReusesScratchColor() {
        UiStyle defaultStyle = UiStyle.builder().fontSize(12f).build();
        String[] disabled = {null, "", "none", "NONE", "off", "false"};
        for (String value : disabled) {
            UiProps props = value == null ? UiProps.EMPTY : UiProps.of("textEffect", value);
            UiNode node = UiNode.create(new UiNodeSpec("t", UiNodeType.TEXT, props, defaultStyle, "", List.of()));
            assertSame(TextEffectSpec.NONE, UiTextNodeRenderer.resolveEffect(node, defaultStyle));
        }

        UiNode flowNode = UiNode.create(new UiNodeSpec(
                "f", UiNodeType.TEXT,
                new UiProps(Map.of("textEffect", "flow", "textEffectSpeed", 5, "textEffectPhase", 0.25f)),
                defaultStyle, "", List.of()));
        TextEffectSpec enabled = UiTextNodeRenderer.resolveEffect(flowNode, defaultStyle);
        assertTrue(enabled.enabled());
        assertEquals("flow", enabled.kind());
        assertEquals(0.25f, enabled.phase(), 0.0f);

        UiTextRenderer uiText = new UiTextRenderer();
        StubRenderer font = new StubRenderer();
        UiTextRenderer.LayoutRequest req = uiText.request(font.proxy, "ab", defaultStyle, 100f, Locale.ROOT, "");
        UiTextRenderer.TextLine line = new UiTextRenderer.TextLine("ab", 10f);
        uiText.renderLine(req, line, 0f, 0f, 0xFF112233, TextEffectSpec.NONE, 1.0f);
        uiText.renderLine(req, line, 0f, 0f, 0xFF445566, null, 1.0f);
        assertEquals(List.of(0xFF112233, 0xFF445566), font.renderedColors);
        assertSame(font.colorRefs.get(0), font.colorRefs.get(1));
    }

    private static final class StubRenderer implements InvocationHandler {
        final TextRenderer proxy;
        final List<Integer> renderedColors = new ArrayList<>();
        final List<RenderColor> colorRefs = new ArrayList<>();
        double scale = 1.0;
        int heightCalls;

        StubRenderer() {
            proxy = (TextRenderer) Proxy.newProxyInstance(
                    TextRenderer.class.getClassLoader(),
                    new Class<?>[]{TextRenderer.class},
                    this);
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            return switch (method.getName()) {
                case "beginSize" -> {
                    scale = TextSizing.scaleForSize((double) args[0]);
                    yield null;
                }
                case "begin" -> {
                    scale = (double) args[0];
                    yield null;
                }
                case "end" -> null;
                case "getWidth" -> ((String) args[0]).length() * 4.0 * scale;
                case "getHeight" -> {
                    heightCalls++;
                    boolean shadow = (boolean) args[0];
                    yield (shadow ? 12.0 : 10.0) * scale;
                }
                case "render" -> {
                    RenderColor color = (RenderColor) args[3];
                    renderedColors.add(color.argb());
                    colorRefs.add(color);
                    yield 1.0;
                }
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                case "toString" -> "StubRenderer";
                default -> throw new AssertionError("Unexpected call: " + method.getName());
            };
        }
    }
}
