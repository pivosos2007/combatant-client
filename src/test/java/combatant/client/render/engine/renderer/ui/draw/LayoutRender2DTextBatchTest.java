/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.draw;

import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.TextSizing;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class LayoutRender2DTextBatchTest {
    @Test
    void groupsPreserveFirstSeenGroupOrderAndWithinGroupSubmissionOrder() {
        LayoutRender2D.invalidateTextCaches();
        List<String> events = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        List<RenderColor> colorRefs = new ArrayList<>();
        RecordingRenderer fontA = new RecordingRenderer("A", events, colors, colorRefs);
        RecordingRenderer fontB = new RecordingRenderer("B", events, colors, colorRefs);

        LayoutRender2D.beginTextBatch();
        LayoutRender2D.drawText(fontA.proxy, "a1", 0f, 0f, 12f, 0xFF112233, false);
        LayoutRender2D.drawText(fontB.proxy, "b1", 1f, 0f, 12f, 0xFF445566, false);
        LayoutRender2D.drawText(fontA.proxy, "a2", 2f, 0f, 12f, 0xFF778899, true);
        LayoutRender2D.drawText(fontA.proxy, "a3", 3f, 0f, 12f, 0xFFAABBCC, false);
        LayoutRender2D.drawText(fontA.proxy, "a4", 4f, 0f, 16f, 0xFFDDEEFF, false);
        LayoutRender2D.drawText(fontB.proxy, "b2", 5f, 0f, 12f, 0xFF010203, false);
        assertEquals(6, LayoutRender2D.textBatchActiveCount());

        LayoutRender2D.endTextBatch();
        assertEquals(0, LayoutRender2D.textBatchActiveCount());

        assertEquals(List.of(
                "A:begin:" + TextSizing.scaleForSize(12f),
                "A:render:a1:false",
                "A:render:a3:false",
                "A:end",
                "B:begin:" + TextSizing.scaleForSize(12f),
                "B:render:b1:false",
                "B:render:b2:false",
                "B:end",
                "A:begin:" + TextSizing.scaleForSize(12f),
                "A:render:a2:true",
                "A:end",
                "A:begin:" + TextSizing.scaleForSize(16f),
                "A:render:a4:false",
                "A:end"
        ), events);
        assertEquals(List.of(0xFF112233, 0xFFAABBCC, 0xFF445566, 0xFF010203, 0xFF778899, 0xFFDDEEFF), colors);
        for (int i = 1; i < colorRefs.size(); i++) {
            assertSame(colorRefs.getFirst(), colorRefs.get(i), "non-fade batch draws reuse scratch RenderColor");
        }
    }

    @Test
    void bucketedGroupingAboveThresholdPreservesAllGroupsAndClearsActiveCount() {
        LayoutRender2D.invalidateTextCaches();
        List<String> events = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        List<RenderColor> colorRefs = new ArrayList<>();
        RecordingRenderer font = new RecordingRenderer("F", events, colors, colorRefs);

        int distinctSizes = 40;
        LayoutRender2D.beginTextBatch();
        for (int i = 0; i < distinctSizes; i++) {
            LayoutRender2D.drawText(font.proxy, "first-" + i, i, 0f, 10f + i, 0xFFFFFFFF, false);
        }
        for (int i = distinctSizes - 1; i >= 0; i--) {
            LayoutRender2D.drawText(font.proxy, "second-" + i, i, 10f, 10f + i, 0xFFEEEEEE, false);
        }
        LayoutRender2D.endTextBatch();
        assertEquals(0, LayoutRender2D.textBatchActiveCount());

        // Each distinct size gets exactly one begin/end pair with first-i followed by second-i.
        assertEquals(distinctSizes * 4, events.size());
        for (int i = 0; i < distinctSizes; i++) {
            int base = i * 4;
            assertEquals("F:begin:" + TextSizing.scaleForSize(10f + i), events.get(base));
            assertEquals("F:render:first-" + i + ":false", events.get(base + 1));
            assertEquals("F:render:second-" + i + ":false", events.get(base + 2));
            assertEquals("F:end", events.get(base + 3));
        }

        // Second identical batch succeeds with empty residual state.
        events.clear();
        LayoutRender2D.beginTextBatch();
        LayoutRender2D.drawText(font.proxy, "again", 0f, 0f, 12f, 0xFF123456, false);
        LayoutRender2D.endTextBatch();
        assertEquals(0, LayoutRender2D.textBatchActiveCount());
        assertEquals(3, events.size());
        assertTrue(events.get(1).contains("again"));
    }

    private static final class RecordingRenderer implements InvocationHandler {
        final String name;
        final List<String> events;
        final List<Integer> colors;
        final List<RenderColor> colorRefs;
        final TextRenderer proxy;

        RecordingRenderer(String name, List<String> events, List<Integer> colors, List<RenderColor> colorRefs) {
            this.name = name;
            this.events = events;
            this.colors = colors;
            this.colorRefs = colorRefs;
            this.proxy = (TextRenderer) Proxy.newProxyInstance(
                    TextRenderer.class.getClassLoader(),
                    new Class<?>[]{TextRenderer.class},
                    this);
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            return switch (method.getName()) {
                case "begin" -> {
                    events.add(name + ":begin:" + ((Number) args[0]).floatValue());
                    yield null;
                }
                case "end" -> {
                    events.add(name + ":end");
                    yield null;
                }
                case "render" -> {
                    RenderColor color = (RenderColor) args[3];
                    events.add(name + ":render:" + args[0] + ":" + args[4]);
                    colors.add(color.argb());
                    colorRefs.add(color);
                    yield 1.0;
                }
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                case "toString" -> name;
                default -> throw new AssertionError("Unexpected call: " + method.getName());
            };
        }
    }
}
