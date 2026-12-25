/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.text.RuntimeTextLayout;
import combatant.client.render.engine.text.RuntimeTextLayout.CaretLayout;

import java.util.Arrays;

/** A native single-line visual caret index over an already shaped run. The two edges of
 * each grapheme retain their logical offset and affinity, even when adjacent bidi runs
 * share a coordinate. Coincident edges are one visual position; an arrow selects the
 * edge of the grapheme it crossed. All-zero or invalid geometry uses logical navigation.
 * Built lazily per CaretLayout identity; no glyph shaping or per-edge boxing. */
final class UiVisualCaretNavigation {
    private static final int RIGHT_EDGE = 1, LEADING = 2, NONZERO = 4;
    private final CaretLayout carets;
    private final long[] edges;

    private UiVisualCaretNavigation(CaretLayout carets, long[] edges) {
        this.carets = carets;
        this.edges = edges;
    }

    static UiVisualCaretNavigation build(String text, CaretLayout carets) {
        int[] ends = RuntimeTextLayout.clusterEnds(text);
        long[] edges = new long[ends.length * 2];
        int start = 0, index = 0;
        for (int end : ends) {
            float leading = carets.position(start, true), trailing = carets.position(end, false);
            if (!Float.isFinite(leading) || !Float.isFinite(trailing)) {
                return new UiVisualCaretNavigation(carets, new long[0]);
            }
            boolean reversed = leading > trailing;
            boolean nonzero = leading != trailing;
            edges[index++] = edge(leading, start, true, reversed, nonzero);
            edges[index++] = edge(trailing, end, false, !reversed, nonzero);
            start = end;
        }
        Arrays.sort(edges);
        return new UiVisualCaretNavigation(carets, edges);
    }

    boolean usable() {
        return edges.length != 0 && coordinate(edges[0]) != coordinate(edges[edges.length - 1]);
    }

    /** Float order mapped to signed integer order, with signed zero collapsed. */
    private static int coordinateKey(float x) {
        int bits = Float.floatToIntBits(x == 0 ? 0f : x);
        return bits ^ ((bits >> 31) & 0x7fffffff);
    }

    private static long edge(float x, int offset, boolean leading, boolean right, boolean nonzero) {
        int tag = (offset << 3) | (leading ? LEADING : 0) | (right ? RIGHT_EDGE : 0)
                | (nonzero ? NONZERO : 0);
        return ((long) coordinateKey(x) << 32) | Integer.toUnsignedLong(tag);
    }

    private static int coordinate(long edge) { return (int) (edge >> 32); }
    private static CaretLayout.Hit hit(long edge) {
        int tag = (int) edge;
        return new CaretLayout.Hit(tag >>> 3, (tag & LEADING) != 0);
    }

    private int lowerBound(int coordinate) {
        long key = (long) coordinate << 32;
        int lo = 0, hi = edges.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (edges[mid] < key) lo = mid + 1; else hi = mid;
        }
        return lo;
    }

    private CaretLayout.Hit at(int index, boolean rightEdge) {
        int key = coordinate(edges[index]);
        int first = lowerBound(key), last = lowerBound(key + 1);
        // At a shared bidi boundary, prefer the edge entered from the direction of travel.
        int matching = -1;
        for (int i = first; i < last; i++) {
            if (((edges[i] & RIGHT_EDGE) != 0) != rightEdge) continue;
            if ((edges[i] & NONZERO) != 0) return hit(edges[i]);
            if (matching < 0) matching = i;
        }
        return hit(edges[matching < 0 ? index : matching]);
    }

    CaretLayout.Hit move(int offset, boolean affinity, int direction) {
        if (!usable()) return null;
        float x = carets.position(offset, affinity);
        if (!Float.isFinite(x)) return null;
        int key = coordinateKey(x);
        int index = direction < 0 ? lowerBound(key) - 1 : lowerBound(key + 1);
        if (index < 0 || index >= edges.length) return new CaretLayout.Hit(offset, affinity);
        return at(index, direction > 0);
    }

    CaretLayout.Hit boundary(int direction) {
        if (!usable()) return null;
        return at(direction < 0 ? 0 : edges.length - 1, direction > 0);
    }

    /** Collapse to an endpoint of the selected logical range, with that endpoint's
     * selected-side affinity. Do not step past the selection on the same key press. */
    CaretLayout.Hit collapse(int anchor, int caret, int direction) {
        if (!usable()) return null;
        int start = Math.min(anchor, caret), end = Math.max(anchor, caret);
        float a = carets.position(start, true), b = carets.position(end, false);
        if (!Float.isFinite(a) || !Float.isFinite(b)) return null;
        boolean useStart = direction < 0 ? a <= b : a > b;
        return new CaretLayout.Hit(useStart ? start : end, useStart);
    }
}
