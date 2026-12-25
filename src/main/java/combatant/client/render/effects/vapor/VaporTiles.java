/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.vapor;

import java.util.Arrays;

public final class VaporTiles {
    public static final int COLUMNS = 16;
    public static final int ROWS = 9;
    public static final int WORDS = 8;
    public static final int CAPACITY = WORDS * 16;
    private final int[] masks = new int[COLUMNS * ROWS * WORDS];

    public void clear() { Arrays.fill(masks, 0); }

    /**
     * Marks all tiles intersecting a conservative rectangle in normalized texture coordinates.
     * Returns false for invalid input or a rectangle entirely outside the viewport.
     */
    public boolean add(int index, float u, float v, float extentU, float extentV) {
        if (index < 0 || index >= CAPACITY || !Float.isFinite(u) || !Float.isFinite(v)
                || !Float.isFinite(extentU) || !Float.isFinite(extentV) || extentU <= 0 || extentV <= 0) return false;
        if (u + extentU < 0 || v + extentV < 0 || u - extentU > 1 || v - extentV > 1) return false;
        int minX = tile(u - extentU, COLUMNS), maxX = tile(u + extentU, COLUMNS);
        int minY = tile(v - extentV, ROWS), maxY = tile(v + extentV, ROWS);
        int word = index / 16, bit = 1 << (index % 16);
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) masks[(y * COLUMNS + x) * WORDS + word] |= bit;
        }
        return true;
    }

    public int word(int tile, int word) { return masks[tile * WORDS + word]; }

    private static int tile(float uv, int count) { return Math.max(0, Math.min(count - 1, (int) Math.floor(uv * count))); }
}
