/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.draw;

import combatant.client.render.engine.text.Fonts;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.TextSizing;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class LayoutRender2DTextMeasureCacheTest {
    @Test
    void widthCacheHitsSkipRendererAndMatchUncachedMeasurement() {
        CountingRenderer font = new CountingRenderer();
        LayoutRender2D.invalidateTextCaches();
        float expected = expectedWidth("hello", 12f);
        float first = LayoutRender2D.textWidth(font.proxy, "hello", 12f);
        assertEquals(expected, first, 0.0f);
        assertEquals(1, font.widthCalls);
        assertEquals(0, font.heightCalls);

        float second = LayoutRender2D.textWidth(font.proxy, "hello", 12f);
        assertEquals(first, second, 0.0f);
        assertEquals(1, font.widthCalls);

        float otherSize = LayoutRender2D.textWidth(font.proxy, "hello", 16f);
        assertEquals(expectedWidth("hello", 16f), otherSize, 0.0f);
        assertEquals(2, font.widthCalls);

        float otherText = LayoutRender2D.textWidth(font.proxy, "hello!", 12f);
        assertEquals(expectedWidth("hello!", 12f), otherText, 0.0f);
        assertEquals(3, font.widthCalls);
    }

    @Test
    void heightCacheHitsAndSeparatesSizesAndRenderers() {
        CountingRenderer first = new CountingRenderer();
        CountingRenderer second = new CountingRenderer();
        LayoutRender2D.invalidateTextCaches();
        float expected = expectedHeight(12f);
        assertEquals(expected, LayoutRender2D.textHeight(first.proxy, 12f), 0.0f);
        assertEquals(1, first.heightCalls);
        assertEquals(expected, LayoutRender2D.textHeight(first.proxy, 12f), 0.0f);
        assertEquals(1, first.heightCalls);
        float otherSize = LayoutRender2D.textHeightCacheSlot(first.proxy, 12f)
                == LayoutRender2D.textHeightCacheSlot(first.proxy, 16f) ? 17f : 16f;
        assertEquals(expectedHeight(otherSize), LayoutRender2D.textHeight(first.proxy, otherSize), 0.0f);
        assertEquals(2, first.heightCalls);

        float secondSize = 12f;
        while (LayoutRender2D.textHeightCacheSlot(second.proxy, secondSize)
                == LayoutRender2D.textHeightCacheSlot(first.proxy, 12f)) {
            secondSize += 1f;
        }
        assertEquals(expectedHeight(secondSize), LayoutRender2D.textHeight(second.proxy, secondSize), 0.0f);
        assertEquals(1, second.heightCalls);
        assertEquals(expected, LayoutRender2D.textHeight(first.proxy, 12f), 0.0f);
        assertEquals(2, first.heightCalls);
    }

    @Test
    void collidingWidthKeysNeverReturnAnotherEntrysMeasurement() {
        CountingRenderer font = new CountingRenderer();
        LayoutRender2D.invalidateTextCaches();
        String base = "base";
        float size = 10f;
        int slot = LayoutRender2D.textWidthCacheSlot(font.proxy, size, base);
        String colliding = null;
        for (int i = 0; i < 200_000 && colliding == null; i++) {
            String candidate = "collision-" + i;
            if (LayoutRender2D.textWidthCacheSlot(font.proxy, size, candidate) == slot) colliding = candidate;
        }
        assertNotNull(colliding, "expected to find a direct-mapped collision");

        float baseWidth = LayoutRender2D.textWidth(font.proxy, base, size);
        assertEquals(expectedWidth(base, size), baseWidth, 0.0f);
        float collidingWidth = LayoutRender2D.textWidth(font.proxy, colliding, size);
        assertEquals(expectedWidth(colliding, size), collidingWidth, 0.0f);
        assertTrue(baseWidth != collidingWidth);
        assertEquals(2, font.widthCalls);

        // The colliding entry replaced "base"; re-measuring "base" must miss and return its own width.
        assertEquals(baseWidth, LayoutRender2D.textWidth(font.proxy, base, size), 0.0f);
        assertEquals(3, font.widthCalls);
        assertEquals(collidingWidth, LayoutRender2D.textWidth(font.proxy, colliding, size), 0.0f);
        assertEquals(4, font.widthCalls);
    }

    @Test
    void collidingHeightKeysNeverReturnAnotherEntrysMeasurement() {
        CountingRenderer font = new CountingRenderer();
        LayoutRender2D.invalidateTextCaches();
        int slot = LayoutRender2D.textHeightCacheSlot(font.proxy, 10f);
        float collidingSize = -1f;
        for (int i = 1; i < 200_000 && collidingSize < 0f; i++) {
            float candidate = 10f + i * 0.01f;
            if (LayoutRender2D.textHeightCacheSlot(font.proxy, candidate) == slot) collidingSize = candidate;
        }
        assertTrue(collidingSize > 0f, "expected to find a height-slot collision");
        float baseHeight = LayoutRender2D.textHeight(font.proxy, 10f);
        float collidingHeight = LayoutRender2D.textHeight(font.proxy, collidingSize);
        assertEquals(expectedHeight(10f), baseHeight, 0.0f);
        assertEquals(expectedHeight(collidingSize), collidingHeight, 0.0f);
        assertTrue(baseHeight != collidingHeight);
        assertEquals(2, font.heightCalls);
        assertEquals(baseHeight, LayoutRender2D.textHeight(font.proxy, 10f), 0.0f);
        assertEquals(3, font.heightCalls);
    }

    @Test
    void fontGenerationChangeInvalidatesBothCaches() {
        CountingRenderer font = new CountingRenderer();
        LayoutRender2D.invalidateTextCaches();
        float width = LayoutRender2D.textWidth(font.proxy, "generation", 14f);
        float height = LayoutRender2D.textHeight(font.proxy, 14f);
        assertEquals(1, font.widthCalls);
        assertEquals(1, font.heightCalls);
        assertEquals(width, LayoutRender2D.textWidth(font.proxy, "generation", 14f), 0.0f);
        assertEquals(height, LayoutRender2D.textHeight(font.proxy, 14f), 0.0f);
        assertEquals(1, font.widthCalls);
        assertEquals(1, font.heightCalls);

        LayoutRender2D.applyFontGeneration(Fonts.generation() + 1L);
        assertEquals(expectedWidth("generation", 14f),
                LayoutRender2D.textWidth(font.proxy, "generation", 14f), 0.0f);
        assertEquals(expectedHeight(14f), LayoutRender2D.textHeight(font.proxy, 14f), 0.0f);
        assertEquals(2, font.widthCalls);
        assertEquals(2, font.heightCalls);
        assertEquals(width, LayoutRender2D.textWidth(font.proxy, "generation", 14f), 0.0f);
        assertEquals(height, LayoutRender2D.textHeight(font.proxy, 14f), 0.0f);
        assertEquals(2, font.widthCalls);
        assertEquals(2, font.heightCalls);
    }

    @Test
    void edgeInputsAndSizesMatchUncachedMeasurement() {
        CountingRenderer font = new CountingRenderer();
        LayoutRender2D.invalidateTextCaches();
        assertEquals(0f, LayoutRender2D.textWidth(font.proxy, "", 12f), 0.0f);
        assertEquals(0f, LayoutRender2D.textWidth(font.proxy, null, 12f), 0.0f);
        assertEquals(0f, LayoutRender2D.textWidth(null, "text", 12f), 0.0f);
        assertEquals(0f, LayoutRender2D.textHeight(null, 12f), 0.0f);
        assertEquals(0, font.widthCalls + font.heightCalls);

        String[] texts = {"a", "hello world", "line one\nline two", "\u65e5\u672c\u8a9e"};
        float[] sizes = {0f, -3f, 0.18f, 10f, 18f, 27.5f, 64f};
        int expectedWidthCalls = 0;
        int expectedHeightCalls = 0;
        for (float size : sizes) {
            float height = LayoutRender2D.textHeight(font.proxy, size);
            expectedHeightCalls++;
            assertEquals(expectedHeight(size), height, 0.0f);
            for (String text : texts) {
                float width = LayoutRender2D.textWidth(font.proxy, text, size);
                expectedWidthCalls++;
                assertEquals(expectedWidth(text, size), width, 0.0f);
            }
        }
        assertEquals(expectedWidthCalls, font.widthCalls);
        assertEquals(expectedHeightCalls, font.heightCalls);
    }

    private static float expectedScale(float size) {
        return TextSizing.scaleForSize(size);
    }

    private static float expectedWidth(String text, float size) {
        double scale = expectedScale(size);
        return (float) (text.length() * 3.5 * scale);
    }

    private static float expectedHeight(float size) {
        double scale = expectedScale(size);
        return (float) (11.0 * scale);
    }

    private static final class CountingRenderer implements InvocationHandler {
        final TextRenderer proxy;
        int widthCalls;
        int heightCalls;
        double scale = 1.0;

        CountingRenderer() {
            proxy = (TextRenderer) Proxy.newProxyInstance(
                    TextRenderer.class.getClassLoader(),
                    new Class<?>[]{TextRenderer.class},
                    this);
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            switch (method.getName()) {
                case "begin":
                    scale = (double) args[0];
                    return null;
                case "end":
                    return null;
                case "getWidth":
                    widthCalls++;
                    return (double) ((String) args[0]).length() * 3.5 * scale;
                case "getHeight":
                    heightCalls++;
                    return 11.0 * scale;
                case "hashCode":
                    return System.identityHashCode(proxy);
                case "equals":
                    return proxy == args[0];
                case "toString":
                    return "CountingRenderer";
                default:
                    throw new AssertionError("Unexpected TextRenderer call: " + method.getName());
            }
        }
    }
}
