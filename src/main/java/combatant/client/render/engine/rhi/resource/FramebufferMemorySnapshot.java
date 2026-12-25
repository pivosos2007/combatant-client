/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

/**
 * Snapshot of estimated pool-owned attachment payload, not measured GPU memory usage.
 * Driver overhead, externally owned resources and payloads outside the ledger formula are excluded.
 * Retired entries remain counted until their retirement callbacks execute; removal is not proof
 * that native destruction succeeded.
 *
 * @param active persistent, borrowed and current-frame targets
 * @param pinned deferred frame targets awaiting reuse, including unsealed targets
 * @param reusable returned ordinary borrows and completed frame targets
 * @param retired detached targets awaiting retirement callbacks
 */
public record FramebufferMemorySnapshot(Usage active, Usage pinned, Usage reusable, Usage retired) {
    /**
     * Count and estimated payload of targets in one accounting category.
     *
     * @param targets number of physical targets
     * @param bytes estimated attachment payload in bytes
     */
    public record Usage(int targets, long bytes) {
        /**
         * Returns the component-wise sum; callers must supply disjoint populations to avoid double counting.
         *
         * @param other usage to add
         * @return summed target count and payload
         */
        public Usage plus(Usage other) {
            return new Usage(targets + other.targets, bytes + other.bytes);
        }
    }

    /**
     * Returns the sum of target counts in all four accounting categories.
     */
    public int reservedTargets() {
        return active.targets() + pinned.targets() + reusable.targets() + retired.targets();
    }

    /**
     * Returns the total estimated payload in bytes, including pinned and retired allocations.
     */
    public long reservedBytes() {
        return active.bytes() + pinned.bytes() + reusable.bytes() + retired.bytes();
    }

    /**
     * Combines corresponding accounting categories without deduplicating targets.
     *
     * @param other snapshot of a disjoint population, such as a separate sample-count pool
     * @return combined snapshot
     */
    public FramebufferMemorySnapshot plus(FramebufferMemorySnapshot other) {
        return new FramebufferMemorySnapshot(active.plus(other.active), pinned.plus(other.pinned),
                reusable.plus(other.reusable), retired.plus(other.retired));
    }
}
