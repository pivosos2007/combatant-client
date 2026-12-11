/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptPacket.*;
import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptResultPacket.*;
import static org.junit.jupiter.api.Assertions.*;

class UiScriptNativeMemoryTest {
    private static ByteBuffer packet(long base, long revision) {
        var b = ByteBuffer.allocateDirect(65536).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(MAGIC).putShort((short) VERSION).putShort((short) RESULT_SCHEMA);
        b.putInt(0).putInt(1).putLong(1).putLong(2).putLong(base).putLong(revision);
        b.putInt(HEADER_BYTES).putInt(0).putLong(0);
        return b;
    }

    private static void text(ByteBuffer b, String value) {
        b.put((byte) STRING).putInt(value.length());
        for (int i = 0; i < value.length(); i++) b.putChar(value.charAt(i));
    }

    private static void node(ByteBuffer b, int handle, boolean define) {
        b.put((byte) (define ? DEFINE_NODE : INSTANTIATE_NODE)).putInt(1).putInt(handle);
        if (define) b.putInt(3).put((byte) 1).put((byte) 2).put((byte) 6);
    }

    private static void fields(ByteBuffer b, String key, int number) {
        text(b, "panel"); text(b, key);
        b.put((byte) RECORD).putInt(1).putInt(1).putChar('n').put((byte) I32).putInt(number);
    }

    private static UiScriptRenderResult read(UiScriptResultPacket reader, Templates state, ByteBuffer b, long revision) {
        int size = b.position();
        b.putInt(8, size).putInt(52, size - HEADER_BYTES).position(0);
        return reader.read(b, 1, 2, state.revision(), revision, state, false);
    }

    private static void invariants(MemorySnapshot snapshot) {
        var nativeMemory = snapshot.nativeMemory();
        assertEquals(nativeMemory.reservedBytes(), nativeMemory.metadataReservedBytes() + nativeMemory.pageReservedBytes());
        assertTrue(nativeMemory.peakReservedBytes() >= nativeMemory.reservedBytes());
        assertTrue(nativeMemory.pagePrefixBytes() >= snapshot.livePayloadBytes());
        assertTrue(nativeMemory.pageTailBytes() >= 0);
        assertEquals(0, nativeMemory.sharedReservedBytes()); // completed transaction boundary
        assertEquals(0, snapshot.ownerPinnedBytes());
        assertTrue(snapshot.reusableStagingMetadataBytes() <= nativeMemory.metadataReservedBytes());
        assertTrue(snapshot.liveKeyBytes() <= snapshot.keyHighWaterBytes());
        assertTrue(snapshot.liveRecordBytes() <= nativeMemory.graphTableBytes());
    }

    @Test
    void allocationPeakIncludesOverlappingArenasAndFailedAllocationDoesNotCharge() {
        var memory = new UiScriptNativeMemory();
        var old = memory.open(UiScriptNativeMemory.Kind.GRAPH_TABLES);
        try (old; var replacement = memory.open(UiScriptNativeMemory.Kind.GRAPH_TABLES)) {
            old.allocate(8192, 8);
            replacement.allocate(16384, 8);
            assertEquals(24576, memory.snapshot().reservedBytes());
            assertEquals(24576, memory.snapshot().peakReservedBytes());
            assertThrows(IllegalArgumentException.class, () -> replacement.allocate(32, 3));
            assertEquals(2, memory.snapshot().allocations());
            old.close();
            assertEquals(16384, memory.snapshot().reservedBytes());
            assertEquals(24576, memory.snapshot().peakReservedBytes());
        }
        assertEquals(0, memory.snapshot().reservedBytes());
        assertEquals(2, memory.snapshot().releases());
    }

