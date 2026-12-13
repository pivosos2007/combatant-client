/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.GpuFormat;

import java.util.IdentityHashMap;
import java.util.Objects;

/** Render-thread accounting of pool-owned physical targets until their retirement callback runs. */
final class FramebufferMemoryLedger<T> {
    enum State {
        ACTIVE, PINNED, REUSABLE, RETIRED
    }

    private static final class Entry {
        final long bytes;
        State state = State.ACTIVE;

        Entry(long bytes) { this.bytes = bytes; }
    }

    private final IdentityHashMap<T, Entry> entries = new IdentityHashMap<>();

    static long estimateBytes(int width, int height, int samples, GpuFormat colorFormat, boolean depth) {
        if (width <= 0 || height <= 0 || samples <= 0) throw new IllegalArgumentException("Invalid attachment extent or samples");
        long pixels = Math.multiplyExact((long) width * height, samples);
        return Math.multiplyExact(pixels, Math.max(1, colorFormat.blockSize()) + (depth ? 4L : 0L));
    }

    void register(T target, long bytes) {
        Objects.requireNonNull(target, "target");
        if (bytes <= 0) throw new IllegalArgumentException("bytes");
        if (entries.containsKey(target)) throw new IllegalStateException("Target already registered");
        entries.put(target, new Entry(bytes));
    }

    long bytes(T target) {
        return require(target).bytes;
    }

    void activate(T target) { move(target, State.REUSABLE, State.ACTIVE); }
    void pin(T target) { move(target, State.ACTIVE, State.PINNED); }
    void releaseBorrow(T target) { move(target, State.ACTIVE, State.REUSABLE); }
    void reclaim(T target) { move(target, State.PINNED, State.REUSABLE); }

    void retire(T target) {
        Entry entry = require(target);
        if (entry.state == State.RETIRED) throw new IllegalStateException("Target already retired");
        entry.state = State.RETIRED;
    }

    void closed(T target) {
        if (require(target).state != State.RETIRED) throw new IllegalStateException("Target not retired");
        entries.remove(target);
    }

    private void move(T target, State from, State to) {
        Entry entry = require(target);
        if (entry.state != from) throw new IllegalStateException("Expected target state " + from + ", got " + entry.state);
        entry.state = to;
    }

    private Entry require(T target) {
        Entry entry = entries.get(target);
        if (entry == null) throw new IllegalStateException("Unknown physical framebuffer");
        return entry;
    }

    /** Snapshot on demand; no GPU synchronization or per-frame traversal is required. */
    FramebufferMemorySnapshot snapshot() {
        int active = 0, pinned = 0, reusable = 0, retired = 0;
        long activeBytes = 0, pinnedBytes = 0, reusableBytes = 0, retiredBytes = 0;
        for (Entry entry : entries.values()) {
            switch (entry.state) {
                case ACTIVE -> { active++; activeBytes += entry.bytes; }
                case PINNED -> { pinned++; pinnedBytes += entry.bytes; }
                case REUSABLE -> { reusable++; reusableBytes += entry.bytes; }
                case RETIRED -> { retired++; retiredBytes += entry.bytes; }
            }
        }
        return new FramebufferMemorySnapshot(new FramebufferMemorySnapshot.Usage(active, activeBytes),
                new FramebufferMemorySnapshot.Usage(pinned, pinnedBytes),
                new FramebufferMemorySnapshot.Usage(reusable, reusableBytes),
                new FramebufferMemorySnapshot.Usage(retired, retiredBytes));
    }
}
