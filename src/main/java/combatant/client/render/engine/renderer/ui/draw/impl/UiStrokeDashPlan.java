/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw.impl;

import combatant.client.render.engine.ui.material.UiStroke;

import java.util.Arrays;

/** Render-thread scratch: partitions the already flattened centerline, preserving vertices inside
 * each on interval. The existing path compiler supplies all joins, caps and coverage vertices.
 */
final class UiStrokeDashPlan {
    private double[] points = new double[0];
    private int[] starts = new int[0], counts = new int[0];
    private int pointCount, runCount, activeStart;
    private boolean closedRun;
    private int capacity;

    int runCount() { return runCount; }
    int count(int run) { return counts[run]; }
    boolean closed(int run) { return run == 0 && closedRun; }
    void copyRunTo(int run, double[] target) {
        System.arraycopy(points, starts[run] * 2, target, 0, counts[run] * 2);
    }

    void prepare(double[] source, int count, boolean closed, UiStroke.Dash pattern,
                 int maxPoints, double epsilon) {
        pointCount = runCount = 0;
        activeStart = -1;
        closedRun = false;
        capacity = maxPoints;
        int phaseIndex = 0;
        double phase = pattern.offset();
        while (phaseIndex + 1 < pattern.size() && phase >= pattern.length(phaseIndex)) {
            phase -= pattern.length(phaseIndex++);
        }
        double remaining = pattern.length(phaseIndex) - phase;
        boolean atStart = (phaseIndex & 1) == 0;
        boolean endsOn = false;
        int segments = closed ? count : count - 1;
        // Bound both emitted vertices and transition work; tiny off intervals cannot spin indefinitely.
        int cuts = 0;
        try {
            for (int segment = 0; segment < segments; segment++) {
                int next = (segment + 1) % count;
                double ax = source[segment * 2], ay = source[segment * 2 + 1];
                double bx = source[next * 2], by = source[next * 2 + 1];
                double length = Math.hypot(bx - ax, by - ay);
                if (!(length > epsilon) || !Double.isFinite(length)) throw invalid();
                double pos = 0;
                while (pos < length) {
                    boolean on = (phaseIndex & 1) == 0;
                    double available = length - pos;
                    boolean boundary = remaining <= available;
                    double end = boundary ? pos + remaining : length;
                    if (end > length) end = length;
                    if (!(end > pos)) throw invalid();
                    if (on) {
                        if (activeStart < 0) {
                            activeStart = pointCount;
                            append(ax + (bx - ax) * (pos / length), ay + (by - ay) * (pos / length), epsilon);
                        }
                        append(end == length ? bx : ax + (bx - ax) * (end / length),
                                end == length ? by : ay + (by - ay) * (end / length), epsilon);
                    }
                    endsOn = on;
                    if (boundary) {
                        if (++cuts > maxPoints * 2L) throw invalid();
                        if (on) finishRun();
                        phaseIndex = (phaseIndex + 1) % pattern.size();
                        remaining = pattern.length(phaseIndex);
                    } else {
                        remaining -= end - pos;
                    }
                    pos = end;
                }
            }
            if (activeStart >= 0) finishRun();
            if (closed && atStart && endsOn && runCount > 0) joinSeam();
        } catch (RuntimeException failure) {
            pointCount = runCount = 0;
            activeStart = -1;
            closedRun = false;
            throw failure;
        }
    }

    private void append(double x, double y, double epsilon) {
        if (!Float.isFinite((float) x) || !Float.isFinite((float) y) || pointCount >= capacity) throw invalid();
        if (pointCount > activeStart) {
            double px = points[(pointCount - 1) * 2], py = points[(pointCount - 1) * 2 + 1];
            if (Math.hypot(x - px, y - py) <= epsilon
                    || (float) x == (float) px && (float) y == (float) py) throw invalid();
        }
        ensurePoints(pointCount + 1);
        points[pointCount * 2] = x;
        points[pointCount * 2 + 1] = y;
        pointCount++;
    }

    private void finishRun() {
        int n = pointCount - activeStart;
        if (n < 2) throw invalid();
        if (runCount == starts.length) {
            starts = Arrays.copyOf(starts, Math.max(8, starts.length * 2));
            counts = Arrays.copyOf(counts, starts.length);
        }
        starts[runCount] = activeStart;
        counts[runCount++] = n;
        activeStart = -1;
    }

    private void joinSeam() {
        // A visible interval crossing the closing vertex is one continuous run, not two caps.
        if (runCount == 1) {
            if (--counts[0] < 3) throw invalid();
            closedRun = true;
            return;
        }
        int last = runCount - 1;
        int lastCount = counts[last], firstCount = counts[0];
        int merged = lastCount + firstCount - 1;
        if (merged > capacity) throw invalid();
        int start = pointCount;
        ensurePoints(start + merged);
        System.arraycopy(points, starts[last] * 2, points, start * 2, lastCount * 2);
        System.arraycopy(points, (starts[0] + 1) * 2, points, (start + lastCount) * 2, (firstCount - 1) * 2);
        starts[0] = start;
        counts[0] = merged;
        runCount--;
    }

    private void ensurePoints(int count) {
        int words = count * 2;
        if (points.length < words) points = Arrays.copyOf(points, Math.max(words, Math.max(16, points.length * 2)));
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Dash subdivision is degenerate or exceeds the shared path compiler capacity");
    }
}
