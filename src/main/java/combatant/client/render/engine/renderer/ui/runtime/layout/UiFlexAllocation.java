/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.layout;

import java.util.Arrays;

/** Owner-thread scratch for nested linear layouts. Each open range survives recursive assignment. */
final class UiFlexAllocation {
    private float[] sizes = new float[0];
    private float[] crossSizes = new float[0];
    private double[] weights = new double[0];
    private double[] capacities = new double[0];
    private double[] thresholds = new double[0];
    private int[] order = new int[0];
    private double[] suffixWeights = new double[0];
    private int used;

    int open(int count) {
        int mark = used;
        int end = Math.addExact(mark, count);
        if (end > sizes.length) {
            int length = (int) Math.min(Integer.MAX_VALUE, Math.max((long) end, Math.max(16L, sizes.length * 2L)));
            sizes = Arrays.copyOf(sizes, length);
            crossSizes = Arrays.copyOf(crossSizes, length);
            weights = Arrays.copyOf(weights, length);
            capacities = Arrays.copyOf(capacities, length);
            thresholds = Arrays.copyOf(thresholds, length);
            order = Arrays.copyOf(order, length);
            suffixWeights = Arrays.copyOf(suffixWeights, length);
        }
        used = end;
        return mark;
    }

    void close(int mark) { used = mark; }
    float size(int slot) { return sizes[slot]; }

    void prepare(int slot, float basis, float cross) {
        sizes[slot] = basis;
        crossSizes[slot] = cross;
    }

    float crossSize(int slot) { return crossSizes[slot]; }

    void set(int slot, float basis, double weight, double capacity) {
        if (!Float.isFinite(basis) || basis < 0.0f || !Double.isFinite(weight) || weight < 0.0
                || !Double.isFinite(capacity) || capacity < 0.0) {
            throw new IllegalArgumentException("Invalid flex basis, factor or bound");
        }
        sizes[slot] = basis;
        weights[slot] = capacity > 0.0 ? weight : 0.0;
        capacities[slot] = capacity;
    }

    /** Distributes signed space subject to each slot's capacity; returns positive space left for justify. */
    float solve(int mark, int count, double delta) {
        if (!Double.isFinite(delta)) throw new IllegalArgumentException("Non-finite flex space");
        if (delta == 0.0) return 0.0f;
        int end = mark + count;
        int active = 0;
        double totalWeight = 0.0;
        double firstThreshold = Double.POSITIVE_INFINITY;
        for (int i = mark; i < end; i++) {
            double weight = weights[i];
            if (weight == 0.0) continue;
            double threshold = capacities[i] / weight;
            thresholds[i] = threshold;
            firstThreshold = Math.min(firstThreshold, threshold);
            order[mark + active++] = i;
            totalWeight += weight;
        }
        if (active == 0) return remaining(delta);
        double amount = Math.abs(delta);
        double level = amount / totalWeight;
        if (level > firstThreshold) {
            // Sort only when saturation occurs. Suffix sums avoid losing small surviving
            // weights by subtracting a much larger frozen weight from the total.
            sort(mark, active);
            double suffix = 0.0;
            for (int i = mark + active - 1; i >= mark; i--) {
                suffix += weights[order[i]];
                suffixWeights[i] = suffix;
            }
            level = Double.POSITIVE_INFINITY;
            for (int i = mark; i < mark + active; i++) {
                int slot = order[i];
                double candidate = amount / suffixWeights[i];
                if (candidate <= thresholds[slot]) {
                    level = candidate;
                    break;
                }
                amount = Math.max(0.0, amount - capacities[slot]);
            }
        }
        double left = delta;
        for (int i = mark; i < end; i++) {
            if (weights[i] == 0.0) continue;
            float before = sizes[i];
            double change = Math.min(capacities[i], level * weights[i]);
            sizes[i] = (float) Math.max(0.0, before + Math.copySign(change, delta));
            left -= (double) sizes[i] - before;
        }
        return remaining(left);
    }

    private static float remaining(double delta) {
        return (float) Math.min(Float.MAX_VALUE, Math.max(0.0, delta));
    }

    // In-place primitive heap sort; a chain of successive freezes cannot turn into quadratic scans.
    private void sort(int mark, int count) {
        for (int i = count / 2 - 1; i >= 0; i--) sift(mark, i, count);
        for (int end = count - 1; end > 0; end--) {
            int slot = order[mark];
            order[mark] = order[mark + end];
            order[mark + end] = slot;
            sift(mark, 0, end);
        }
    }

    private void sift(int mark, int root, int end) {
        int slot = order[mark + root];
        while (root < end / 2) {
            int child = root * 2 + 1;
            if (child + 1 < end && thresholds[order[mark + child]] < thresholds[order[mark + child + 1]]) child++;
            if (thresholds[slot] >= thresholds[order[mark + child]]) break;
            order[mark + root] = order[mark + child];
            root = child;
        }
        order[mark + root] = slot;
    }
}
