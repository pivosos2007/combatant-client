/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.profiling.agent;

import org.junit.jupiter.api.Test;

import java.util.List;

import static combatant.profiling.agent.CausalPath.*;
import static org.junit.jupiter.api.Assertions.*;

class CausalPathTest {
    private static Interval span(long lane, long begin, long end, long id) {
        return new Interval(lane, begin, end, 20, "JAVA_SPAN", id, "method" + id);
    }

    private static Link link(long fromLane, long from, long toLane, long to, String kind, boolean estimated) {
        return new Link(new Point(fromLane, from), new Point(toLane, to), kind, 1, estimated);
    }

    @Test void nestedSpansAndNativeCallsDoNotDoubleCount() {
        var nativeCall = new Interval(1, 20, 40, 40, "NATIVE_CALL", 3, "draw");
        var result = analyze(0, 100, 1, List.of(span(1, 0, 100, 1), span(1, 30, 60, 2), nativeCall), List.of());
        assertEquals(100, result.present().coverage());
        assertEquals(100, result.present().cpuCoverage());
        assertEquals(20, result.present().steps().stream().filter(s -> s.kind().equals("NATIVE_CALL")).mapToLong(Step::weight).sum());
        assertEquals(20, result.present().steps().stream().filter(s -> s.id() == 2 && s.kind().equals("JAVA_SPAN")).mapToLong(Step::weight).sum());
        assertNull(result.gpu());
    }

    @Test void independentWorkerDoesNotAddToPresentChain() {
        var result = analyze(0, 100, 1, List.of(span(1, 0, 20, 1), span(1, 90, 100, 2), span(2, 0, 90, 3)), List.of());
        assertEquals(30, result.present().coverage());
        assertEquals(0, result.present().links());
        assertTrue(result.present().steps().stream().noneMatch(s -> s.from().lane() == 2));
    }

    @Test void observedDispatchAndJoinCanConnectWorkerToPresent() {
        var result = analyze(0, 100, 1,
                List.of(span(1, 0, 10, 1), span(2, 20, 80, 2), span(1, 90, 100, 3)),
                List.of(link(1, 10, 2, 20, "TASK_DISPATCH", false), link(2, 80, 1, 90, "TASK_JOIN", false)));
        assertEquals(80, result.present().coverage());
        assertEquals(2, result.present().links());
        assertEquals(0, result.present().estimatedLinks());
        assertEquals(60, result.present().steps().stream().filter(s -> s.from().lane() == 2).mapToLong(Step::weight).sum());
    }

    @Test void overlappingAwaitAndWorkerAreAlternativePathsNotAdded() {
        var await = new Interval(1, 10, 90, 50, "TASK_AWAIT", 4, "task=1");
        var result = analyze(0, 100, 1,
                List.of(span(1, 0, 10, 1), span(2, 20, 80, 2), span(1, 90, 100, 3), await),
                List.of(link(1, 10, 2, 20, "TASK_DISPATCH", false), link(2, 80, 1, 90, "TASK_JOIN", false)));
        assertEquals(100, result.present().coverage());
        assertEquals(80, result.present().steps().stream().filter(s -> s.kind().equals("TASK_AWAIT")).mapToLong(Step::weight).sum());
    }

    @Test void gpuEndpointIsSeparateFromPresentAndOtherGpuRegions() {
        var gpu = new Interval(-1, 30, 90, 20, "GPU_ESTIMATE", 1, "pipeline");
        var other = new Interval(-2, 40, 95, 20, "GPU_ESTIMATE", 2, "other");
        var result = analyze(0, 100, 1, List.of(span(1, 0, 100, 1), gpu, other),
                List.of(link(1, 20, -1, 30, "GL_ISSUE_TO_GPU", true)));
        assertEquals(100, result.present().coverage());
        assertEquals(0, result.present().gpuCoverage());
        assertNotNull(result.gpu());
        assertEquals(80, result.gpu().coverage());
        assertEquals(20, result.gpu().cpuCoverage());
        assertEquals(60, result.gpu().gpuCoverage());
        assertEquals(1, result.gpu().estimatedLinks());
    }

    @Test void clippedIntervalsAndBackwardOrOutsideLinksDoNotCreateCycles() {
        var backwards = link(2, 80, 1, 20, "INVALID", false);
        var equal = link(2, 80, 1, 80, "INVALID", false);
        var outside = link(2, -10, 1, 90, "OUTSIDE", false);
        assertFalse(validLink(backwards));
        assertFalse(validLink(equal));
        var result = analyze(0, 100, 1,
                List.of(span(1, -30, 10, 1), span(2, -10, 80, 2), span(1, 90, 140, 3)),
                List.of(backwards, equal, outside));
        assertEquals(20, result.present().coverage());
        assertEquals(0, result.present().links());
        assertTrue(result.present().steps().stream().allMatch(s -> s.from().nanos() >= 0 && s.to().nanos() <= 100));
    }

    @Test void estimatedJvmWaitReplacesOverlappingAttributionWithoutAddingWallTime() {
        var wait = new Interval(1, 20, 50, 55, "JVM_WAIT_ESTIMATE", 0, "park");
        var gc = new Interval(1, 40, 60, 60, "GC_PAUSE_ESTIMATE", 0, "pause");
        var result = analyze(0, 100, 1, List.of(span(1, 0, 100, 1), wait, gc), List.of());
        assertEquals(100, result.present().coverage());
        assertEquals(40, result.present().estimatedCoverage());
        assertEquals(20, result.present().steps().stream().filter(s -> s.kind().equals("JVM_WAIT_ESTIMATE")).mapToLong(Step::weight).sum());
        assertEquals(20, result.present().steps().stream().filter(s -> s.kind().equals("GC_PAUSE_ESTIMATE")).mapToLong(Step::weight).sum());
    }

    @Test void emptyObservationHasZeroRetainedCoverageNotInventedWork() {
        var result = analyze(10, 100, 1, List.of(), List.of());
        assertEquals(0, result.present().coverage());
        assertEquals(2, result.points());
        assertNull(result.gpu());
    }
}
