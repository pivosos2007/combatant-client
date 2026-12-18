/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.backend.vulkan;

import java.util.Arrays;
import java.util.function.IntConsumer;

/**
 * Tracks storage slots owned by monotonically increasing Vulkan submissions.
 * A submit slot is reused only after its previous owner has completed. CPU snapshot
 * storage may reserve multiple snapshots per submission; GPU-owned storage selects
 * the submit slot itself without reserving upload snapshots.
 *
 * <p>One ring belongs to one command-encoder submission sequence. The render thread owns
 * its state; the ring neither polls GPU completion nor allocates native storage.
 */
final class VulkanStorageUploadRing {
    private final long[] owners;
    private int uploadsPerSubmit;
    private long activeSubmit = Long.MIN_VALUE;
    private int cursor;

    /**
     * Creates an empty ring with the specified submit slots and initial snapshots per slot.
     *
     * @param submitSlots number of submission generations that can own separate slots
     * @param uploadsPerSubmit initial snapshot capacity per submit slot
     * @throws IllegalArgumentException if either capacity is nonpositive
     */
    VulkanStorageUploadRing(int submitSlots, int uploadsPerSubmit) {
        if (submitSlots <= 0 || uploadsPerSubmit <= 0) throw new IllegalArgumentException("Ring capacity must be positive");
        this.owners = new long[submitSlots];
        Arrays.fill(owners, Long.MIN_VALUE);
        this.uploadsPerSubmit = uploadsPerSubmit;
    }

    /** Returns whether a snapshot has been reserved in the selected submission, not whether it has been uploaded. */
    boolean hasSnapshot() {
        return cursor != 0;
    }

    /**
     * Checks that an existing snapshot can receive a partial upload in the current submission.
     * This operation neither reserves a slot nor changes the cursor. Completion of the snapshot's
     * original submission does not make it the current recording snapshot.
     *
     * @param submit current recording submission index
     * @param completedSubmit most recent observed completed submission
     * @throws IllegalArgumentException if the recording submission is negative or already completed
     * @throws IllegalStateException if no snapshot belongs to the current recording submission
     */
    void requireCurrentSnapshot(long submit, long completedSubmit) {
        validateSubmission(submit, completedSubmit);
        if (submit != activeSubmit || !hasSnapshot()) {
            throw new IllegalStateException("Partial storage upload requires a snapshot in the current submission: previous="
                    + activeSubmit + " current=" + submit);
        }
    }

    private void validateSubmission(long submit, long completedSubmit) {
        if (submit < 0 || completedSubmit >= submit)
            throw new IllegalArgumentException("Invalid storage recording submission: current="
                    + submit + " completed=" + completedSubmit);
        if (submit < activeSubmit)
            throw new IllegalStateException("Storage recording submission regressed: previous="
                    + activeSubmit + " current=" + submit);
    }

    /**
     * Selects the modulo-indexed slot for the current submission without reserving a CPU
     * snapshot. Repeated selection in the same submission retains its owner and cursor.
     * A rejected selection leaves both unchanged.
     *
     * @param submit nonnegative current recording submission index
     * @param completedSubmit most recent observed completed submission, strictly less than {@code submit}
     * @return the zero-based submission slot, before applying any snapshot capacity or byte stride
     * @throws IllegalArgumentException if the recording submission is negative or already completed
     * @throws IllegalStateException if the submission regresses or its slot is still in flight
     */
    int selectSubmissionSlot(long submit, long completedSubmit) {
        validateSubmission(submit, completedSubmit);
        int slot = Math.floorMod(submit, owners.length);
        if (submit != activeSubmit) {
            long previous = owners[slot];
            if (previous > completedSubmit) {
                throw new IllegalStateException("Storage buffer submit ring would overwrite in-flight data: slot="
                        + slot + " owner=" + previous + " completed=" + completedSubmit + " current=" + submit);
            }
            owners[slot] = submit;
            activeSubmit = submit;
            cursor = 0;
        }
        return slot;
    }

    /**
     * Reserves the next snapshot in the current recording submission. On a new submission,
     * its modulo-selected slot must no longer be owned by unfinished work.
     *
     * <p>When capacity is exhausted, {@code growStorage} must publish the replacement
     * allocation and keep earlier allocations alive for recorded descriptors. If the callback
     * throws, the ring does not advance its capacity or cursor; external side effects remain
     * the callback's responsibility.
     *
     * @param submit nonnegative current recording submission index
     * @param completedSubmit most recent observed completed submission, strictly less than {@code submit};
     *                        a negative value can represent no known completion
     * @param growStorage callback accepting the new per-submit capacity when growth is required
     * @return the snapshot index in the current allocation, before applying the byte stride
     * @throws IllegalArgumentException if the recording submission is negative or already completed
     * @throws IllegalStateException if the submission regresses or its slot is still in flight
     * @throws ArithmeticException if the per-submit capacity cannot be doubled
     */
    long beginSnapshot(long submit, long completedSubmit, IntConsumer growStorage) {
        int slot = selectSubmissionSlot(submit, completedSubmit);
        if (cursor == uploadsPerSubmit) {
            int capacity = Math.multiplyExact(uploadsPerSubmit, 2);
            // The callback must retain the previous allocation for already-recorded descriptors.
            growStorage.accept(capacity);
            uploadsPerSubmit = capacity;
        }
        return (long) slot * uploadsPerSubmit + cursor++;
    }
}