    @Test
    void sharedPagesCountOnceAndStableRootDoesNotAllocate() {
        var reader = new UiScriptResultPacket();
        try (var state = new Templates()) {
            var first = packet(0, 1);
            node(first, 1, true); fields(first, "root", 1);
            read(reader, state, first, 1);
            var initial = state.memorySnapshot();
            invariants(initial);
            assertEquals(8192, initial.nativeMemory().graphTableBytes());
            assertEquals(4096, initial.nativeMemory().graphKeyBytes());
            assertEquals(4096, initial.nativeMemory().valueHeaderBytes());
            assertEquals(1024, initial.nativeMemory().valueIndexBytes());
            assertEquals(4096, initial.nativeMemory().valuePageBytes());
            assertEquals(0, initial.nativeMemory().subtreePageBytes());
            assertEquals(21504, initial.nativeMemory().reservedBytes());
            assertEquals(40, initial.logicalHandleBytes());
            assertEquals(8, initial.liveKeyBytes());
            assertEquals(84, initial.liveSlotHeaderBytes());

            var warm = packet(1, 2);
            node(warm, 1, false);
            for (int i = 0; i < 3; i++) warm.put((byte) REUSE_SLOT);
            var original = read(reader, state, warm, 2).root();
            var warmed = state.memorySnapshot();
            invariants(warmed);
            assertEquals(4096, warmed.nativeMemory().valuePageBytes());
            assertEquals(4096, warmed.nativeMemory().peakSharedReservedBytes());
            assertEquals(16384, warmed.nativeMemory().subtreePageBytes());
            assertEquals(43008, warmed.nativeMemory().reservedBytes());
            assertEquals(5120, warmed.reusableStagingMetadataBytes());

            var stable = packet(2, 3); stable.put((byte) REUSE_SUBTREE).putInt(1);
            assertSame(original, read(reader, state, stable, 3).root());
            assertEquals(warmed, state.memorySnapshot());

            var changed = packet(3, 4);
            node(changed, 1, false); changed.put((byte) REUSE_SLOT).put((byte) REUSE_SLOT);
            changed.put((byte) RECORD).putInt(1).putInt(1).putChar('n').put((byte) I32).putInt(2);
            read(reader, state, changed, 4);
            var updated = state.memorySnapshot();
            invariants(updated);
            assertEquals(8192, updated.nativeMemory().valuePageBytes());
            assertEquals(16, updated.nativeMemory().pagePrefixBytes() - updated.livePayloadBytes());
            assertEquals(1, original.props().get("n"));
            state.clear();
            var cleared = state.memorySnapshot();
            assertEquals(0, cleared.nativeMemory().reservedBytes());
            assertEquals(0, cleared.nativeMemory().pagePrefixBytes());
            assertEquals(0, cleared.bankReferenceSlots());
            assertEquals(cleared.nativeMemory().allocations(), cleared.nativeMemory().releases());
            assertEquals(updated.nativeMemory().peakReservedBytes(), cleared.nativeMemory().peakReservedBytes());
            assertEquals(1, original.props().get("n"));
            state.close();
            assertEquals(cleared, state.memorySnapshot());
        }
    }

    @Test
    void rejectedResetAccountsForGrowthWithoutPublishingCandidateLogicalSizes() {
        var reader = new UiScriptResultPacket();
        try (var state = new Templates(); var independent = new Templates()) {
            var first = packet(0, 1); node(first, 1, true); fields(first, "root", 1);
            var original = read(reader, state, first, 1).root();
            var before = state.memorySnapshot();
            var rejected = packet(0, 2); rejected.put((byte) ARRAY).putInt(150);
            for (int handle = 1; handle <= 150; handle++) {
                node(rejected, handle, handle == 1); fields(rejected, "key-" + handle, handle);
            }
            rejected.put((byte) NULL); // trailing bytes force rollback after actual growth
            assertThrows(DecodeFailure.class, () -> read(reader, state, rejected, 2));
            var after = state.memorySnapshot();
            invariants(after);
            assertEquals(1, state.revision());
            assertEquals(before.logicalHandleBytes(), after.logicalHandleBytes());
            assertEquals(before.logicalSlotBytes(), after.logicalSlotBytes());
            assertEquals(before.livePayloadBytes(), after.livePayloadBytes());
            assertEquals(before.nativeMemory().pagePrefixBytes(), after.nativeMemory().pagePrefixBytes());
            assertTrue(after.nativeMemory().growthCopiedBytes() >= (64L + 128) * (56 + 64));
            assertTrue(after.nativeMemory().peakReservedBytes() > after.nativeMemory().reservedBytes());
            assertTrue(after.reusableStagingMetadataBytes() > 0);
            assertEquals(0, independent.memorySnapshot().nativeMemory().reservedBytes());
            assertEquals(0, independent.memorySnapshot().nativeMemory().peakReservedBytes());
            var recovery = packet(1, 3); node(recovery, 1, false);
            for (int i = 0; i < 3; i++) recovery.put((byte) REUSE_SLOT);
            assertSame(original, read(reader, state, recovery, 3).root());
            state.close();
            assertEquals(0, state.memorySnapshot().nativeMemory().reservedBytes());
            assertEquals(state.memorySnapshot().nativeMemory().allocations(), state.memorySnapshot().nativeMemory().releases());
        }
    }

