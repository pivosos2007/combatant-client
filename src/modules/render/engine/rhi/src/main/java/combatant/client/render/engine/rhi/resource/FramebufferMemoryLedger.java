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

/**
 * Render-thread bookkeeping of estimated attachment payload by physical target identity.
 * Each registered target occupies exactly one state until its retirement callback removes it.
 * This ledger neither owns GPU objects nor checks submission completion; the pool establishes
 * the ordering required for each state transition.
 *
 * @param <T> physical target type, compared by object identity
 */
final class FramebufferMemoryLedger<T> {
    /**
     * Accounting states: active ownership, deferred reuse pending a fence, reusable cache, and queued retirement.
     */
    enum State {
        ACTIVE, PINNED, REUSABLE, RETIRED
    }

    private static final class Entry {
        final long bytes;
        State state = State.ACTIVE;

        Entry(long bytes) { this.bytes = bytes; }
    }

    private final IdentityHashMap<T, Entry> entries = new IdentityHashMap<>();

    /**
     * Estimates color payload plus four bytes of depth per sample when requested.
     * The formula uses the format block size per pixel; callers must use applicable attachment formats.
     * It does not include driver overhead, extra attachments or separately allocated resolve images.
     *
     * @param width width in pixels
     * @param height height in pixels
     * @param samples actual sample multiplicity
     * @param colorFormat non-null color attachment format
     * @param depth whether to include a four-byte depth value per sample
     * @return estimated payload in bytes
     * @throws IllegalArgumentException if extent or samples are nonpositive
     * @throws ArithmeticException if the multiplication exceeds the long range
     */
    static long estimateBytes(int width, int height, int samples, GpuFormat colorFormat, boolean depth) {
        if (width <= 0 || height <= 0 || samples <= 0) throw new IllegalArgumentException("Invalid attachment extent or samples");
        long pixels = Math.multiplyExact((long) width * height, samples);
        return Math.multiplyExact(pixels, Math.max(1, colorFormat.blockSize()) + (depth ? 4L : 0L));
    }

    /**
     * Registers a new target in ACTIVE state with a positive payload estimate.
     *
     * @param target non-null physical identity
     * @param bytes estimated attachment payload in bytes
     * @throws IllegalArgumentException if bytes is nonpositive
     * @throws IllegalStateException if the identity is already registered
     */
    void register(T target, long bytes) {
        Objects.requireNonNull(target, "target");
        if (bytes <= 0) throw new IllegalArgumentException("bytes");
        if (entries.containsKey(target)) throw new IllegalStateException("Target already registered");
        entries.put(target, new Entry(bytes));
    }

    /**
     * Returns the registered estimated payload in bytes, irrespective of state.
     *
     * @param target physical identity
     * @return payload estimate
     * @throws IllegalStateException if the identity is not registered
     */
    long bytes(T target) {
        return require(target).bytes;
    }

    /**
     * Moves a reusable target to ACTIVE; rejects an unknown target or a different starting state.
     */
    void activate(T target) { move(target, State.REUSABLE, State.ACTIVE); }
    /**
     * Moves an active target to PINNED pending fence-controlled reuse; does not create or poll a fence.
     */
    void pin(T target) { move(target, State.ACTIVE, State.PINNED); }
    /**
     * Moves an active ordinary temporary borrow directly to REUSABLE without fence validation.
     */
    void releaseBorrow(T target) { move(target, State.ACTIVE, State.REUSABLE); }
    /**
     * Moves a pinned target to REUSABLE; the caller must already have established completion.
     */
    void reclaim(T target) { move(target, State.PINNED, State.REUSABLE); }

    /**
     * Moves a registered non-retired target to RETIRED, retaining its payload until the callback.
     *
     * @param target physical identity
     * @throws IllegalStateException if the identity is unknown or already retired
     */
    void retire(T target) {
        Entry entry = require(target);
        if (entry.state == State.RETIRED) throw new IllegalStateException("Target already retired");
        entry.state = State.RETIRED;
    }

    /**
     * Removes the bookkeeping entry after its retirement callback. Does not destroy or check the GPU object.
     *
     * @param target physical identity
     * @throws IllegalStateException if the identity is unknown or not retired
     */
    void closed(T target) {
        if (require(target).state != State.RETIRED) throw new IllegalStateException("Target not retired");
        entries.remove(target);
    }

    /**
     * Performs a checked accounting transition; a mismatched source state leaves the entry unchanged.
     */
    private void move(T target, State from, State to) {
        Entry entry = require(target);
        if (entry.state != from) throw new IllegalStateException("Expected target state " + from + ", got " + entry.state);
        entry.state = to;
    }

    /**
     * Returns the identity entry or throws if it has not been registered or has already been removed.
     */
    private Entry require(T target) {
        Entry entry = entries.get(target);
        if (entry == null) throw new IllegalStateException("Unknown physical framebuffer");
        return entry;
    }

    /**
     * Returns an on-demand aggregation of all tracked entries by state.
     * Traverses the ledger without polling fences or querying GPU allocations.
     */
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
