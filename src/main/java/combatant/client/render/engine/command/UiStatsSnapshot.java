/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.command;

/**
 * Frame-scoped semantic, recording and execution counters. Geometry requests count accepted
 * batch selections, including ordinary-order fallbacks, not emitted primitives or GPU draws.
 * A new batch is an ordered queue entry, not a native-buffer allocation. Search stops count
 * the first rejecting condition of a bounded lookup; fallback requests never enter that lookup.
 * Transient plan requests count nonempty declaration fragments; hits reuse an exact ordered
 * descriptor list. Descriptor creation counts CPU descriptors, not physical GPU targets.
 */
public record UiStatsSnapshot(long frameId,
                              int recordedCommands,
                              int shapeCommands,
                              int pathCommands,
                              int textureCommands,
                              int itemCommands,
                              int effectCommands,
                              int compiledPasses,
                              int compiledOrderedBatches,
                              int compiledCaptureAwarePasses,
                              int rhiDrawCommands,
                              int backendDrawCalls,
                              int geometryNewBatches,
                              int geometryAdjacentMerges,
                              int geometryReorderedMerges,
                              int geometryFallbackRequests,
                              int geometrySearches,
                              int geometryCandidateChecks,
                              int geometryOverlapStops,
                              int geometryBarrierStops,
                              int geometryLookbackStops,
                              int geometryNoMatchStops,
                              int transientPlanRequests,
                              int transientPlanHits,
                              int transientDescriptorsCreated) {
    public int geometryRequests() {
        return geometryNewBatches + geometryAdjacentMerges + geometryReorderedMerges;
    }
}