    @Test
    void fragmentCarrySharesBothPageKindsWithoutChargingAnotherAllocation() {
        var reader = new UiScriptResultPacket();
        try (var state = new Templates()) {
            var first = packet(0, 1);
            first.put((byte) ARRAY).putInt(1);
            node(first, 1, true); fields(first, "child", 7);
            read(reader, state, first, 1);
            var warm = packet(1, 2);
            warm.put((byte) ARRAY).putInt(1);
            node(warm, 1, false);
            for (int i = 0; i < 3; i++) warm.put((byte) REUSE_SLOT);
            var original = read(reader, state, warm, 2).root().children().getFirst();
            var before = state.memorySnapshot();
            for (long revision = 3; revision <= 20; revision++) {
                var carry = packet(revision - 1, revision);
                carry.put((byte) ARRAY).putInt(1).put((byte) REUSE_SUBTREE).putInt(1);
                assertSame(original, read(reader, state, carry, revision).root().children().getFirst());
                var after = state.memorySnapshot();
                invariants(after);
                assertEquals(20480, after.nativeMemory().peakSharedReservedBytes());
                assertEquals(before.nativeMemory().reservedBytes(), after.nativeMemory().reservedBytes());
                assertEquals(before.nativeMemory().allocations(), after.nativeMemory().allocations());
                assertEquals(before.nativeMemory().pagePrefixBytes(), after.nativeMemory().pagePrefixBytes());
            }
        }
    }

    @Test
    void keyChurnAccountsForDeadRangesAndCompactionAcrossRevisions() {
        var reader = new UiScriptResultPacket();
        try (var state = new Templates()) {
            String padding = "x".repeat(3000);
            for (int revision = 1; revision <= 100; revision++) {
                String key = padding + revision;
                var b = packet(revision - 1, revision);
                node(b, revision, revision == 1); fields(b, key, revision);
                assertEquals(key, read(reader, state, b, revision).root().key());
                var snapshot = state.memorySnapshot();
                invariants(snapshot);
                assertEquals(key.length() * 2L, snapshot.liveKeyBytes());
                assertEquals(56, snapshot.liveRecordBytes());
                assertEquals(key.length() * 2 + 32, snapshot.logicalHandleBytes());
                assertEquals(1, state.handleCount());
            }
            var snapshot = state.memorySnapshot();
            assertTrue(snapshot.nativeMemory().compactionCopiedBytes() > 0);
            assertTrue(snapshot.nativeMemory().growthCopiedBytes() > 0);
            assertTrue(snapshot.keyHighWaterBytes() > snapshot.liveKeyBytes());
            state.close();
            assertEquals(0, state.memorySnapshot().nativeMemory().reservedBytes());
            assertEquals(state.memorySnapshot().nativeMemory().allocations(), state.memorySnapshot().nativeMemory().releases());
        }
    }

