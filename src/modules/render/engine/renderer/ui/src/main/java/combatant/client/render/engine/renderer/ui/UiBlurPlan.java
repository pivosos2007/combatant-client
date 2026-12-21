/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.ui.geometry.UiRect;
import java.util.Arrays;

/** Reusable regional demand plan for one immutable captured-scene generation and viewport. */
final class UiBlurPlan {
    static final int MAX_CLUSTERS = 64;
    private static final double MAX_AREA_RATIO = 2.0;
    private final int[] qualities = new int[MAX_CLUSTERS];
    private final int[] offsets = new int[MAX_CLUSTERS];
    private final float[] left = new float[MAX_CLUSTERS];
    private final float[] top = new float[MAX_CLUSTERS];
    private final float[] right = new float[MAX_CLUSTERS];
    private final float[] bottom = new float[MAX_CLUSTERS];
    private final double[] covered = new double[MAX_CLUSTERS];
    private final UiRect[] resolved = new UiRect[MAX_CLUSTERS];
    private int size;

    void clear() {
        Arrays.fill(resolved, 0, size, null);
        size = 0;
    }

    void add(int quality, float offset, UiRect bounds) {
        if (!valid(bounds)) return;
        int offsetBits = Float.floatToIntBits(offset);
        float x = bounds.x(), y = bounds.y();
        float r = x + bounds.width(), b = y + bounds.height();
        double area = area(x, y, r, b);
        int best = -1;
        double bestGrowth = Double.POSITIVE_INFINITY;
        double bestCoverage = 0;
        for (int i = 0; i < size; i++) {
            if (qualities[i] != quality || offsets[i] != offsetBits) continue;
            if (contains(i, x, y, r, b)) return;
            double previousArea = area(left[i], top[i], right[i], bottom[i]);
            double combinedArea = area(Math.min(left[i], x), Math.min(top[i], y),
                    Math.max(right[i], r), Math.max(bottom[i], b));
            double intersection = area(Math.max(left[i], x), Math.max(top[i], y),
                    Math.min(right[i], r), Math.min(bottom[i], b));
            // Subtract the envelope overlap, a conservative lower bound on new covered pixels.
            // Repeated or overlapping consumers must not inflate the expansion budget.
            double coverage = covered[i] + Math.max(0, area - intersection);
            if (combinedArea > coverage * MAX_AREA_RATIO) continue;
            double growth = combinedArea - previousArea;
            if (growth < bestGrowth) {
                best = i;
                bestGrowth = growth;
                bestCoverage = coverage;
            }
        }
        if (best >= 0) {
            left[best] = Math.min(left[best], x);
            top[best] = Math.min(top[best], y);
            right[best] = Math.max(right[best], r);
            bottom[best] = Math.max(bottom[best], b);
            covered[best] = bestCoverage;
            resolved[best] = null;
        } else if (size < MAX_CLUSTERS) {
            int i = size++;
            qualities[i] = quality;
            offsets[i] = offsetBits;
            left[i] = x;
            top[i] = y;
            right[i] = r;
            bottom[i] = b;
            covered[i] = area;
            resolved[i] = bounds;
        }
        // Overflow drops only speculative demand. Each actual consumer still requests its own region.
    }

    UiRect bounds(int quality, float offset, UiRect requested) {
        if (!valid(requested)) return requested;
        int bits = Float.floatToIntBits(offset);
        float x = requested.x(), y = requested.y();
        float r = x + requested.width(), b = y + requested.height();
        int best = -1;
        double bestArea = Double.POSITIVE_INFINITY;
        for (int i = 0; i < size; i++) {
            if (qualities[i] != quality || offsets[i] != bits || !contains(i, x, y, r, b)) continue;
            double candidateArea = area(left[i], top[i], right[i], bottom[i]);
            if (candidateArea < bestArea) {
                best = i;
                bestArea = candidateArea;
            }
        }
        if (best < 0) return requested;
        UiRect region = resolved[best];
        if (region == null) {
            float w = outwardExtent(left[best], right[best]);
            float h = outwardExtent(top[best], bottom[best]);
            region = new UiRect(left[best], top[best], w, h);
            if (!valid(region)) return requested;
            resolved[best] = region;
        }
        return region;
    }

    private boolean contains(int i, float x, float y, float r, float b) {
        return left[i] <= x && top[i] <= y && right[i] >= r && bottom[i] >= b;
    }

    private static float outwardExtent(float start, float end) {
        float extent = end - start;
        return start + extent < end ? Math.nextUp(extent) : extent;
    }

    private static double area(float x, float y, float r, float b) {
        return Math.max(0.0, (double) r - x) * Math.max(0.0, (double) b - y);
    }

    private static boolean valid(UiRect bounds) {
        if (bounds == null) return false;
        float r = bounds.x() + bounds.width(), b = bounds.y() + bounds.height();
        return Float.isFinite(bounds.x()) && Float.isFinite(bounds.y())
                && Float.isFinite(r) && Float.isFinite(b) && r > bounds.x() && b > bounds.y();
    }
}
