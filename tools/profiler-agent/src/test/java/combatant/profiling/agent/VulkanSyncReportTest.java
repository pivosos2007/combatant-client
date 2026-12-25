/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.profiling.agent;

import java.util.List;
import java.nio.file.Files;
import java.nio.file.Path;
import jdk.jfr.Event;
import jdk.jfr.Name;
import jdk.jfr.Recording;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VulkanSyncReportTest {
    private static VulkanSyncReport.Op op(long sequence, long queue, String operation, String type,
                                          long lifetime, long prior, long value, boolean any) {
        return new VulkanSyncReport.Op(1, sequence, sequence, 2, queue, 0, 0, 1, sequence, 0,
                sequence * 10, sequence * 10 + 5, 1, 0, operation, 42, lifetime, type,
                1, 0, prior, value, 0x10000, true, any, 0);
    }

    private static VulkanSyncReport.Op binary(long n, long q, String operation) {
        return op(n, q, operation, "BINARY", 1, 0, 0, false);
    }

    private static VulkanSyncReport.Op timeline(long n, long q, String operation, long prior, long value) {
        return op(n, q, operation, "TIMELINE", 1, prior, value, false);
    }

    @Test void binaryPayloadConsumedOnceAcrossQueuesAndPresentation() {
        var acquire = binary(1, 0, "ACQUIRE_SIGNAL");
        var wait = binary(2, 10, "QUEUE_WAIT");
        var signal = binary(3, 10, "QUEUE_SIGNAL");
        var present = binary(4, 20, "PRESENT_WAIT");
        var secondWait = binary(5, 20, "QUEUE_WAIT");
        var result = VulkanSyncReport.resolve(List.of(acquire, wait, signal, present, secondWait), true);
        assertEquals(3, result.size());
        assertEquals(acquire, result.get(0).signal());
        assertEquals(signal, result.get(1).signal());
        assertNull(result.get(2).signal());
    }

    @Test void reusedHandleCannotBeMatchedAcrossLifetimes() {
        var signal = binary(1, 10, "QUEUE_SIGNAL");
        var wait = op(2, 20, "QUEUE_WAIT", "BINARY", 2, 0, 0, false);
        assertEquals("UNTRUSTED_LIFETIME", VulkanSyncReport.resolve(List.of(signal, wait), true).getFirst().status());
        assertNull(VulkanSyncReport.resolve(List.of(wait), true).getFirst().signal());
    }

    @Test void timelineValuesAreUnsignedAndCanExceedWaitValue() {
        var signal = timeline(1, 10, "QUEUE_SIGNAL", 0, -1);
        var wait = timeline(2, 20, "QUEUE_WAIT", 0, Long.MIN_VALUE);
        assertEquals(signal, VulkanSyncReport.resolve(List.of(signal, wait), true).getFirst().signal());
    }

    @Test void sufficientPreCaptureSignalPreventsAttribution() {
        var signal = timeline(1, 10, "QUEUE_SIGNAL", 9, 12);
        var wait = timeline(2, 20, "QUEUE_WAIT", 9, 8);
        assertEquals("PRIOR_SIGNAL_MAY_SATISFY", VulkanSyncReport.resolve(List.of(signal, wait), true).getFirst().status());
    }

    @Test void distinctQueuesWithSufficientSignalsAreAmbiguous() {
        var a = timeline(1, 10, "QUEUE_SIGNAL", 0, 4);
        var b = timeline(2, 20, "QUEUE_SIGNAL", 0, 5);
        var wait = timeline(3, 30, "QUEUE_WAIT", 0, 4);
        assertEquals("MULTIPLE_SUFFICIENT_SIGNALS", VulkanSyncReport.resolve(List.of(a, b, wait), true).getFirst().status());
    }

    @Test void orderedSignalsAreOnlyALowerBoundMilestone() {
        var a = timeline(1, 10, "QUEUE_SIGNAL", 0, 4);
        var b = timeline(2, 10, "QUEUE_SIGNAL", 0, 5);
        var wait = timeline(3, 20, "QUEUE_WAIT", 0, 4);
        var resolution = VulkanSyncReport.resolve(List.of(a, b, wait), true).getFirst();
        assertEquals(a, resolution.signal());
        assertEquals("TIMELINE_ORDERED_MILESTONE", resolution.status());
    }

    @Test void hostWaitCannotBeSatisfiedByFutureHostSubmission() {
        var wait = timeline(1, 0, "HOST_WAIT", 0, 4);
        var later = timeline(2, 10, "QUEUE_SIGNAL", 0, 5);
        assertEquals("NO_OBSERVED_SUFFICIENT_SIGNAL", VulkanSyncReport.resolve(List.of(wait, later), true).getFirst().status());
    }

    @Test void waitAnyAndIncompleteCaptureRemainUnresolved() {
        var signal = timeline(1, 10, "QUEUE_SIGNAL", 0, 4);
        var wait = op(2, 0, "HOST_WAIT", "TIMELINE", 1, 0, 4, true);
        assertEquals("HOST_WAIT_ANY_UNRESOLVED", VulkanSyncReport.resolve(List.of(signal, wait), true).getFirst().status());
        assertEquals("INCOMPLETE_CAPTURE", VulkanSyncReport.resolve(List.of(signal, wait), false).getFirst().status());
    }

    @Name("combatant.VulkanSync")
    static final class Sync extends Event {
        public long captureId = 1, sequence, batchId, deviceId = 2, queueHandle, submissionId, beginNanos, endNanos, fence;
        public long handle, value, stageMask = 0x10000, lifetimeId, createdNanos = 1, initialValue, priorSignalUpperBound;
        public int queueFamily, queueIndex, queueRoles, stage, result;
        public String operation, type = "UNKNOWN";
        public boolean trusted, waitAny;
    }

    @Name("combatant.VulkanSyncSummary")
    static final class Summary extends Event {
        public long captureId = 1, emitted, dropped, errors, inFlight, lifetimeErrors;
    }

    @Test void jfrExportJoinsNativeQueueAndCommandBufferAndRejectsLoss(@TempDir Path temp) throws Exception {
        for (boolean loss : List.of(false, true)) {
            Path path = temp.resolve(loss ? "incomplete.jfr" : "complete.jfr");
            try (Recording recording = new Recording()) {
                recording.enable(Sync.class);
                recording.enable(Summary.class);
                recording.start();
                event(1, 1, 10, 3, "SUBMIT_STAGE", 0, false);
                event(2, 1, 10, 3, "COMMAND_BUFFER", 777, false);
                event(3, 1, 10, 3, "QUEUE_SIGNAL", 4, true);
                event(4, 2, 20, 4, "SUBMIT_STAGE", 0, false);
                event(5, 2, 20, 4, "QUEUE_WAIT", 4, true);
                var summary = new Summary();
                summary.emitted = 5;
                summary.dropped = loss ? 1 : 0;
                summary.commit();
                recording.stop();
                recording.dump(path);
            }
            var result = VulkanSyncReport.write(path);
            assertEquals(loss ? 0 : 1, result.matches().size());
            if (!loss) {
                assertEquals(10, result.matches().getFirst().signal().queue());
                assertEquals(20, result.matches().getFirst().waitOp().queue());
                assertEquals(java.util.Set.of(777L), result.stages().get(new VulkanSyncReport.StageKey(1, 1, 0)).buffers());
                assertEquals(java.util.Set.of(777L), result.stages().get(VulkanSyncReport.nativeBatch(1, 1, 0)).buffers());
            }
            assertTrue(Files.readString(path.resolveSibling(path.getFileName() + ".vulkan-queues.tsv")).contains("GRAPHICS|COMPUTE"));
            assertTrue(Files.readString(path.resolveSibling(path.getFileName() + ".semaphore-resolution.tsv")).contains(
                    loss ? "INCOMPLETE_CAPTURE" : "TIMELINE_OBSERVED_UNIQUE"));
        }
    }

    private static void event(long sequence, long batch, long queue, int roles, String operation, long value, boolean semaphore) {
        var e = new Sync();
        e.sequence = sequence; e.batchId = batch; e.submissionId = batch;
        e.queueHandle = queue; e.queueRoles = roles;
        e.beginNanos = batch * 10; e.endNanos = batch * 10 + 5;
        e.operation = operation; e.value = value;
        if (semaphore) { e.handle = 42; e.lifetimeId = 1; e.type = "TIMELINE"; e.trusted = true; }
        e.commit();
    }

    @Test void nativeBatchWithoutJavaBuilderStillRetainsItsCommands(@TempDir Path temp) throws Exception {
        Path path = temp.resolve("native-only.jfr");
        try (Recording recording = new Recording()) {
            recording.enable(Sync.class); recording.enable(Summary.class); recording.start();
            var stage = new Sync();
            stage.sequence = 1; stage.batchId = 5; stage.submissionId = 0; stage.queueHandle = 33;
            stage.operation = "SUBMIT_STAGE"; stage.beginNanos = 100; stage.endNanos = 120; stage.commit();
            var command = new Sync();
            command.sequence = 2; command.batchId = 5; command.submissionId = 0; command.queueHandle = 33;
            command.operation = "COMMAND_BUFFER"; command.value = 123; command.beginNanos = 100; command.endNanos = 120; command.commit();
            var summary = new Summary(); summary.emitted = 2; summary.commit();
            recording.stop(); recording.dump(path);
        }
        var stage = VulkanSyncReport.write(path).stages().get(VulkanSyncReport.nativeBatch(1, 5, 0));
        assertNotNull(stage);
        assertEquals(33, stage.queue());
        assertEquals(100, stage.begin());
        assertEquals(120, stage.end());
        assertEquals(java.util.Set.of(123L), stage.buffers());
    }
}
