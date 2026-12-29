/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.text;

import java.nio.ByteBuffer;
import java.util.Arrays;

final class GlyphMaskCache {
    private static final int MAX_ENTRIES = 8192;
    private static final int TABLE_CAPACITY = 1 << 14;
    private static final int TABLE_MASK = TABLE_CAPACITY - 1;
    private final int size;
    private final ByteBuffer pixels;
    private final long[] keys = new long[TABLE_CAPACITY];
    private final Entry[] values = new Entry[TABLE_CAPACITY];
    private int count;
    private GlyphAtlasAllocator allocator;
    private boolean full;
    private long frame = Long.MIN_VALUE;
    private long generation;

    GlyphMaskCache(int size, ByteBuffer pixels) {
        this.size = size;
        this.pixels = pixels;
        allocator = new GlyphAtlasAllocator(size, size, 0);
    }

    private static int slotOf(long key) {
        long mixed = key * 0x9E3779B97F4A7C15L;
        return (int) (mixed ^ (mixed >>> 32)) & TABLE_MASK;
    }

    void beginFrame(long currentFrame) {
        // Deferred draws retain UVs until frame submission; never reuse their texels mid-frame.
        if (frame != currentFrame && full) {
            Arrays.fill(values, null);
            count = 0;
            allocator = new GlyphAtlasAllocator(size, size, 0);
            full = false;
            generation++;
            for (int i = 0; i < pixels.capacity(); i++) pixels.put(i, (byte) 0);
        }
        frame = currentFrame;
    }

    long generation() {
        return generation;
    }

    Entry get(GlyphMaskRasterizer rasterizer, int glyphId, int sizeBucket) {
        int rasterSize = sizeBucket * GlyphMaskRasterizer.SUPERSAMPLE;
        long packed = ((long) glyphId << 32) | (rasterSize & 0xffffffffL);
        int slot = slotOf(packed);
        Entry cached = values[slot];
        while (cached != null) {
            if (keys[slot] == packed) return cached;
            slot = (slot + 1) & TABLE_MASK;
            cached = values[slot];
        }
        if (full) return null;
        if (count >= MAX_ENTRIES) {
            full = true;
            return null;
        }
        var key = new GlyphMaskRasterizer.Key(glyphId, rasterSize);
        var mask = rasterizer.rasterize(key);
        GlyphAtlasAllocator.Rect rect = mask.width() == 0 ? null : allocator.place(mask.width(), mask.height());
        if (mask.width() != 0 && rect == null) {
            full = true;
            return null;
        }
        int x = rect == null ? 0 : rect.x(), y = rect == null ? 0 : rect.y();
        // Clear the border as well: recycled GPU pages may contain a previous generation here.
        if (rect != null) {
            for (int row = -1; row <= mask.height(); row++) {
                for (int col = -1; col <= mask.width(); col++) {
                    byte value = row >= 0 && row < mask.height() && col >= 0 && col < mask.width()
                            ? mask.pixels()[row * mask.width() + col] : 0;
                    pixels.put((y + row) * size + x + col, value);
                }
            }
        }
        Entry result = new Entry(x, y, mask.left(), mask.top(), mask.width(), mask.height());
        keys[slot] = packed;
        values[slot] = result;
        count++;
        return result;
    }

    GlyphAtlasAllocator.Region takeDirty() {
        var region = allocator.takeDirty();
        return region == null ? null : new GlyphAtlasAllocator.Region(region.x() - 1, region.y() - 1,
                region.width() + 2, region.height() + 2);
    }

    int size() { return count; }

    record Entry(int x, int y, int left, int top, int width, int height) { }
}
