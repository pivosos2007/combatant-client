/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw;

import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.text.TextRenderer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiTextMeasureCacheTest {
    private static final float MISSING = Float.NaN;

    @Test
    void hitsRequireRendererSizeBitsAndText() {
        UiTextMeasureCache cache = new UiTextMeasureCache(16);
        TestRenderer first = new TestRenderer(1);
        TestRenderer second = new TestRenderer(2);

        cache.put(first, 12, "label", 42.5f);
        cache.put(first, 12, null, 8.0f);

        assertEquals(42.5f, cache.get(first, 12, "label", MISSING));
        assertEquals(42.5f, cache.get(new TestRenderer(1), 12, "label", MISSING));
        assertEquals(8.0f, cache.get(first, 12, null, MISSING));
        assertTrue(Float.isNaN(cache.get(second, 12, "label", MISSING)));
        assertTrue(Float.isNaN(cache.get(first, 13, "label", MISSING)));
        assertTrue(Float.isNaN(cache.get(first, 12, "other", MISSING)));
        assertTrue(Float.isNaN(cache.get(first, 12, "LABEL", MISSING)));
        assertEquals(2, cache.size());
    }

    @Test
    void replacementKeepsEntryCountAndIgnoresMissingValues() {
        UiTextMeasureCache cache = new UiTextMeasureCache(4);
        TestRenderer renderer = new TestRenderer(1);

        cache.put(renderer, 12, "label", 10.0f);
        cache.put(renderer, 12, "label", 12.0f);
        assertEquals(1, cache.size());
        assertEquals(12.0f, cache.get(renderer, 12, "label", MISSING));

        cache.put(renderer, 12, "label", Float.NaN);
        assertEquals(12.0f, cache.get(renderer, 12, "label", MISSING));
    }

    @Test
    void capacityBoundsEntriesAndClearEmptiesOccupiedSlots() {
        UiTextMeasureCache single = new UiTextMeasureCache(1);
        TestRenderer renderer = new TestRenderer(1);
        single.put(renderer, 1, "first", 1.0f);
        single.put(renderer, 2, "second", 2.0f);
        assertEquals(1, single.size());
        assertTrue(Float.isNaN(single.get(renderer, 1, "first", MISSING)));
        assertEquals(2.0f, single.get(renderer, 2, "second", MISSING));

        UiTextMeasureCache cache = new UiTextMeasureCache(4);
        for (int i = 0; i < 16; i++) {
            cache.put(renderer, i, "text-" + i, i);
        }
        assertTrue(cache.size() <= cache.capacity());
        int hits = 0;
        for (int i = 0; i < 16; i++) {
            if (!Float.isNaN(cache.get(renderer, i, "text-" + i, MISSING))) hits++;
        }
        assertTrue(hits <= 4);
        assertTrue(hits < 16, "bounded cache must evict older measurements");

        cache.clear();
        assertEquals(0, cache.size());
        assertTrue(Float.isNaN(cache.get(renderer, 15, "text-15", MISSING)));
    }

    @Test
    void capacityMustBeAPositivePowerOfTwo() {
        assertThrows(IllegalArgumentException.class, () -> new UiTextMeasureCache(0));
        assertThrows(IllegalArgumentException.class, () -> new UiTextMeasureCache(-4));
        assertThrows(IllegalArgumentException.class, () -> new UiTextMeasureCache(3));
        assertThrows(IllegalArgumentException.class, () -> new UiTextMeasureCache(6));
        assertDoesNotThrow(() -> new UiTextMeasureCache(1));
        assertDoesNotThrow(() -> new UiTextMeasureCache(8));
    }

    private static final class TestRenderer implements TextRenderer {
        private final int id;

        private TestRenderer(int id) {
            this.id = id;
        }

        @Override
        public int hashCode() {
            return id;
        }

        @Override
        public boolean equals(Object obj) {
            return obj instanceof TestRenderer other && other.id == id;
        }

        @Override
        public void setAlpha(double a) {
        }

        @Override
        public void begin(double scale, boolean scaleOnly, boolean big) {
        }

        @Override
        public double getWidth(String text, int length, boolean shadow) {
            return text != null ? length : 0.0;
        }

        @Override
        public double getHeight(boolean shadow) {
            return 0.0;
        }

        @Override
        public double render(String text, double x, double y, RenderColor color, boolean shadow) {
            return x;
        }

        @Override
        public boolean isBuilding() {
            return false;
        }

        @Override
        public void end() {
        }
    }
}
