/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

/** Counts Combatant-owned Vulkan custom-border samplers until actual native destruction. */
public final class RhiCustomBorderBudget {
    private final long limit;
    private long live;

    public RhiCustomBorderBudget(long limit) {
        if (limit < 0) throw new IllegalArgumentException("Negative custom border limit");
        this.limit = limit;
    }

    public long limit() { return limit; }
    public synchronized long live() { return live; }

    public synchronized void reserve() {
        if (live >= limit) throw new IllegalStateException("Native custom border sampler limit exhausted: " + limit);
        live++;
    }

    public synchronized void release() {
        if (live == 0) throw new IllegalStateException("Custom border sampler reservation underflow");
        live--;
    }
}
