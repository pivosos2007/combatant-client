/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

/**
 * Point-in-time CPU-side resource diagnostics collected by the render resource manager.
 * Counts describe the managed registries, not all GPU allocations. Byte values estimate
 * attachment or table payloads rather than actual device memory reservations. Lifetime
 * counters accumulate within a manager; transient acquisition counters reset at frame start.
 *
 * @param frameId number of presentation callbacks
 * @param persistentFramebuffers current persistent single-sample targets
 * @param temporaryFramebuffers ordinary borrowed/idle targets and live, deferred or reusable frame targets in both pools, excluding retired targets
 * @param framebufferBorrows cumulative ordinary single-sample borrows
 * @param framebufferReleases cumulative successful ordinary borrow returns
 * @param framebufferCreates cumulative framebuffer creations across both pools
 * @param framebufferResizes cumulative single-sample replacements for changed extents
 * @param framebufferInvalidations cumulative single-sample pool invalidation calls
 * @param textureRetirements cumulative texture-pool retirement requests accepted
 * @param textureCloses cumulative texture-pool disposal callbacks reaching bookkeeping cleanup
 * @param retirementQueued cumulative shared retirement work items, including grouped borrows
 * @param retirementClosed cumulative shared retirement attempts, including failed closes
 * @param retirementBacklog outstanding shared work items, saturated at Integer.MAX_VALUE
 * @param leakedResources currently tracked resource identities, including legitimately live resources; not a confirmed leak count
 * @param activeFrameTransients current logical FRAME targets across both pools
 * @param transientAcquires frame-local new logical acquisitions, excluding repeated live-key lookups
 * @param transientReuses frame-local acquisitions served from reusable FRAME allocations
 * @param transientReleases frame-local deferrals of live FRAME allocations
 * @param peakFrameTransients sum of the individual pool peaks, not necessarily a simultaneous peak
 * @param transientEvictions cumulative idle FRAME target evictions across both pools
 * @param idleTransientBytes estimated bytes in reusable FRAME targets, excluding ordinary temporary borrows
 * @param readOnlyTables table-arena memory snapshot
 * @param singleSampleFramebufferMemory single-sample pool attachment estimates by state
 * @param multisampleFramebufferMemory multisample pool attachment estimates by state
 * @param retirementPressure shared retirement queue pressure and failure counters
 */
public record RenderResourceStatsSnapshot(
        long frameId,
        int persistentFramebuffers,
        int temporaryFramebuffers,
        long framebufferBorrows,
        long framebufferReleases,
        long framebufferCreates,
        long framebufferResizes,
        long framebufferInvalidations,
        long textureRetirements,
        long textureCloses,
        long retirementQueued,
        long retirementClosed,
        int retirementBacklog,
        int leakedResources,
        int activeFrameTransients,
        long transientAcquires,
        long transientReuses,
        long transientReleases,
        int peakFrameTransients,
        long transientEvictions,
        long idleTransientBytes,
        ReadOnlyTableArena.MemorySnapshot readOnlyTables,
        FramebufferMemorySnapshot singleSampleFramebufferMemory,
        FramebufferMemorySnapshot multisampleFramebufferMemory,
        FrameResourceRetirementQueue.PressureSnapshot retirementPressure
) {
    /**
     * @return combined attachment estimates for both framebuffer pools; excludes graph-owned
     *         allocations, atlas textures, tables and other resources outside those ledgers
     */
    public FramebufferMemorySnapshot framebufferMemory() {
        return singleSampleFramebufferMemory.plus(multisampleFramebufferMemory);
    }
}
