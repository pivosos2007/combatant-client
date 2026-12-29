/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.lookup;

import org.jetbrains.annotations.Nullable;

import java.util.IdentityHashMap;

/**
 * Bounded identity LRU cache for extracted block-entity render states whose renderer-specific
 * fields depend only on immutable block/lookup metadata. Entity, level, block state and
 * renderer identities must all match; resource reloads or explicit clears bump the generation.
 * Re-putting an existing entity reuses its entry instead of allocating bookkeeping objects.
 */
public final class BlockEntityRenderStateCache<S> {
    public static final int DEFAULT_MAX_ENTRIES = 2_048;

    private static final class Entry<S> {
        Object blockEntity;
        Object level;
        Object blockState;
        Object renderer;
        long generation;
        S state;
        Entry<S> previous;
        Entry<S> next;

        Entry(Object blockEntity, Object level, Object blockState, Object renderer,
              long generation, S state) {
            this.blockEntity = blockEntity;
            this.level = level;
            this.blockState = blockState;
            this.renderer = renderer;
            this.generation = generation;
            this.state = state;
        }
    }

    private final IdentityHashMap<Object, Entry<S>> entries = new IdentityHashMap<>();
    private final int maxEntries;
    private Entry<S> head;
    private Entry<S> tail;
    private Entry<S> freeHead;
    private long generation;

    public BlockEntityRenderStateCache() {
        this(DEFAULT_MAX_ENTRIES);
    }

    public BlockEntityRenderStateCache(int maxEntries) {
        if (maxEntries < 1) throw new IllegalArgumentException("maxEntries must be positive");
        this.maxEntries = maxEntries;
    }

    public @Nullable S get(Object blockEntity,
                           @Nullable Object level,
                           @Nullable Object blockState,
                           @Nullable Object renderer) {
        if (blockEntity == null) return null;
        Entry<S> entry = entries.get(blockEntity);
        if (entry == null) return null;
        if (entry.generation != generation || entry.level != level
                || entry.blockState != blockState || entry.renderer != renderer) {
            unlink(entry);
            entries.remove(blockEntity);
            recycle(entry);
            return null;
        }
        moveToTail(entry);
        return entry.state;
    }

    public void put(Object blockEntity,
                    @Nullable Object level,
                    @Nullable Object blockState,
                    @Nullable Object renderer,
                    @Nullable S state) {
        if (blockEntity == null || state == null) return;
        Entry<S> existing = entries.get(blockEntity);
        if (existing != null) {
            existing.level = level;
            existing.blockState = blockState;
            existing.renderer = renderer;
            existing.generation = generation;
            existing.state = state;
            moveToTail(existing);
            return;
        }
        if (entries.size() >= maxEntries) evictOldest();
        Entry<S> entry = acquire(blockEntity, level, blockState, renderer, generation, state);
        entries.put(blockEntity, entry);
        appendToTail(entry);
    }

    public void clear() {
        entries.clear();
        head = null;
        tail = null;
        generation++;
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public int size() {
        return entries.size();
    }

    public long generation() {
        return generation;
    }

    int pooledEntries() {
        int count = 0;
        for (Entry<S> entry = freeHead; entry != null; entry = entry.next) count++;
        return count;
    }

    private Entry<S> acquire(Object blockEntity, Object level, Object blockState, Object renderer,
                             long generation, S state) {
        Entry<S> recycled = freeHead;
        if (recycled == null) {
            return new Entry<>(blockEntity, level, blockState, renderer, generation, state);
        }
        freeHead = recycled.next;
        recycled.blockEntity = blockEntity;
        recycled.level = level;
        recycled.blockState = blockState;
        recycled.renderer = renderer;
        recycled.generation = generation;
        recycled.state = state;
        recycled.previous = null;
        recycled.next = null;
        return recycled;
    }

    private void recycle(Entry<S> entry) {
        entry.blockEntity = null;
        entry.level = null;
        entry.blockState = null;
        entry.renderer = null;
        entry.generation = 0L;
        entry.state = null;
        entry.previous = null;
        entry.next = freeHead;
        freeHead = entry;
    }

    private void evictOldest() {
        Entry<S> oldest = head;
        if (oldest == null) return;
        Object key = oldest.blockEntity;
        unlink(oldest);
        entries.remove(key);
        recycle(oldest);
    }

    private void appendToTail(Entry<S> entry) {
        entry.previous = tail;
        entry.next = null;
        if (tail != null) tail.next = entry;
        else head = entry;
        tail = entry;
    }

    private void unlink(Entry<S> entry) {
        if (entry.previous != null) entry.previous.next = entry.next;
        else if (head == entry) head = entry.next;
        if (entry.next != null) entry.next.previous = entry.previous;
        else if (tail == entry) tail = entry.previous;
        entry.previous = null;
        entry.next = null;
    }

    private void moveToTail(Entry<S> entry) {
        if (entry == tail) return;
        unlink(entry);
        appendToTail(entry);
    }
}
