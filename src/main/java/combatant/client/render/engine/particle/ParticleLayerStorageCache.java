/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.particle;

import java.util.Map;
import java.util.function.Function;

/**
 * Identity-keyed last-hit set for per-layer particle storage. Repeated and interleaved layer
 * instances reuse cached storage without touching the map; misses delegate to
 * {@code computeIfAbsent}. Storage is bounded and only non-null results are retained.
 */
public final class ParticleLayerStorageCache<K, V> {
    public static final int DEFAULT_CAPACITY = 8;

    private final Object[] keys;
    private final Object[] values;
    private int size;
    private int nextEvict;

    public ParticleLayerStorageCache() {
        this(DEFAULT_CAPACITY);
    }

    public ParticleLayerStorageCache(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("capacity must be positive");
        this.keys = new Object[capacity];
        this.values = new Object[capacity];
    }

    @SuppressWarnings("unchecked")
    public V get(K key, Map<K, V> map, Function<? super K, ? extends V> factory) {
        for (int index = 0; index < size; index++) {
            if (keys[index] == key) return (V) values[index];
        }
        V value = map.computeIfAbsent(key, factory);
        if (value == null) return null;
        int slot;
        if (size < keys.length) {
            slot = size++;
        } else {
            slot = nextEvict;
            nextEvict = (nextEvict + 1) % keys.length;
        }
        keys[slot] = key;
        values[slot] = value;
        return value;
    }

    public int capacity() {
        return keys.length;
    }

    public int size() {
        return size;
    }
}
