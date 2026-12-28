/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw;

import combatant.client.render.engine.text.TextRenderer;

import java.util.Arrays;

/**
 * Bounded direct-mapped cache for UI text measurements. Lookups use caller-provided key parts
 * and never allocate probe records; collision replacement only causes a recomputation.
 */
final class UiTextMeasureCache {
    private final TextRenderer[] renderers;
    private final int[] sizeBits;
    private final String[] texts;
    private final float[] values;
    private final boolean[] occupied;
    private final int mask;
    private int size;

    UiTextMeasureCache(int capacity) {
        if (capacity < 1 || (capacity & (capacity - 1)) != 0) {
            throw new IllegalArgumentException("capacity must be a positive power of two");
        }
        this.renderers = new TextRenderer[capacity];
        this.sizeBits = new int[capacity];
        this.texts = new String[capacity];
        this.values = new float[capacity];
        this.occupied = new boolean[capacity];
        this.mask = capacity - 1;
    }

    float get(TextRenderer renderer, int bits, String text, float missing) {
        int slot = slot(renderer, bits, text);
        if (!occupied[slot] || sizeBits[slot] != bits) return missing;
        if (!sameRenderer(renderer, renderers[slot]) || !sameText(text, texts[slot])) return missing;
        return values[slot];
    }

    void put(TextRenderer renderer, int bits, String text, float value) {
        if (Float.isNaN(value)) return;
        int slot = slot(renderer, bits, text);
        if (!occupied[slot]) {
            occupied[slot] = true;
            size++;
        }
        renderers[slot] = renderer;
        sizeBits[slot] = bits;
        texts[slot] = text;
        values[slot] = value;
    }

    void clear() {
        if (size == 0) return;
        Arrays.fill(renderers, null);
        Arrays.fill(sizeBits, 0);
        Arrays.fill(texts, null);
        Arrays.fill(values, 0.0f);
        Arrays.fill(occupied, false);
        size = 0;
    }

    int size() {
        return size;
    }

    int capacity() {
        return occupied.length;
    }

    private int slot(TextRenderer renderer, int bits, String text) {
        int hash = renderer != null ? renderer.hashCode() : 0;
        hash = 31 * hash + bits;
        hash = 31 * hash + (text != null ? text.hashCode() : 0);
        hash ^= hash >>> 16;
        return hash & mask;
    }

    private static boolean sameRenderer(TextRenderer first, TextRenderer second) {
        return first == second || (first != null && first.equals(second));
    }

    private static boolean sameText(String first, String second) {
        return first == second || (first != null && first.equals(second));
    }
}
