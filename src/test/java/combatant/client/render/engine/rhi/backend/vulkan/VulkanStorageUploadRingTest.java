/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend.vulkan;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

import static org.junit.jupiter.api.Assertions.*;

class VulkanStorageUploadRingTest {
    @Test
    void expandsPast64UploadsWithoutOverwritingRecordedSnapshots() {
        VulkanStorageUploadRing ring = new VulkanStorageUploadRing(3, 64);
        Storage storage = new Storage();
        List<Snapshot> recorded = new ArrayList<>();
        assertFalse(ring.hasSnapshot());

        for (long submit = 2; submit <= 4; submit++) {
            for (int upload = 0; upload < 1500; upload++) {
                int offset = Math.toIntExact(ring.beginSnapshot(submit, 0, storage));
                long value = submit * 10000 + upload;
                storage.current[offset] = value;
                recorded.add(new Snapshot(storage.current, offset, value));
            }
        }

        assertTrue(ring.hasSnapshot());
        assertEquals(List.of(128, 256, 512, 1024, 2048), storage.growth);
        for (Snapshot snapshot : recorded) {
            assertEquals(snapshot.value(), snapshot.allocation()[snapshot.offset()]);
        }
    }

    @Test
    void reusesSubmitSlotOnlyAfterItsPreviousOwnerCompletes() {
        VulkanStorageUploadRing ring = new VulkanStorageUploadRing(3, 64);
        IntConsumer noGrowth = capacity -> fail("Unexpected growth");
        assertEquals(128, ring.beginSnapshot(2, 0, noGrowth));
        assertEquals(0, ring.beginSnapshot(3, 0, noGrowth));
        assertEquals(64, ring.beginSnapshot(4, 1, noGrowth));

        assertThrows(IllegalStateException.class, () -> ring.beginSnapshot(5, 1, noGrowth));
        assertEquals(128, ring.beginSnapshot(5, 2, noGrowth));
        assertEquals(129, ring.beginSnapshot(5, 2, noGrowth));
    }

    @Test
    void retainsExpandedCapacityAcrossSubmitWraparound() {
        VulkanStorageUploadRing ring = new VulkanStorageUploadRing(3, 64);
        Storage storage = new Storage();
        for (long submit = 2; submit < 30; submit++) {
            for (int upload = 0; upload < 100; upload++) {
                long offset = ring.beginSnapshot(submit, submit - 2, storage);
                assertTrue(offset >= 0 && offset < storage.current.length);
            }
        }
        assertEquals(List.of(128), storage.growth);
    }

    @Test
    void failedGrowthCanBeRetriedWithoutAdvancingTheSnapshot() {
        VulkanStorageUploadRing ring = new VulkanStorageUploadRing(3, 64);
        Storage storage = new Storage();
        for (int i = 0; i < 64; i++) ring.beginSnapshot(2, 0, storage);
        long[] original = storage.current;

        assertThrows(IllegalStateException.class, () -> ring.beginSnapshot(2, 0, capacity -> {
            throw new IllegalStateException("Allocation failed");
        }));
        assertSame(original, storage.current);
        assertEquals(320, ring.beginSnapshot(2, 0, storage));
        assertEquals(321, ring.beginSnapshot(2, 0, storage));
        assertEquals(List.of(128), storage.growth);
    }

    @Test
    void invalidInitialSubmissionDoesNotClaimSlotOrAdvanceCursor() {
        VulkanStorageUploadRing ring = new VulkanStorageUploadRing(3, 2);
        IntConsumer noGrowth = capacity -> fail("Unexpected growth");
        assertThrows(IllegalArgumentException.class,
                () -> ring.beginSnapshot(Long.MIN_VALUE, Long.MIN_VALUE, noGrowth));
        assertThrows(IllegalArgumentException.class, () -> ring.beginSnapshot(-1, -2, noGrowth));
        assertThrows(IllegalArgumentException.class, () -> ring.beginSnapshot(2, 3, noGrowth));
        assertFalse(ring.hasSnapshot());
        assertEquals(4, ring.beginSnapshot(2, 0, noGrowth));
        assertEquals(5, ring.beginSnapshot(2, 0, noGrowth));
    }

    @Test
    void rejectsRegressedSubmissionEvenWhenItsSlotWasNeverUsed() {
        VulkanStorageUploadRing ring = new VulkanStorageUploadRing(3, 2);
        IntConsumer noGrowth = capacity -> fail("Unexpected growth");
        assertEquals(4, ring.beginSnapshot(5, 2, noGrowth));
        assertThrows(IllegalStateException.class, () -> ring.beginSnapshot(4, 2, noGrowth));
        assertEquals(5, ring.beginSnapshot(5, 2, noGrowth));
        // Submission 7 shares the unused slot that the rejected submission 4 would have claimed.
        assertEquals(2, ring.beginSnapshot(7, 3, noGrowth));
    }

    @Test
    void completedCurrentSubmissionCannotTriggerGrowth() {
        VulkanStorageUploadRing ring = new VulkanStorageUploadRing(3, 1);
        IntConsumer noGrowth = capacity -> fail("Unexpected growth");
        assertEquals(2, ring.beginSnapshot(2, 0, noGrowth));
        assertThrows(IllegalArgumentException.class, () -> ring.beginSnapshot(2, 2, noGrowth));
        assertEquals(0, ring.beginSnapshot(3, 2, noGrowth));
    }

