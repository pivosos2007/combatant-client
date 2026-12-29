/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.memory;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.ArrayList;
import java.util.TreeMap;

/** Owner-thread native pages. A range is reusable only after its allocation closes. */
public final class OffHeapPageArena implements AutoCloseable {
    private static final long PAGE_GRANULARITY = 4096;
    private final ArrayList<Page> pages = new ArrayList<>();
    private final Thread owner = Thread.currentThread();
    private long usedBytes;
    private long reservedBytes;
    private boolean closed;

    public static long roundedCapacity(long bytes) {
        if (bytes < 0) throw new IllegalArgumentException("Negative capacity");
        return Math.addExact(bytes, PAGE_GRANULARITY - 1) & -PAGE_GRANULARITY;
    }

    /** The budget limits new page reservation; existing free ranges can still be reused. */
    public Allocation tryAllocate(long bytes, long reservationBudget) {
        requireOwner();
        if (bytes <= 0 || reservationBudget < 0) throw new IllegalArgumentException("Invalid allocation");
        long aligned = Math.addExact(bytes, 7L) & ~7L;
        for (Page page : pages) {
            Allocation allocation = allocate(page, bytes, aligned);
            if (allocation != null) return allocation;
        }
        long available = Math.max(0, reservationBudget - reservedBytes) & -PAGE_GRANULARITY;
        if (aligned > available) return null;
        long capacity = Math.min(roundedCapacity(Math.max(aligned, usedBytes)), available);
        Arena arena = Arena.ofConfined();
        try {
            Page page = new Page(arena, arena.allocate(capacity, 8));
            var allocation = new Allocation(page, 0, aligned, page.memory.asSlice(0, bytes));
            page.free.clear();
            if (capacity > aligned) page.free.put(aligned, capacity - aligned);
            page.freeBytes -= aligned;
            pages.add(page);
            reservedBytes += capacity;
            usedBytes += aligned;
            return allocation;
        } catch (RuntimeException | Error failure) {
            arena.close();
            throw failure;
        }
    }

    private Allocation allocate(Page page, long bytes, long aligned) {
        if (page.freeBytes < aligned) return null;
        for (var range : page.free.entrySet()) {
            long offset = range.getKey();
            long length = range.getValue();
            if (length < aligned) continue;
            var allocation = new Allocation(page, offset, aligned, page.memory.asSlice(offset, bytes));
            page.free.remove(offset);
            if (length > aligned) page.free.put(offset + aligned, length - aligned);
            page.freeBytes -= aligned;
            usedBytes += aligned;
            return allocation;
        }
        return null;
    }

    public long usedBytes() { requireOwner(); return usedBytes; }
    public long reservedBytes() { requireOwner(); return reservedBytes; }

    /** Releases empty pages without moving any outstanding allocation. */
    public void trim(long retainBytes) {
        requireOwner();
        if (retainBytes < 0) throw new IllegalArgumentException("Negative retention");
        for (int i = pages.size() - 1; i >= 0 && reservedBytes > retainBytes; i--) {
            Page page = pages.get(i);
            if (page.freeBytes != page.memory.byteSize()) continue;
            long capacity = page.memory.byteSize();
            page.arena.close();
            reservedBytes -= capacity;
            pages.remove(i);
        }
    }

    private void free(Page page, long offset, long size) {
        var lower = page.free.lowerEntry(offset);
        long start = offset;
        long length = size;
        if (lower != null && lower.getKey() + lower.getValue() == offset) {
            start = lower.getKey();
            length += lower.getValue();
            page.free.remove(start);
        }
        var upper = page.free.ceilingEntry(offset);
        if (upper != null && start + length == upper.getKey()) {
            length += upper.getValue();
            page.free.remove(upper.getKey());
        }
        page.free.put(start, length);
        page.freeBytes += size;
        usedBytes -= size;
    }

    private void requireOwner() {
        if (closed || Thread.currentThread() != owner) throw new IllegalStateException("Native arena owner required");
    }

    @Override public void close() {
        if (closed) return;
        requireOwner();
        if (usedBytes != 0) throw new IllegalStateException("Native allocations still active");
        trim(0);
        closed = true;
    }

    public final class Allocation implements AutoCloseable {
        private final Page page;
        private final long offset, size;
        private final MemorySegment segment;
        private boolean released;

        private Allocation(Page page, long offset, long size, MemorySegment segment) {
            this.page = page;
            this.offset = offset;
            this.size = size;
            this.segment = segment;
        }

        /** The segment must not escape this allocation's lifetime. */
        public MemorySegment segment() {
            requireOwner();
            if (released) throw new IllegalStateException("Native allocation closed");
            return segment;
        }

        public long allocatedBytes() { return size; }

        @Override public void close() {
            if (released) return;
            requireOwner();
            free(page, offset, size);
            released = true;
        }
    }

    private static final class Page {
        final Arena arena;
        final MemorySegment memory;
        final TreeMap<Long, Long> free = new TreeMap<>();
        long freeBytes;

        Page(Arena arena, MemorySegment memory) {
            this.arena = arena;
            this.memory = memory;
            freeBytes = memory.byteSize();
            free.put(0L, freeBytes);
        }
    }
}