    @Test
    void explicitTrimPreservesRetainedGraphAndReleasesOversizedBanks() {
        var reader = new UiScriptResultPacket();
        try (var state = new Templates()) {
            var first = packet(0, 1); first.put((byte) ARRAY).putInt(512);
            for (int h = 1; h <= 512; h++) {
                node(first, h, h == 1); fields(first, "key-" + h, h);
            }
            var initial = read(reader, state, first, 1).root().children().getFirst();
            var reduced = packet(1, 2); node(reduced, 1, false);
            for (int i = 0; i < 3; i++) reduced.put((byte) REUSE_SLOT);
            assertSame(initial, read(reader, state, reduced, 2).root());
            var before = state.memorySnapshot();
            long released = state.trim();
            var after = state.memorySnapshot();
            assertTrue(released > 65536);
            assertEquals(released, before.nativeMemory().reservedBytes() - after.nativeMemory().reservedBytes());
            assertEquals(8192, after.nativeMemory().graphTableBytes());
            assertEquals(0, after.reusableStagingMetadataBytes());
            assertEquals(1, after.trimPasses());
            assertEquals(0, after.trimFailures());
            assertEquals(released, after.trimReleasedBytes());
            assertEquals(before.livePayloadBytes(), after.livePayloadBytes());
            assertEquals(2, state.revision());
            invariants(after);
            var invalid = packet(2, 3); invalid.put((byte) REUSE_SUBTREE).putInt(1).put((byte) NULL);
            assertThrows(DecodeFailure.class, () -> read(reader, state, invalid, 3));
            assertEquals(2, state.revision());
            var stable = packet(2, 4); stable.put((byte) REUSE_SUBTREE).putInt(1);
            assertSame(initial, read(reader, state, stable, 4).root());
            assertEquals(0, state.trim());
            state.close();
            assertEquals(0, state.memorySnapshot().nativeMemory().reservedBytes());
            assertEquals(1, initial.props().get("n"));
        }
    }

    @Test
    void automaticTrimWaitsForRepeatedSmallReads() {
        var reader = new UiScriptResultPacket();
        try (var state = new Templates()) {
            var first = packet(0, 1); first.put((byte) ARRAY).putInt(512);
            for (int h = 1; h <= 512; h++) {
                node(first, h, h == 1); fields(first, "key-" + h, h);
            }
            read(reader, state, first, 1);
            var reduced = packet(1, 2); node(reduced, 1, false);
            for (int i = 0; i < 3; i++) reduced.put((byte) REUSE_SLOT);
            var original = read(reader, state, reduced, 2).root();
            for (long revision = 3; revision <= 10; revision++) {
                var stable = packet(revision - 1, revision); stable.put((byte) REUSE_SUBTREE).putInt(1);
                assertSame(original, read(reader, state, stable, revision).root());
                assertEquals(revision == 10 ? 1 : 0, state.memorySnapshot().trimPasses());
            }
            assertEquals(8192, state.memorySnapshot().nativeMemory().graphTableBytes());
            assertTrue(state.memorySnapshot().trimReleasedBytes() > 65536);
        }
    }

    @Test
    void sparseValuePagesCompactWithoutChangingSlotsOrSubtreeAddresses() {
        var reader = new UiScriptResultPacket();
        try (var state = new Templates()) {
            var first = ByteBuffer.allocateDirect(256 * 1024).order(ByteOrder.LITTLE_ENDIAN);
            first.put(packet(0, 1).flip()).put((byte) ARRAY).putInt(32);
            for (int h = 1; h <= 32; h++) {
                node(first, h, h == 1); text(first, "panel"); text(first, "key-" + h);
                first.put((byte) RECORD).putInt(1).putInt(1).putChar('n');
                text(first, "x".repeat(1500));
            }
            read(reader, state, first, 1);
            var changed = packet(1, 2); changed.put((byte) ARRAY).putInt(32);
            for (int h = 1; h <= 32; h++) {
                node(changed, h, false); changed.put((byte) REUSE_SLOT).put((byte) REUSE_SLOT);
                changed.put((byte) RECORD).putInt(1).putInt(1).putChar('n').put((byte) I32).putInt(h);
            }
            var original = read(reader, state, changed, 2).root();
            var before = state.memorySnapshot();
            assertTrue(before.nativeMemory().valuePageBytes() >= 32 * 4096L);
            assertTrue(state.trim() > 100 * 1024L);
            var after = state.memorySnapshot();
            assertEquals(4096, after.nativeMemory().valuePageBytes());
            assertEquals(before.logicalSlotBytes(), after.logicalSlotBytes());
            assertEquals(before.logicalSubtreeBytes(), after.logicalSubtreeBytes());
            assertTrue(after.nativeMemory().compactionCopiedBytes() > before.nativeMemory().compactionCopiedBytes());
            invariants(after);
            var stable = packet(2, 3); stable.put((byte) ARRAY).putInt(32).put((byte) REUSE_CHILD_RUN).putInt(1).putInt(32);
            var recovered = read(reader, state, stable, 3).root();
            for (int i = 0; i < 32; i++) {
                assertSame(original.children().get(i), recovered.children().get(i));
                assertEquals(i + 1, recovered.children().get(i).props().get("n"));
            }
            var slots = packet(3, 4); slots.put((byte) ARRAY).putInt(32);
            for (int h = 1; h <= 32; h++) {
                node(slots, h, false);
                for (int i = 0; i < 3; i++) slots.put((byte) REUSE_SLOT);
            }
            var next = read(reader, state, slots, 4).root();
            for (int i = 0; i < 32; i++) assertSame(original.children().get(i), next.children().get(i));
        }
    }

