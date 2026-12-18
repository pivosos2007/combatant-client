/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.text;

/**
 * Owner-local shelf allocator for lazy glyph rasters, with coordinates in atlas texels.
 * Allocations are append-only and never relocate earlier glyphs; exhaustion requires a caller
 * fallback rather than recycling individual rectangles. The allocator neither writes pixels
 * nor owns the texture. Callers must serialize placement and dirty-region consumption.
 */
final class GlyphAtlasAllocator {
    private final int width;
    private final int height;
    private int x = 1;
    private int y;
    private int rowHeight;
    private int dirtyLeft = Integer.MAX_VALUE;
    private int dirtyTop = Integer.MAX_VALUE;
    private int dirtyRight;
    private int dirtyBottom;

    /**
     * @param width atlas width in texels
     * @param height atlas height in texels
     * @param firstRow start of the reserved dynamic region; placement starts one texel below it
     * @throws IllegalArgumentException if either extent is below four or the row is outside the atlas
     */
    GlyphAtlasAllocator(int width, int height, int firstRow) {
        if (width < 4 || height < 4 || firstRow < 0 || firstRow >= height)
            throw new IllegalArgumentException("Invalid glyph atlas dimensions");
        this.width = width;
        this.height = height;
        this.y = firstRow + 1;
    }

    /**
     * Reserves a positive raster extent, leaving two texels between adjacent reservations.
     * Successful placement extends the dirty bounding rectangle immediately, before pixel writes.
     * A rejected placement leaves the cursor and dirty bounds unchanged. Extent arithmetic assumes
     * normal bounded atlas dimensions and raster sizes; it is not an arbitrary-int overflow guard.
     * @return the reserved raster origin, or null when the dimensions do not fit
     */
    Rect place(int glyphWidth, int glyphHeight) {
        if (glyphWidth <= 0 || glyphHeight <= 0 || glyphWidth + 2 > width || glyphHeight + 2 > height)
            return null;
        int nextX = x;
        int nextY = y;
        int nextRowHeight = rowHeight;
        if (nextX + glyphWidth + 2 > width) {
            nextX = 1;
            nextY += nextRowHeight + 2;
            nextRowHeight = 0;
        }
        if (nextY + glyphHeight + 2 > height) return null;
        x = nextX + glyphWidth + 2;
        y = nextY;
        rowHeight = Math.max(nextRowHeight, glyphHeight);
        dirtyLeft = Math.min(dirtyLeft, nextX);
        dirtyTop = Math.min(dirtyTop, nextY);
        dirtyRight = Math.max(dirtyRight, nextX + glyphWidth);
        dirtyBottom = Math.max(dirtyBottom, nextY + glyphHeight);
        return new Rect(nextX, nextY);
    }

    /**
     * Consumes the union bounding rectangle of reservations since the last call, excluding
     * padding outside that union. Returns null when no reservation is pending. Consumption
     * resets the tracking immediately, independently of whether a subsequent upload succeeds.
     */
    Region takeDirty() {
        if (dirtyLeft == Integer.MAX_VALUE) return null;
        Region result = new Region(dirtyLeft, dirtyTop,
                dirtyRight - dirtyLeft, dirtyBottom - dirtyTop);
        dirtyLeft = dirtyTop = Integer.MAX_VALUE;
        dirtyRight = dirtyBottom = 0;
        return result;
    }

    record Rect(int x, int y) { }
    record Region(int x, int y, int width, int height) { }
}
