/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.visibility;

/**
 * Shared geometry of a conservative hierarchy over a screen-sized depth buffer.
 *
 * <p>Depth samples use texture/UV orientation: column 0 is NDC x = -1, row 0 is NDC y = -1,
 * and sample {@code (x, y)} covers the unit pixel footprint starting at that corner. Level 0
 * stores one far-depth value for every 2x2 block of source pixels; each following level halves
 * dimensions with floor division while folding the final source texel into the final tile so
 * no pixel is ever dropped. The same mapping is used by the CPU reference pyramid and the
 * GL/VK compute pyramid.</p>
 */
public final class HiZLayout {
    private final int sourceWidth;
    private final int sourceHeight;
    private final int baseWidth;
    private final int baseHeight;
    private final int levels;

    public HiZLayout(int sourceWidth, int sourceHeight) {
        if (sourceWidth < 1 || sourceHeight < 1) {
            throw new IllegalArgumentException("Hi-Z source dimensions must be positive");
        }
        this.sourceWidth = sourceWidth;
        this.sourceHeight = sourceHeight;
        this.baseWidth = (sourceWidth + 1) >>> 1;
        this.baseHeight = (sourceHeight + 1) >>> 1;
        this.levels = 32 - Integer.numberOfLeadingZeros(Math.max(baseWidth, baseHeight));
    }

    public int sourceWidth() { return sourceWidth; }
    public int sourceHeight() { return sourceHeight; }
    public int baseWidth() { return baseWidth; }
    public int baseHeight() { return baseHeight; }
    public int levels() { return levels; }

    public int width(int level) {
        checkLevel(level);
        return Math.max(1, baseWidth >>> level);
    }

    public int height(int level) {
        checkLevel(level);
        return Math.max(1, baseHeight >>> level);
    }

    /** Maps a source pixel column to the level-0 tile that owns its first 2x2 block. */
    public int baseTileX(int sourcePixelX) {
        int pixel = clamp(sourcePixelX, 0, sourceWidth - 1);
        return Math.min(pixel >>> 1, baseWidth - 1);
    }

    /** Maps a source pixel row to the level-0 tile that owns its first 2x2 block. */
    public int baseTileY(int sourcePixelY) {
        int pixel = clamp(sourcePixelY, 0, sourceHeight - 1);
        return Math.min(pixel >>> 1, baseHeight - 1);
    }

    public int tileX(int level, int sourcePixelX) {
        return foldTile(level, baseTileX(sourcePixelX), baseWidth);
    }

    public int tileY(int level, int sourcePixelY) {
        return foldTile(level, baseTileY(sourcePixelY), baseHeight);
    }

    private int foldTile(int level, int baseTile, int baseDimension) {
        checkLevel(level);
        int tile = baseTile;
        for (int current = 1; current <= level; current++) {
            tile = Math.min(tile >>> 1, Math.max(1, baseDimension >>> current) - 1);
        }
        return tile;
    }

    private void checkLevel(int level) {
        if (level < 0 || level >= levels) {
            throw new IndexOutOfBoundsException("Hi-Z level " + level + " outside [0, " + levels + ")");
        }
    }

    private static int clamp(int value, int min, int max) {
        return value < min ? min : Math.min(value, max);
    }
}