    @Test
    void partialUploadRequiresExistingSnapshotWithoutReservingAnotherSlot() {
        VulkanStorageUploadRing ring = new VulkanStorageUploadRing(3, 2);
        IntConsumer noGrowth = capacity -> fail("Unexpected growth");
        assertThrows(IllegalStateException.class, () -> ring.requireCurrentSnapshot(2, 0));
        assertFalse(ring.hasSnapshot());
        assertEquals(4, ring.beginSnapshot(2, 0, noGrowth));
        ring.requireCurrentSnapshot(2, 0);
        ring.requireCurrentSnapshot(2, 0);
        assertEquals(5, ring.beginSnapshot(2, 0, noGrowth));
    }

    @Test
    void partialUploadCannotMutatePreviousSubmissionEvenAfterCompletion() {
        VulkanStorageUploadRing ring = new VulkanStorageUploadRing(3, 2);
        IntConsumer noGrowth = capacity -> fail("Unexpected growth");
        assertEquals(4, ring.beginSnapshot(2, 0, noGrowth));
        assertThrows(IllegalStateException.class, () -> ring.requireCurrentSnapshot(3, 1));
        assertThrows(IllegalStateException.class, () -> ring.requireCurrentSnapshot(3, 2));
        // Rejected continuations must not claim submission 3 or advance its cursor.
        assertEquals(0, ring.beginSnapshot(3, 2, noGrowth));
        ring.requireCurrentSnapshot(3, 2);
        assertEquals(1, ring.beginSnapshot(3, 2, noGrowth));
    }

    @Test
    void partialUploadRejectsInvalidOrRegressedGeneration() {
        VulkanStorageUploadRing ring = new VulkanStorageUploadRing(3, 2);
        IntConsumer noGrowth = capacity -> fail("Unexpected growth");
        assertEquals(4, ring.beginSnapshot(5, 2, noGrowth));
        assertThrows(IllegalArgumentException.class, () -> ring.requireCurrentSnapshot(5, 5));
        assertThrows(IllegalArgumentException.class, () -> ring.requireCurrentSnapshot(-1, -2));
        assertThrows(IllegalStateException.class, () -> ring.requireCurrentSnapshot(4, 2));
        ring.requireCurrentSnapshot(5, 2);
        assertEquals(5, ring.beginSnapshot(5, 2, noGrowth));
    }

    @Test
    void gpuOwnedSelectionIsStableAndDoesNotReserveSnapshots() {
        VulkanStorageUploadRing ring = new VulkanStorageUploadRing(3, 1);
        assertEquals(2, ring.selectSubmissionSlot(2, 0));
        assertEquals(2, ring.selectSubmissionSlot(2, 1));
        assertFalse(ring.hasSnapshot());
        assertThrows(IllegalStateException.class, () -> ring.requireCurrentSnapshot(2, 1));
        assertEquals(0, ring.selectSubmissionSlot(3, 1));
        assertEquals(1, ring.selectSubmissionSlot(4, 1));
        assertThrows(IllegalStateException.class, () -> ring.selectSubmissionSlot(5, 1));
        assertEquals(1, ring.selectSubmissionSlot(4, 1));
        assertEquals(2, ring.selectSubmissionSlot(5, 2));
        assertFalse(ring.hasSnapshot());
    }

    @Test
    void gpuOwnedSelectionRejectsInvalidAndRegressedGenerations() {
        VulkanStorageUploadRing ring = new VulkanStorageUploadRing(3, 1);
        assertThrows(IllegalArgumentException.class, () -> ring.selectSubmissionSlot(-1, -2));
        assertThrows(IllegalArgumentException.class, () -> ring.selectSubmissionSlot(2, 2));
        assertEquals(2, ring.selectSubmissionSlot(5, 2));
        assertThrows(IllegalStateException.class, () -> ring.selectSubmissionSlot(4, 2));
        assertThrows(IllegalArgumentException.class, () -> ring.selectSubmissionSlot(5, 5));
        assertEquals(2, ring.selectSubmissionSlot(5, 3));
        assertEquals(1, ring.selectSubmissionSlot(7, 4));
    }

    @Test
    void selectingSlotDoesNotResetExistingSnapshotCursor() {
        VulkanStorageUploadRing ring = new VulkanStorageUploadRing(3, 2);
        IntConsumer noGrowth = capacity -> fail("Unexpected growth");
        assertEquals(2, ring.selectSubmissionSlot(2, 0));
        assertFalse(ring.hasSnapshot());
        assertEquals(4, ring.beginSnapshot(2, 0, noGrowth));
        assertEquals(2, ring.selectSubmissionSlot(2, 0));
        assertTrue(ring.hasSnapshot());
        ring.requireCurrentSnapshot(2, 0);
        assertEquals(5, ring.beginSnapshot(2, 0, noGrowth));
        assertEquals(0, ring.selectSubmissionSlot(3, 2));
        assertFalse(ring.hasSnapshot());
        assertThrows(IllegalStateException.class, () -> ring.requireCurrentSnapshot(3, 2));
        assertEquals(0, ring.beginSnapshot(3, 2, noGrowth));
    }

    private static final class Storage implements IntConsumer {
        private long[] current = new long[3 * 64];
        private final List<Integer> growth = new ArrayList<>();

        @Override
        public void accept(int uploadsPerSubmit) {
            current = new long[3 * uploadsPerSubmit];
            growth.add(uploadsPerSubmit);
        }
    }

    private record Snapshot(long[] allocation, int offset, long value) { }
}
