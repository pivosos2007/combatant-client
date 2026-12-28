/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.visibility;

/**
 * Immutable CPU reference pyramid over depth samples. Each tile stores the farthest occluder
 * depth in its footprint: the minimum for reversed-Z (near = 1, far = 0), the maximum for
 * forward-Z (near = 0, far = 1). Clear, non-finite and out-of-range samples become far depth,
 * so any hole pulls the parent tile toward fail-open visibility.
 */
public final class HiZDepthPyramid {
    public enum Convention {
        REVERSED_Z,
        FORWARD_Z;

        public float farDepth() {
            return this == REVERSED_Z ? 0.0f : 1.0f;
        }

        public float nearDepth() {
            return this == REVERSED_Z ? 1.0f : 0.0f;
        }

        public boolean farther(float candidate, float reference) {
            return this == REVERSED_Z ? candidate < reference : candidate > reference;
        }

        float combine(float far, float depth) {
            return this == REVERSED_Z ? Math.min(far, depth) : Math.max(far, depth);
        }
    }

    private final HiZLayout layout;
    private final Convention convention;
    private final float[][] levels;

    private HiZDepthPyramid(HiZLayout layout, Convention convention, float[][] levels) {
        this.layout = layout;
        this.convention = convention;
        this.levels = levels;
    }

    /**
     * Builds a pyramid immediately from the supplied row-major depth samples. The input array
     * is not retained, so callers may reuse it after this method returns.
     */
    public static HiZDepthPyramid build(int width, int height, float[] depth, Convention convention) {
        if (convention == null) throw new IllegalArgumentException("depth convention is required");
        if (depth == null) throw new IllegalArgumentException("depth samples are required");
        long expected = (long) width * height;
        if (width < 1 || height < 1 || depth.length != expected) {
            throw new IllegalArgumentException("depth length " + depth.length
                    + " does not match " + width + "x" + height);
        }
        HiZLayout layout = new HiZLayout(width, height);
        float[][] levels = new float[layout.levels()][];
        levels[0] = buildBase(width, height, depth, layout, convention);
        for (int level = 1; level < layout.levels(); level++) {
            levels[level] = reduce(levels[level - 1], layout.width(level - 1), layout.height(level - 1),
                    layout.width(level), layout.height(level), convention);
        }
        return new HiZDepthPyramid(layout, convention, levels);
    }

    private static float[] buildBase(int width, int height, float[] depth,
                                     HiZLayout layout, Convention convention) {
        int baseWidth = layout.width(0);
        int baseHeight = layout.height(0);
        float[] result = new float[baseWidth * baseHeight];
        for (int ty = 0; ty < baseHeight; ty++) {
            int y0 = ty * 2;
            int y1 = Math.min(height - 1, y0 + 1);
            for (int tx = 0; tx < baseWidth; tx++) {
                int x0 = tx * 2;
                int x1 = Math.min(width - 1, x0 + 1);
                float far = convention.nearDepth();
                for (int y = y0; y <= y1; y++) {
                    for (int x = x0; x <= x1; x++) {
                        far = convention.combine(far, sanitize(depth[y * width + x], convention));
                    }
                }
                result[ty * baseWidth + tx] = far;
            }
        }
        return result;
    }

    private static float[] reduce(float[] source, int sourceWidth, int sourceHeight,
                                  int width, int height, Convention convention) {
        float[] result = new float[width * height];
        for (int ty = 0; ty < height; ty++) {
            int y0 = ty * 2;
            int y1 = ty == height - 1 ? sourceHeight - 1 : Math.min(sourceHeight - 1, y0 + 1);
            for (int tx = 0; tx < width; tx++) {
                int x0 = tx * 2;
                int x1 = tx == width - 1 ? sourceWidth - 1 : Math.min(sourceWidth - 1, x0 + 1);
                float far = convention.nearDepth();
                for (int y = y0; y <= y1; y++) {
                    for (int x = x0; x <= x1; x++) {
                        far = convention.combine(far, source[y * sourceWidth + x]);
                    }
                }
                result[ty * width + tx] = far;
            }
        }
        return result;
    }

    private static float sanitize(float depth, Convention convention) {
        return Float.isFinite(depth) && depth >= 0.0f && depth <= 1.0f
                ? depth : convention.farDepth();
    }

    public HiZLayout layout() { return layout; }
    public Convention convention() { return convention; }

    public float depth(int level, int tileX, int tileY) {
        int width = layout.width(level);
        int height = layout.height(level);
        if (tileX < 0 || tileX >= width || tileY < 0 || tileY >= height) {
            throw new IndexOutOfBoundsException("Hi-Z tile " + tileX + "," + tileY
                    + " outside level " + level + " " + width + "x" + height);
        }
        return levels[level][tileY * width + tileX];
    }

    /** Conservative far depth over an inclusive tile rectangle at the supplied level. */
    public float farDepth(int level, int minTileX, int minTileY, int maxTileX, int maxTileY) {
        int width = layout.width(level);
        int height = layout.height(level);
        int x0 = Math.max(0, Math.min(minTileX, maxTileX));
        int x1 = Math.min(width - 1, Math.max(minTileX, maxTileX));
        int y0 = Math.max(0, Math.min(minTileY, maxTileY));
        int y1 = Math.min(height - 1, Math.max(minTileY, maxTileY));
        if (x0 > x1 || y0 > y1) return convention.farDepth();
        float[] levelData = levels[level];
        float far = convention.nearDepth();
        for (int y = y0; y <= y1; y++) {
            int row = y * width;
            for (int x = x0; x <= x1; x++) {
                far = convention.combine(far, levelData[row + x]);
            }
        }
        return far;
    }
}
