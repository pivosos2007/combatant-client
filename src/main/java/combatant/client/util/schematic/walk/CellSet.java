/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.schematic.walk;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import java.util.function.LongPredicate;

/**
 * Mutable set of packed cell coordinates with primitive storage, suitable for reuse as a
 * {@link LongPredicate}. All {@code long} values are valid keys, including zero and
 * {@link Long#MIN_VALUE}. Instances are not thread-safe.
 */
public final class CellSet implements LongPredicate {

    private final LongOpenHashSet keys = new LongOpenHashSet(32);

    /**
     * Adds a packed cell to this set.
     *
     * @param key packed coordinate
     * @return whether the key was not already present
     */
    public boolean add(long key) {
        return keys.add(key);
    }

    /**
     * Tests membership without modifying the set.
     *
     * @param key packed coordinate
     * @return whether the key is present
     */
    public boolean contains(long key) {
        return keys.contains(key);
    }

    @Override
    public boolean test(long key) {
        return contains(key);
    }

    public int size() {
        return keys.size();
    }

    public boolean isEmpty() {
        return keys.isEmpty();
    }

    /** Removes all keys while retaining the allocated table for subsequent searches. */
    public void clear() {
        keys.clear();
    }
}
