/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class DynamicMeshWritesTest {
    private static final class RecordingTarget implements PendingMeshFlushTarget {
        boolean tracked;
        int closeMappingsCalls;
        int flushStagedCalls;
        RuntimeException closeError;
        RuntimeException flushError;

        @Override
        public boolean isTrackedForFlush() {
            return tracked;
        }

        @Override
        public void setTrackedForFlush(boolean tracked) {
            this.tracked = tracked;
        }

        @Override
        public void closeMappings() {
            closeMappingsCalls++;
            if (closeError != null) throw closeError;
        }

        @Override
        public void flushStagedUploads() {
            flushStagedCalls++;
            if (flushError != null) throw flushError;
        }
    }

    private final List<PendingMeshFlushTarget> registered = new ArrayList<>();

    private RecordingTarget track(RecordingTarget target) {
        registered.add(target);
        DynamicMeshWrites.track(target);
        return target;
    }

    @AfterEach
    void cleanupPending() {
        for (PendingMeshFlushTarget target : registered) {
            DynamicMeshWrites.untrack(target);
        }
        registered.clear();
    }

    @Test
    void flushPendingProcessesAndUntracksRemainingTargetsWhenFirstTargetThrows() {
        RecordingTarget first = track(new RecordingTarget());
        first.closeError = new IllegalStateException("first close failed");
        first.flushError = new IllegalStateException("first flush failed");
        RecordingTarget second = track(new RecordingTarget());

        IllegalStateException thrown = assertThrows(IllegalStateException.class, DynamicMeshWrites::flushPending);
        assertEquals("first close failed", thrown.getMessage());
        assertEquals(1, thrown.getSuppressed().length);
        assertEquals("first flush failed", thrown.getSuppressed()[0].getMessage());

        assertFalse(first.isTrackedForFlush());
        assertFalse(second.isTrackedForFlush());
        assertEquals(1, first.closeMappingsCalls);
        assertEquals(1, first.flushStagedCalls);
        assertEquals(1, second.closeMappingsCalls);
        assertEquals(1, second.flushStagedCalls);

        // Second can be re-tracked cleanly after a prior failure.
        first.closeError = null;
        first.flushError = null;
        DynamicMeshWrites.track(first);
        DynamicMeshWrites.track(second);
        assertTrue(first.isTrackedForFlush());
        assertTrue(second.isTrackedForFlush());
        assertDoesNotThrow(DynamicMeshWrites::flushPending);
        assertEquals(2, first.closeMappingsCalls);
        assertEquals(2, second.flushStagedCalls);
    }

    @Test
    void untrackRemovesTargetBeforeFlush() {
        RecordingTarget retired = track(new RecordingTarget());
        RecordingTarget live = track(new RecordingTarget());

        DynamicMeshWrites.untrack(retired);
        assertFalse(retired.isTrackedForFlush());
        assertTrue(live.isTrackedForFlush());

        DynamicMeshWrites.flushPending();
        assertEquals(0, retired.closeMappingsCalls);
        assertEquals(0, retired.flushStagedCalls);
        assertEquals(1, live.closeMappingsCalls);
        assertEquals(1, live.flushStagedCalls);
    }
}
