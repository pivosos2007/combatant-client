/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.command;

/** Render-thread counters; snapshots are immutable and scoped to the Combatant frame ID. */
public final class UiCommandStats {
    public enum GeometrySearchResult { MERGED, OVERLAP, BARRIER, LOOKBACK, NO_MATCH }

    private long frameId;
    private int recordedCommands;
    private int shapeCommands;
    private int pathCommands;
    private int textureCommands;
    private int itemCommands;
    private int effectCommands;
    private int compiledPasses;
    private int compiledOrderedBatches;
    private int compiledCaptureAwarePasses;
    private int rhiDrawCommands;
    private int backendDrawCalls;
    private int geometryNewBatches;
    private int geometryAdjacentMerges;
    private int geometryReorderedMerges;
    private int geometryFallbackRequests;
    private int geometrySearches;
    private int geometryCandidateChecks;
    private int geometryOverlapStops;
    private int geometryBarrierStops;
    private int geometryLookbackStops;
    private int geometryNoMatchStops;
    private int transientPlanRequests;
    private int transientPlanHits;
    private int transientDescriptorsCreated;

    public void beginFrame(long frameId) {
        if (this.frameId == frameId) return;
        this.frameId = frameId;
        recordedCommands = shapeCommands = pathCommands = textureCommands = 0;
        itemCommands = effectCommands = 0;
        compiledPasses = compiledOrderedBatches = compiledCaptureAwarePasses = rhiDrawCommands = backendDrawCalls = 0;
        geometryNewBatches = geometryAdjacentMerges = geometryReorderedMerges = geometryFallbackRequests = 0;
        geometrySearches = geometryCandidateChecks = 0;
        geometryOverlapStops = geometryBarrierStops = geometryLookbackStops = geometryNoMatchStops = 0;
        transientPlanRequests = transientPlanHits = transientDescriptorsCreated = 0;
    }

    public void record(UiCommandKind kind) {
        if (kind == null) return;
        recordedCommands++;
        switch (kind) {
            case SHAPE -> shapeCommands++;
            case PATH -> pathCommands++;
            case TEXTURE -> textureCommands++;
            case ITEM -> itemCommands++;
            case EFFECT_REGION -> effectCommands++;
        }
    }

    public void addCompiledPasses(int count) {
        compiledPasses += Math.max(0, count);
    }

    public void addCompiledOrderedBatches(int count) {
        compiledOrderedBatches += Math.max(0, count);
    }

    public void addCompiledCaptureAwarePasses(int count) {
        compiledCaptureAwarePasses += Math.max(0, count);
    }

    public void addExecutionStats(int drawCommands, int drawCalls) {
        rhiDrawCommands += Math.max(0, drawCommands);
        backendDrawCalls += Math.max(0, drawCalls);
    }

    /** One successful bounded-geometry request appended a new entry to the ordered queue. */
    public void recordGeometryCreated(boolean fallback) {
        geometryNewBatches++;
        if (fallback) geometryFallbackRequests++;
    }

    public void recordGeometryAdjacent(boolean fallback) {
        geometryAdjacentMerges++;
        if (fallback) geometryFallbackRequests++;
    }

    public void recordGeometryReorder() {
        geometryReorderedMerges++;
    }

    /** Exactly one result per non-adjacent lookup, including failed lookups. */
    public void recordGeometrySearch(int checks, GeometrySearchResult result) {
        geometrySearches++;
        geometryCandidateChecks += Math.max(0, checks);
        switch (result) {
            case MERGED -> { }
            case OVERLAP -> geometryOverlapStops++;
            case BARRIER -> geometryBarrierStops++;
            case LOOKBACK -> geometryLookbackStops++;
            case NO_MATCH -> geometryNoMatchStops++;
        }
    }

    /** Counts resource-declaration fragments in successfully compiled plans, not allocations of GPU targets. */
    public void addTransientPlanningStats(int requests, int hits, int descriptorsCreated) {
        transientPlanRequests += requests;
        transientPlanHits += hits;
        transientDescriptorsCreated += descriptorsCreated;
    }

    public UiStatsSnapshot snapshot() {
        return new UiStatsSnapshot(
                frameId,
                recordedCommands,
                shapeCommands,
                pathCommands,
                textureCommands,
                itemCommands,
                effectCommands,
                compiledPasses,
                compiledOrderedBatches,
                compiledCaptureAwarePasses,
                rhiDrawCommands,
                backendDrawCalls,
                geometryNewBatches,
                geometryAdjacentMerges,
                geometryReorderedMerges,
                geometryFallbackRequests,
                geometrySearches,
                geometryCandidateChecks,
                geometryOverlapStops,
                geometryBarrierStops,
                geometryLookbackStops,
                geometryNoMatchStops,
                transientPlanRequests,
                transientPlanHits,
                transientDescriptorsCreated
        );
    }
}
