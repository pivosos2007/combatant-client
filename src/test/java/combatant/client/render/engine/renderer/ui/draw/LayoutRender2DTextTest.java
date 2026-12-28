/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw;

import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.text.Font;
import combatant.client.render.engine.text.TextRenderer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class LayoutRender2DTextTest {
    @BeforeEach
    void resetTextState() {
        LayoutRender2D.invalidateTextCaches();
        LayoutRender2D.setRenderAlphaMultiplier(1.0f);
    }

    @Test
    void measurementCacheReusesResultsAndInvalidatesWithFonts() {
        RecordingTextRenderer renderer = new RecordingTextRenderer("a", new ArrayList<>());
        RecordingTextRenderer other = new RecordingTextRenderer("b", new ArrayList<>());

        float width = LayoutRender2D.textWidth(renderer, "Hello", 12f);
        assertEquals(width, LayoutRender2D.textWidth(renderer, "Hello", 12f));
        assertEquals(1, renderer.widthCalls);
        assertEquals(1, renderer.beginCalls);
        assertEquals(1, renderer.endCalls);

        float largerWidth = LayoutRender2D.textWidth(renderer, "Hello", 18f);
        assertNotEquals(width, largerWidth);
        assertEquals(2, renderer.widthCalls);
        assertEquals(0, other.widthCalls);
        LayoutRender2D.textWidth(other, "Hello", 12f);
        assertEquals(1, other.widthCalls);

        float height = LayoutRender2D.textHeight(renderer, 12f);
        assertEquals(height, LayoutRender2D.textHeight(renderer, 12f));
        assertEquals(1, renderer.heightCalls);
        float tallerHeight = LayoutRender2D.textHeight(renderer, 18f);
        assertNotEquals(height, tallerHeight);
        assertEquals(2, renderer.heightCalls);

        LayoutRender2D.invalidateTextCaches();
        assertEquals(width, LayoutRender2D.textWidth(renderer, "Hello", 12f));
        assertEquals(3, renderer.widthCalls);
        assertEquals(height, LayoutRender2D.textHeight(renderer, 12f));
        assertEquals(3, renderer.heightCalls);
    }

    @Test
    void textBatchGroupsByRendererSizeAndShadowInFirstSeenOrder() {
        List<String> events = new ArrayList<>();
        RecordingTextRenderer a = new RecordingTextRenderer("a", events);
        RecordingTextRenderer b = new RecordingTextRenderer("b", events);
        float scale12 = LayoutRender2D.scaleForSize(12f);
        float scale14 = LayoutRender2D.scaleForSize(14f);

        LayoutRender2D.beginTextBatch();
        LayoutRender2D.drawText(a, "a1", 0, 0, 12f, 0xFFFFFFFF, false);
        LayoutRender2D.drawText(b, "b1", 0, 0, 12f, 0xFFFFFFFF, false);
        LayoutRender2D.drawText(a, "a2", 0, 0, 12f, 0xFFFFFFFF, false);
        LayoutRender2D.drawText(a, "a-shadow", 0, 0, 12f, 0xFFFFFFFF, true);
        LayoutRender2D.drawText(a, "a3", 0, 0, 14f, 0xFFFFFFFF, false);
        LayoutRender2D.drawText(b, "b2", 0, 0, 12f, 0xFFFFFFFF, false);
        LayoutRender2D.endTextBatch();
        LayoutRender2D.endTextBatch();

        assertEquals(List.of(
                "begin:a:" + scale12, "render:a:a1", "render:a:a2", "end:a",
                "begin:b:" + scale12, "render:b:b1", "render:b:b2", "end:b",
                "begin:a:" + scale12, "render:a:a-shadow", "end:a",
                "begin:a:" + scale14, "render:a:a3", "end:a"
        ), events);
        assertEquals(3, a.beginCalls);
        assertEquals(1, b.beginCalls);
        assertEquals(3, a.endCalls);
        assertEquals(1, b.endCalls);
    }

    @Test
    void immediateTextDrawUsesSingleBeginRenderEndBlock() {
        List<String> events = new ArrayList<>();
        RecordingTextRenderer renderer = new RecordingTextRenderer("a", events);
        float scale = LayoutRender2D.scaleForSize(12f);

        LayoutRender2D.drawText(renderer, "solo", 3, 4, 12f, 0xFF112233, false);

        assertEquals(List.of("begin:a:" + scale, "render:a:solo", "end:a"), events);
        assertEquals(0xFF112233, renderer.lastColorArgb);
    }

    @Test
    void verticalFadeIsSnapshottedPerBatchEntryAndResetForNextFrame() {
        List<String> events = new ArrayList<>();
        RecordingTextRenderer renderer = new RecordingTextRenderer("a", events);
        float scale = LayoutRender2D.scaleForSize(12f);

        LayoutRender2D.beginTextBatch();
        try (var ignored = LayoutRender2D.pushBottomAlphaFade(0f, 100f)) {
            LayoutRender2D.drawText(renderer, "fade", 0, 50, 12f, 0xFF112233, false);
        }
        LayoutRender2D.endTextBatch();

        assertEquals(1, renderer.gradientCalls);
        assertArrayEquals(new int[]{0xFF112233, 0x00112233, 0x00112233, 0xFF112233},
                renderer.lastGradient);
        assertEquals(List.of("begin:a:" + scale, "fade:a:fade", "end:a"), events);

        events.clear();
        LayoutRender2D.beginTextBatch();
        LayoutRender2D.drawText(renderer, "plain", 0, 50, 12f, 0xFF112233, false);
        LayoutRender2D.endTextBatch();
        assertEquals(List.of("begin:a:" + scale, "render:a:plain", "end:a"), events);
        assertEquals(1, renderer.gradientCalls);
    }

    @Test
    void invalidatingFontsDropsAnActiveBatchAndReusesCleanEntries() {
        List<String> events = new ArrayList<>();
        RecordingTextRenderer renderer = new RecordingTextRenderer("a", events);
        float scale = LayoutRender2D.scaleForSize(12f);

        LayoutRender2D.beginTextBatch();
        LayoutRender2D.drawText(renderer, "dropped", 0, 0, 12f, 0xFFFFFFFF, false);
        LayoutRender2D.invalidateTextCaches();
        LayoutRender2D.endTextBatch();
        assertTrue(events.isEmpty());
        assertTrue(renderer.renderTexts.isEmpty());

        LayoutRender2D.beginTextBatch();
        LayoutRender2D.drawText(renderer, "kept", 0, 0, 12f, 0xFFFFFFFF, false);
        LayoutRender2D.endTextBatch();
        assertEquals(List.of("begin:a:" + scale, "render:a:kept", "end:a"), events);
        assertEquals(List.of("kept"), renderer.renderTexts);

        events.clear();
        LayoutRender2D.drawText(renderer, "after", 0, 0, 12f, 0xFFFFFFFF, false);
        assertEquals(List.of("begin:a:" + scale, "render:a:after", "end:a"), events);
    }

    private static final class RecordingTextRenderer implements TextRenderer {
        private final String name;
        private final List<String> events;
        private final List<String> renderTexts = new ArrayList<>();
        private int beginCalls;
        private int endCalls;
        private int widthCalls;
        private int heightCalls;
        private int gradientCalls;
        private boolean building;
        private double scale = 1.0;
        private int lastColorArgb;
        private int[] lastGradient;

        private RecordingTextRenderer(String name, List<String> events) {
            this.name = name;
            this.events = events;
        }

        @Override
        public void setAlpha(double a) {
        }

        @Override
        public void begin(double scale, boolean scaleOnly, boolean big) {
            this.scale = scale;
            building = true;
            beginCalls++;
            events.add("begin:" + name + ":" + (float) scale);
        }

        @Override
        public double getWidth(String text, int length, boolean shadow) {
            widthCalls++;
            return (text != null ? text.length() : 0) * 6.0 * scale;
        }

        @Override
        public double getHeight(boolean shadow) {
            heightCalls++;
            return 9.0 * scale;
        }

        @Override
        public double render(String text, double x, double y, RenderColor color, boolean shadow) {
            lastColorArgb = color.argb();
            renderTexts.add(text);
            events.add("render:" + name + ":" + text);
            return x + text.length() * 6.0 * scale;
        }

        @Override
        public double renderQuadGradient(String text, double x, double y,
                                         Font.GlyphQuadGradient gradient, boolean shadow) {
            gradientCalls++;
            int[] out = new int[4];
            gradient.colors(0, text.charAt(0), 0.0, 0.0, 1.0, 100.0, out);
            lastGradient = out;
            events.add("fade:" + name + ":" + text);
            return x + text.length() * 6.0 * scale;
        }

        @Override
        public boolean isBuilding() {
            return building;
        }

        @Override
        public void end() {
            building = false;
            endCalls++;
            events.add("end:" + name);
        }
    }
}
