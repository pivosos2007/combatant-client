/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.memory;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.ArrayList;

/** Owner-thread bump allocator. Reset is legal only after all borrowed slices are retired. */
public final class NativePageArena implements AutoCloseable {
    private static final long PAGE_GRANULARITY = 4096;
    private final ArrayList<Page> pages = new ArrayList<>();
    private final Thread owner = Thread.currentThread();
    private long usedBytes;
    private long reservedBytes;
    private int pageIndex;
    private boolean closed;

    public static long roundedCapacity(long bytes) {
        if (bytes < 0) throw new IllegalArgumentException("Negative capacity");
        return Math.addExact(bytes, PAGE_GRANULARITY - 1) & -PAGE_GRANULARITY;
    }

    /** Returns null if the requested slice would exceed the caller's reservation budget. */
    public MemorySegment tryAllocate(long bytes, long reservationBudget) {
        requireOwner();
        if (bytes < 0 || reservationBudget < reservedBytes) throw new IllegalArgumentException("Invalid allocation budget");
        if (bytes == 0) return MemorySegment.NULL;
        long aligned = Math.addExact(bytes, 7L) & ~7L;
        // Do not advance the committed cursor on failed admission: a later smaller run may still fit.
        int candidate = pageIndex;
        while (candidate < pages.size()) {
            Page page = pages.get(candidate);
            if (aligned <= page.memory.byteSize() - page.used) {
                MemorySegment slice = page.memory.asSlice(page.used, bytes);
                pageIndex = candidate;
                page.used += aligned;
                usedBytes += aligned;
                return slice;
            }
            candidate++;
        }
        long available = (reservationBudget - reservedBytes) & -PAGE_GRANULARITY;
        if (aligned > available) return null;
        long capacity = Math.min(roundedCapacity(Math.max(aligned, usedBytes)), available);
        Arena arena = Arena.ofConfined();
        try {
            Page page = new Page(arena, arena.allocate(capacity, 8));
            pages.add(page);
            pageIndex = pages.size() - 1;
            reservedBytes += capacity;
            page.used = aligned;
            usedBytes += aligned;
            return page.memory.asSlice(0, bytes);
        } catch (RuntimeException | Error failure) {
            arena.close();
            throw failure;
        }
    }

    public long usedBytes() { requireOwner(); return usedBytes; }
    public long reservedBytes() { requireOwner(); return reservedBytes; }

    public long usedPageBytes() {
        requireOwner();
        if (usedBytes == 0) return 0;
        long bytes = 0;
        for (int i = 0; i <= pageIndex; i++) bytes += pages.get(i).memory.byteSize();
        return bytes;
    }

    public void reset(long retainBytes) {
        requireOwner();
        if (retainBytes < 0) throw new IllegalArgumentException("Negative retention");
        // Retain only pages that fit the recently observed working set. A one-frame spike cannot pin all pages.
        retainBytes = roundedCapacity(retainBytes);
        long retained = 0;
        for (var it = pages.iterator(); it.hasNext();) {
            Page page = it.next();
            long capacity = page.memory.byteSize();
            if (capacity > retainBytes - retained) {
                page.arena.close();
                reservedBytes -= capacity;
                it.remove();
            } else {
                retained += capacity;
                page.used = 0;
            }
        }
        usedBytes = 0;
        pageIndex = 0;
    }

    private void requireOwner() {
        if (closed || Thread.currentThread() != owner) throw new IllegalStateException("Native arena owner required");
    }

    @Override public void close() {
        if (closed) return;
        requireOwner();
        for (Page page : pages) page.arena.close();
        pages.clear();
        usedBytes = reservedBytes = 0;
        closed = true;
    }

    private static final class Page {
        final Arena arena;
        final MemorySegment memory;
        long used;
        Page(Arena arena, MemorySegment memory) { this.arena = arena; this.memory = memory; }
    }
}
