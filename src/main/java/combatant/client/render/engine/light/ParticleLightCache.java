/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.light;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

/**
 * Tick-scoped packed light lookup cache for particles. Entries are keyed by level identity and
 * block position, bounded in size, and cleared at both the start and end of a particle tick so
 * light updates never leave stale render values between ticks.
 * Idea adapted from Particle Core's particle light cache (MIT).
 */
public final class ParticleLightCache {
    public static final int DEFAULT_CAPACITY = 65_536;
    public static final int MISSING = Integer.MIN_VALUE;
    private static final ParticleLightCache SHARED = new ParticleLightCache(DEFAULT_CAPACITY);

    private final int maxEntries;
    private final Long2IntOpenHashMap values = new Long2IntOpenHashMap();
    private Object level;

    public ParticleLightCache() {
        this(DEFAULT_CAPACITY);
    }

    public ParticleLightCache(int maxEntries) {
        if (maxEntries < 1) throw new IllegalArgumentException("maxEntries must be positive");
        this.maxEntries = maxEntries;
        values.defaultReturnValue(MISSING);
    }

    public static ParticleLightCache shared() {
        return SHARED;
    }

    public synchronized int get(Object level, long positionKey) {
        if (this.level != level) {
            values.clear();
            this.level = level;
            return MISSING;
        }
        return values.get(positionKey);
    }

    public synchronized void put(Object level, long positionKey, int packedLight) {
        if (packedLight == MISSING) {
            throw new IllegalArgumentException("MISSING is reserved for cache lookups");
        }
        if (this.level != level) {
            values.clear();
            this.level = level;
        }
        if (values.containsKey(positionKey)) {
            values.put(positionKey, packedLight);
            return;
        }
        if (values.size() >= maxEntries) values.clear();
        values.put(positionKey, packedLight);
    }

    public synchronized void clear() {
        values.clear();
        level = null;
    }

    public synchronized int size() {
        return values.size();
    }
}
