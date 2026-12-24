/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.layout;

import java.util.Arrays;

/** Owner-thread scratch for wrapped flex lines; ranges remain live across recursive assignment. */
final class UiWrapLines {
    private int[] starts = new int[0];
    private int[] counts = new int[0];
    private float[] mains = new float[0];
    private float[] crosses = new float[0];
    private float[] positions = new float[0];
    private float[] free = new float[0];
    private int used;

    int open(int capacity) {
        if (capacity < 0) throw new IllegalArgumentException("Negative flex line capacity");
        int mark = used;
        int end = Math.addExact(mark, capacity);
        if (end > starts.length) {
            int length = (int) Math.min(Integer.MAX_VALUE, Math.max((long) end, Math.max(16L, starts.length * 2L)));
            starts = Arrays.copyOf(starts, length);
            counts = Arrays.copyOf(counts, length);
            mains = Arrays.copyOf(mains, length);
            crosses = Arrays.copyOf(crosses, length);
            positions = Arrays.copyOf(positions, length);
            free = Arrays.copyOf(free, length);
        }
        used = end;
        return mark;
    }

    void line(int slot, int start, int count, float main, float cross) {
        starts[slot] = start;
        counts[slot] = count;
        mains[slot] = main;
        crosses[slot] = cross;
    }

    void cross(int slot, float cross) { crosses[slot] = cross; }
    void position(int slot, float position) { positions[slot] = position; }
    void free(int slot, float remaining) { free[slot] = remaining; }

    int start(int slot) { return starts[slot]; }
    int count(int slot) { return counts[slot]; }
    float main(int slot) { return mains[slot]; }
    float cross(int slot) { return crosses[slot]; }
    float position(int slot) { return positions[slot]; }
    float free(int slot) { return free[slot]; }

    void close(int mark) { used = mark; }
}
