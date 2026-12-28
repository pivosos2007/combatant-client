/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.visibility;

/**
 * Immutable 16x16x16 occupancy grid of visually opaque full cubes. Local coordinates are
 * row-major by Y, then Z, then X: bit {@code x | z << 4 | y << 8}. Empty sections share a
 * single sentinel with no backing words.
 */
public final class OcclusionSection {
    public static final int SIZE = 16;
    public static final int CELL_COUNT = SIZE * SIZE * SIZE;
    private static final int WORD_COUNT = CELL_COUNT / Long.SIZE;
    public static final OcclusionSection EMPTY = new OcclusionSection(new long[0], new long[0]);
    private static final int BRICK_COUNT = 64;

    private final long[] words;
    private final long[] brickMasks;

    private OcclusionSection(long[] words, long[] brickMasks) {
        this.words = words;
        this.brickMasks = brickMasks;
    }

    /**
     * Takes ownership of a 64-word occupancy bitset. An all-zero or incorrectly sized array
     * becomes {@link #EMPTY}; callers must not mutate the array after this call.
     */
    public static OcclusionSection of(long[] words) {
        if (words == null || words.length != WORD_COUNT) return EMPTY;
        boolean any = false;
        for (long word : words) {
            if (word != 0L) {
                any = true;
                break;
            }
        }
        if (!any) return EMPTY;
        return new OcclusionSection(words, buildBrickMasks(words));
    }

    private static long[] buildBrickMasks(long[] words) {
        long[] bricks = new long[BRICK_COUNT];
        for (int wordIndex = 0; wordIndex < WORD_COUNT; wordIndex++) {
            long word = words[wordIndex];
            while (word != 0L) {
                int bitInWord = Long.numberOfTrailingZeros(word);
                word &= word - 1;
                int bit = (wordIndex << 6) + bitInWord;
                int x = bit & 15;
                int z = (bit >>> 4) & 15;
                int y = (bit >>> 8) & 15;
                int brick = (x >>> 2) | ((z >>> 2) << 2) | ((y >>> 2) << 4);
                int local = (x & 3) | ((z & 3) << 2) | ((y & 3) << 4);
                bricks[brick] |= 1L << local;
            }
        }
        return bricks;
    }

    public static int bitIndex(int x, int y, int z) {
        return x | (z << 4) | (y << 8);
    }

    public boolean isEmpty() {
        return words.length == 0;
    }

    /** Out-of-range local coordinates are never opaque. */
    public boolean isOpaque(int x, int y, int z) {
        if (words.length == 0 || ((x | y | z) & ~15) != 0) return false;
        int bit = bitIndex(x, y, z);
        return (words[bit >>> 6] & (1L << (bit & 63))) != 0;
    }

    /** Number of opaque cells; useful for diagnostics and tests. */
    public int opaqueCount() {
        int count = 0;
        for (long word : words) count += Long.bitCount(word);
        return count;
    }

    /** Returns the 64-bit local occupancy mask of a 4x4x4 brick inside this section. */
    public long brickMask(int brickIndex) {
        if (brickIndex < 0 || brickIndex >= BRICK_COUNT || brickMasks.length == 0) return 0L;
        return brickMasks[brickIndex];
    }

    /** Returns which 4x4x4 bricks are fully occupied as a 64-bit bitset. */
    public long fullBrickMask() {
        long full = 0L;
        for (int i = 0; i < brickMasks.length; i++) {
            if (brickMasks[i] == -1L) full |= 1L << i;
        }
        return full;
    }
}
