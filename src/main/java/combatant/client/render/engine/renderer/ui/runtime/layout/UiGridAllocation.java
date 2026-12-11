/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.layout;

import combatant.client.render.engine.renderer.ui.runtime.style.UiGridTrack;

import java.util.Arrays;

/** Owner-thread track arena. A parent range remains valid during recursive child layout. */
final class UiGridAllocation {
    private float[] sizes = new float[0];
    private float[] starts = new float[0];
    private double[] weights = new double[0];
    private double[] prefixWeights = new double[0];
    private int[] order = new int[0];
    private int used;

    int open(int count) {
        int mark = used;
        int end = Math.addExact(mark, count);
        if (end > sizes.length) {
            int capacity = (int) Math.min(Integer.MAX_VALUE, Math.max((long) end, Math.max(16L, sizes.length * 2L)));
            sizes = Arrays.copyOf(sizes, capacity);
            starts = Arrays.copyOf(starts, capacity);
            weights = Arrays.copyOf(weights, capacity);
            prefixWeights = Arrays.copyOf(prefixWeights, capacity);
            order = Arrays.copyOf(order, capacity);
        }
        Arrays.fill(sizes, mark, end, 0.0f);
        used = end;
        return mark;
    }

    void close(int mark) { used = mark; }
    float size(int slot) { return sizes[slot]; }
    float start(int slot) { return starts[slot]; }
    void contribute(int slot, float value) {
        if (!Float.isFinite(value)) throw new IllegalArgumentException("Non-finite grid contribution");
        sizes[slot] = Math.max(sizes[slot], value);
    }

    void prepare(int slot, UiGridTrack track, boolean fractions, boolean intrinsicFloor) {
        float natural = Math.max(track.min(), Math.min(track.max(), sizes[slot]));
        double weight = fractions ? track.fraction() : 0.0;
        sizes[slot] = weight > 0.0 && !intrinsicFloor ? track.min() : natural;
        weights[slot] = weight;
    }

    /** Solves max(floor, fraction * unit), with non-fractional tracks reserved first. */
    float solve(int mark, int count, float viewport, float gap, boolean definite) {
        if (!Float.isFinite(gap) || gap < 0.0f) throw new IllegalArgumentException("Invalid grid gap");
        double occupied = (double) gap * Math.max(0, count - 1);
        double budget = viewport - occupied;
        double totalWeight = 0.0;
        double maxThreshold = 0.0;
        int active = 0;
        for (int i = mark; i < mark + count; i++) {
            occupied += sizes[i];
            if (weights[i] == 0.0) budget -= sizes[i];
            else {
                order[mark + active++] = i;
                totalWeight += weights[i];
                maxThreshold = Math.max(maxThreshold, threshold(i));
            }
        }
        if (definite && active != 0 && viewport > occupied) {
            double unit = budget / totalWeight;
            if (unit < maxThreshold) {
                // Freeze the largest floor/weight thresholds first. Prefix sums keep small
                // remaining weights from disappearing when a large weight is removed.
                sort(mark, active);
                double prefix = 0.0;
                for (int i = mark; i < mark + active; i++) {
                    prefix += weights[order[i]];
                    prefixWeights[i] = prefix;
                }
                for (int i = mark + active - 1; i >= mark; i--) {
                    unit = budget / prefixWeights[i];
                    if (unit >= threshold(order[i])) break;
                    budget -= sizes[order[i]];
                }
            }
            for (int i = mark; i < mark + count; i++) {
                if (weights[i] != 0.0) sizes[i] = (float) Math.max(sizes[i], weights[i] * unit);
            }
        }
        double cursor = 0.0;
        for (int i = mark; i < mark + count; i++) {
            starts[i] = finite(cursor);
            cursor += sizes[i];
            if (i + 1 < mark + count) cursor += gap;
        }
        return finite(cursor);
    }

    private static float finite(double value) {
        if (!(value >= 0.0) || value > Float.MAX_VALUE) throw new IllegalArgumentException("Non-finite grid extent");
        return (float) value;
    }

    private double threshold(int i) { return sizes[i] / weights[i]; }

    private void sort(int mark, int count) {
        for (int i = count / 2 - 1; i >= 0; i--) sift(mark, i, count);
        for (int end = count - 1; end > 0; end--) {
            int swap = order[mark]; order[mark] = order[mark + end]; order[mark + end] = swap;
            sift(mark, 0, end);
        }
    }

    private void sift(int mark, int root, int end) {
        int slot = order[mark + root];
        while (root < end / 2) {
            int child = root * 2 + 1;
            if (child + 1 < end && threshold(order[mark + child]) < threshold(order[mark + child + 1])) child++;
            if (threshold(slot) >= threshold(order[mark + child])) break;
            order[mark + root] = order[mark + child];
            root = child;
        }
        order[mark + root] = slot;
    }
}