    @Test
    void admissionChargesPendingAndOverlappingStorageAndReturnsFailedReservations() {
        var budget = new UiScriptMemoryAdmission(24576);
        var first = new UiScriptNativeMemory(budget);
        var second = new UiScriptNativeMemory(budget);
        budget.reserve(4096);
        assertEquals(4096, budget.snapshot().pendingBytes());
        assertEquals(0, budget.snapshot().reservedBytes());
        budget.cancel(4096);
        try (var a = first.open(UiScriptNativeMemory.Kind.GRAPH_TABLES);
             var b = second.open(UiScriptNativeMemory.Kind.GRAPH_KEYS)) {
            a.allocate(8192, 8);
            b.allocate(16384, 8);
            assertEquals(24576, budget.snapshot().chargedBytes());
            assertEquals(24576, budget.snapshot().peakChargedBytes());
            assertEquals(24576, budget.snapshot().peakConfirmedBytes());
            assertThrows(UiScriptMemoryAdmission.Denied.class, () -> b.allocate(1, 1));
            assertEquals(1, budget.snapshot().denials());
            assertEquals(1, budget.pressureEpoch());
            assertEquals(0, budget.snapshot().pendingBytes());
            a.close();
            assertThrows(IllegalArgumentException.class, () -> b.allocate(32, 3));
            assertEquals(0, budget.snapshot().pendingBytes());
            assertEquals(16384, budget.snapshot().reservedBytes());
            assertEquals(1, second.snapshot().allocations());
            assertTrue(budget.releaseEpoch() > 0);
        }
        assertEquals(0, budget.snapshot().chargedBytes());
        assertEquals(24576, budget.snapshot().peakChargedBytes());
    }

