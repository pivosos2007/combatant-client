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
 * Bounded identity cache for extracted block-entity render states whose renderer-specific
 * fields depend only on immutable block/lookup metadata. Entity, level, block state and
 * renderer identities must all match; resource reloads or explicit clears bump the generation.
 */
public final class BlockEntityRenderStateCache<S> {
    public static final int DEFAULT_MAX_ENTRIES = 256;

    private record Entry<S>(Object level, Object blockState, Object renderer,
                            long generation, S state) { }

    private final IdentityHashMap<Object, Entry<S>> entries = new IdentityHashMap<>();
    private final int maxEntries;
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
            entries.remove(blockEntity);
            return null;
        }
        return entry.state;
    }

    public void put(Object blockEntity,
                    @Nullable Object level,
                    @Nullable Object blockState,
                    @Nullable Object renderer,
                    @Nullable S state) {
        if (blockEntity == null || state == null) return;
        if (!entries.containsKey(blockEntity) && entries.size() >= maxEntries) entries.clear();
        entries.put(blockEntity, new Entry<>(level, blockState, renderer, generation, state));
    }

    public void clear() {
        entries.clear();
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
}
