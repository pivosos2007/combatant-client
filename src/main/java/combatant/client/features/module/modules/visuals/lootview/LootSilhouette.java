/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 * Behavioral reference: Kimiko 1.5-privacy LootView, independently implemented.
 */
package combatant.client.features.module.modules.visuals.lootview;

import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;

public final class LootSilhouette {
    public static final int GRID = 28;
    public static final int CELLS = GRID * GRID;
    private static final float SPAN = 0.5f;
    private final Point[] points;

    private LootSilhouette(Point[] points) {
        this.points = points;
    }

    public static LootSilhouette fromMask(BitSet mask, int count) {
        Integer[] cells = mask.stream().filter(i -> i < CELLS).boxed().toArray(Integer[]::new);
        int size = Math.min(Math.max(0, count), cells.length);
        if (size == 0) return new LootSilhouette(new Point[0]);
        Arrays.sort(cells, Comparator.comparingInt(LootSilhouette::scatterOrder));
        Point[] points = new Point[size];
        for (int i = 0; i < size; i++) {
            int cell = cells[i * cells.length / size];
            int x = cell % GRID;
            int y = cell / GRID;
            points[i] = new Point((x + 0.5f - GRID * 0.5f) * SPAN / GRID,
                    (GRID * 0.5f - y - 0.5f) * SPAN / GRID,
                    0.78f + 0.44f * noise(i, 31, 0));
        }
        return new LootSilhouette(points);
    }

    private static int scatterOrder(int cell) {
        return mix(cell * 0x9E3779B9);
    }

    public static float noise(int seed, int index, int cycle) {
        int hash = mix(seed * 0x9E3779B9 ^ index * 0x85EBCA6B ^ cycle * 0xC2B2AE35);
        return (hash >>> 8) * 0x1.0p-24f;
    }

    private static int mix(int value) {
        value ^= value >>> 16;
        value *= 0x7FEB352D;
        value ^= value >>> 15;
        value *= 0x846CA68B;
        return value ^ (value >>> 16);
    }

    public static float pulse(float phase) {
        float t = Math.max(0f, Math.min(1f, Math.min(phase, 1f - phase) / 0.3f));
        t = t * t * (3f - 2f * t);
        return t * t * (3f - 2f * t);
    }

    public static float appearance(float ageTicks) {
        float remaining = 1f - Math.max(0f, Math.min(1f, ageTicks / 12f));
        return 1f - remaining * remaining * remaining;
    }

    public int size() {
        return points.length;
    }

    public Point point(int index) {
        return points[index];
    }

    public record Point(float x, float z, float height) {}
}
