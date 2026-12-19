/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

/**
 * Reservation counter for Combatant-owned Vulkan custom-border samplers, including pending
 * creation. Native creation reserves first, transfers the reservation on successful constructor
 * completion, and releases on creation rollback or after native destruction. This counter does not
 * query driver allocations, track reservation identities, or guarantee that capacity outside
 * Combatant is available. Operations on the count are synchronized; the budget does not make
 * native sampler creation or destruction thread-safe.
 */
public final class RhiCustomBorderBudget {
    private final long limit;
    private long live;

    /**
     * Creates a budget with no reservations.
     * @param limit nonnegative device quota assigned to this counter; zero disables reservations
     * @throws IllegalArgumentException if limit is negative
     */
    public RhiCustomBorderBudget(long limit) {
        if (limit < 0) throw new IllegalArgumentException("Negative custom border limit");
        this.limit = limit;
    }

    /**
     * Returns the immutable maximum number of concurrent reservations.
     */
    public long limit() { return limit; }
    /**
     * Returns the current reservation count, including pending native creation.
     */
    public synchronized long live() { return live; }

    /**
     * Acquires one reservation without waiting; a refused request leaves the count unchanged.
     * @throws IllegalStateException if the limit has been reached
     */
    public synchronized void reserve() {
        if (live >= limit) throw new IllegalStateException("Native custom border sampler limit exhausted: " + limit);
        live++;
    }

    /**
     * Returns one previously acquired reservation. The owning native creation/destruction path
     * must pair releases exactly once; aggregate accounting cannot detect a wrong identity.
     * @throws IllegalStateException if no reservation remains
     */
    public synchronized void release() {
        if (live == 0) throw new IllegalStateException("Custom border sampler reservation underflow");
        live--;
    }
}
