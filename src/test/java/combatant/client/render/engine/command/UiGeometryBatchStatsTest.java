/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.command;

import org.junit.jupiter.api.Test;

import static combatant.client.render.engine.command.UiCommandStats.GeometrySearchResult.*;
import static org.junit.jupiter.api.Assertions.*;

class UiGeometryBatchStatsTest {
    @Test
    void separatesRecordingDecisionsFromSemanticAndExecutionCounts() {
        var stats = new UiCommandStats();
        stats.beginFrame(12);
        stats.record(UiCommandKind.SHAPE);
        stats.recordGeometryCreated(false);
        stats.recordGeometryAdjacent(false);
        stats.recordGeometrySearch(2, MERGED);
        stats.recordGeometryReorder();
        stats.recordGeometryCreated(true);
        stats.recordGeometryAdjacent(true);
        stats.addCompiledOrderedBatches(7);
        stats.addExecutionStats(4, 9);
        var snapshot = stats.snapshot();
        assertEquals(5, snapshot.geometryRequests());
        assertEquals(2, snapshot.geometryNewBatches());
        assertEquals(2, snapshot.geometryAdjacentMerges());
        assertEquals(1, snapshot.geometryReorderedMerges());
        assertEquals(2, snapshot.geometryFallbackRequests());
        assertEquals(1, snapshot.recordedCommands());
        assertEquals(7, snapshot.compiledOrderedBatches());
        assertEquals(4, snapshot.rhiDrawCommands());
        assertEquals(9, snapshot.backendDrawCalls());
    }

    @Test
    void recordsOneTerminalOutcomePerSearch() {
        var stats = new UiCommandStats();
        stats.beginFrame(2);
        stats.recordGeometrySearch(2, MERGED);
        stats.recordGeometryReorder();
        stats.recordGeometrySearch(1, OVERLAP);
        stats.recordGeometrySearch(3, BARRIER);
        stats.recordGeometrySearch(8, LOOKBACK);
        stats.recordGeometrySearch(2, NO_MATCH);
        var snapshot = stats.snapshot();
        assertEquals(5, snapshot.geometrySearches());
        assertEquals(16, snapshot.geometryCandidateChecks());
        assertEquals(1, snapshot.geometryOverlapStops());
        assertEquals(1, snapshot.geometryBarrierStops());
        assertEquals(1, snapshot.geometryLookbackStops());
        assertEquals(1, snapshot.geometryNoMatchStops());
    }

    @Test
    void sameFramePreservesCountersAndNextFrameClearsThemWithoutMutatingSnapshots() {
        var stats = new UiCommandStats();
        stats.beginFrame(42);
        stats.recordGeometryCreated(true);
        stats.recordGeometrySearch(1, OVERLAP);
        stats.beginFrame(42);
        stats.recordGeometryAdjacent(false);
        var previous = stats.snapshot();
        stats.beginFrame(43);
        var next = stats.snapshot();
        assertEquals(42, previous.frameId());
        assertEquals(2, previous.geometryRequests());
        assertEquals(1, previous.geometryFallbackRequests());
        assertEquals(1, previous.geometryOverlapStops());
        assertEquals(43, next.frameId());
        assertEquals(0, next.geometryRequests());
        assertEquals(0, next.geometryFallbackRequests());
        assertEquals(0, next.geometrySearches());
        assertEquals(0, next.geometryCandidateChecks());
        assertEquals(0, next.geometryOverlapStops());
        assertEquals(0, next.geometryBarrierStops());
        assertEquals(0, next.geometryLookbackStops());
        assertEquals(0, next.geometryNoMatchStops());
    }
}
