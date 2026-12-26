/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.lookup;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Bounded identity cache over a renderer lookup map. Entries are invalidated when the source map
 * is replaced, its size changes or {@link #clear()} runs; missing renderers are cached too.
 * Idea informed by BadOptimizations' renderer lookup caching (ISC).
 */
public final class RendererLookupCache<K, V> {
    public static final int DEFAULT_MAX_ENTRIES = 1024;

    private record Entry<V>(V value) {}

    private final IdentityHashMap<K, Entry<V>> cache = new IdentityHashMap<>();
    private final int maxEntries;
    private Map<K, V> source;
    private int sourceSize = -1;

    public RendererLookupCache() {
        this(DEFAULT_MAX_ENTRIES);
    }

    public RendererLookupCache(int maxEntries) {
        if (maxEntries < 1) throw new IllegalArgumentException("maxEntries must be positive");
        this.maxEntries = maxEntries;
    }

    public V get(K key, Map<K, V> source) {
        if (source == null || key == null) return null;
        if (source != this.source || source.size() != sourceSize) {
            cache.clear();
            this.source = source;
            sourceSize = source.size();
        }
        Entry<V> cached = cache.get(key);
        if (cached != null) return cached.value();
        V value = source.get(key);
        if (cache.size() >= maxEntries) cache.clear();
        cache.put(key, new Entry<>(value));
        return value;
    }

    public void clear() {
        cache.clear();
        source = null;
        sourceSize = -1;
    }

    public int size() {
        return cache.size();
    }
}