    @Test
    void simultaneousLanesCannotOversubscribeSharedAdmission() throws Exception {
        var budget = new UiScriptMemoryAdmission(65536);
        var start = new java.util.concurrent.CountDownLatch(1);
        var decided = new java.util.concurrent.CountDownLatch(2);
        var success = new java.util.concurrent.atomic.AtomicInteger();
        var denied = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.Callable<Void> job = () -> {
            var memory = new UiScriptNativeMemory(budget);
            try (var storage = memory.open(UiScriptNativeMemory.Kind.VALUE_PAGES)) {
                if (!start.await(5, java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("start timeout");
                try {
                    storage.allocate(49152, 8);
                    success.incrementAndGet();
                } catch (UiScriptMemoryAdmission.Denied failure) {
                    denied.incrementAndGet();
                } finally {
                    decided.countDown();
                }
                if (!decided.await(5, java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("decision timeout");
            }
            return null;
        };
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first = executor.submit(job);
            var second = executor.submit(job);
            start.countDown();
            first.get(10, java.util.concurrent.TimeUnit.SECONDS);
            second.get(10, java.util.concurrent.TimeUnit.SECONDS);
        }
        assertEquals(1, success.get());
        assertEquals(1, denied.get());
        assertEquals(49152, budget.snapshot().peakChargedBytes());
        assertEquals(0, budget.snapshot().chargedBytes());
        assertEquals(0, budget.snapshot().pendingBytes());
    }

    @Test
    void deniedCandidateKeepsOtherInstanceAndRecoversAfterRelease() {
        var budget = new UiScriptMemoryAdmission(49152);
        var reader = new UiScriptResultPacket();
        try (var a = new Templates(budget); var b = new Templates(budget)) {
            var first = packet(0, 1); node(first, 1, true); fields(first, "first", 7);
            read(reader, a, first, 1);
            var warm = packet(1, 2); node(warm, 1, false);
            for (int i = 0; i < 3; i++) warm.put((byte) REUSE_SLOT);
            var original = read(reader, a, warm, 2).root();
            long before = budget.snapshot().reservedBytes();
            var candidate = packet(0, 1); node(candidate, 1, true); fields(candidate, "second", 8);
            assertThrows(UiScriptMemoryAdmission.Denied.class, () -> read(reader, b, candidate, 1));
            assertEquals(0, b.revision());
            assertEquals(0, b.memorySnapshot().nativeMemory().reservedBytes());
            assertEquals(before, budget.snapshot().reservedBytes());
            assertEquals(0, budget.snapshot().pendingBytes());
            var stable = packet(2, 3); stable.put((byte) REUSE_SUBTREE).putInt(1);
            assertSame(original, read(reader, a, stable, 3).root());
            assertEquals(1, a.memorySnapshot().trimPasses());
            assertTrue(budget.snapshot().reservedBytes() < before);
            a.close();
            assertEquals(0, budget.snapshot().reservedBytes());
            var retry = packet(0, 2); node(retry, 1, true); fields(retry, "second", 8);
            assertEquals("second", read(reader, b, retry, 2).root().key());
            assertEquals(7, original.props().get("n"));
            assertTrue(budget.snapshot().peakChargedBytes() <= budget.snapshot().limitBytes());
        }
        assertEquals(0, budget.snapshot().chargedBytes());
    }

    @Test
    void deniedGrowthRollsBackRetainedGraphAndCanRetry() {
        var budget = new UiScriptMemoryAdmission(65536);
        var reader = new UiScriptResultPacket();
        try (var state = new Templates(budget)) {
            var first = packet(0, 1); node(first, 1, true); fields(first, "root", 1);
            read(reader, state, first, 1);
            var warm = packet(1, 2); node(warm, 1, false);
            for (int i = 0; i < 3; i++) warm.put((byte) REUSE_SLOT);
            var original = read(reader, state, warm, 2).root();
            var large = packet(2, 3); large.put((byte) ARRAY).putInt(128);
            for (int h = 1; h <= 128; h++) {
                node(large, h, false); fields(large, h == 1 ? "root" : "key-" + h, h + 100);
            }
            assertThrows(UiScriptMemoryAdmission.Denied.class, () -> read(reader, state, large, 3));
            assertEquals(2, state.revision());
            assertEquals(1, state.handleCount());
            assertEquals(0, budget.snapshot().pendingBytes());
            assertEquals(0, state.memorySnapshot().reusableStagingMetadataBytes());
            var stable = packet(2, 4); stable.put((byte) REUSE_SUBTREE).putInt(1);
            assertSame(original, read(reader, state, stable, 4).root());
            assertEquals(1, original.props().get("n"));
            assertEquals(4, state.revision());
            invariants(state.memorySnapshot());
        }
        assertEquals(0, budget.snapshot().chargedBytes());
    }

    @Test
    void admissionRetryIsBoundedAndReleaseCannotCauseFrameRateRetries() {
        long start = 10_000_000_000L;
        assertTrue(UiScriptMemoryAdmission.retryDeferred(start, start, 1, false));
        assertTrue(UiScriptMemoryAdmission.retryDeferred(start + 249_999_999L, start, 6, true));
        assertFalse(UiScriptMemoryAdmission.retryDeferred(start + 250_000_000L, start, 6, true));
        assertTrue(UiScriptMemoryAdmission.retryDeferred(start + 499_999_999L, start, 2, false));
        assertFalse(UiScriptMemoryAdmission.retryDeferred(start + 500_000_000L, start, 2, false));
        assertTrue(UiScriptMemoryAdmission.retryDeferred(start + 7_999_999_999L, start, 100, false));
        assertFalse(UiScriptMemoryAdmission.retryDeferred(start + 8_000_000_000L, start, 100, false));
        long nearWrap = Long.MAX_VALUE - 100;
        assertTrue(UiScriptMemoryAdmission.retryDeferred(nearWrap + 249_999_999L, nearWrap, 1, false));
        assertFalse(UiScriptMemoryAdmission.retryDeferred(nearWrap + 250_000_000L, nearWrap, 1, false));
    }

}
