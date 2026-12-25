/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.profiling.agent;

import jdk.jfr.Event;
import jdk.jfr.Name;
import jdk.jfr.Recording;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CausalReportTest {
    @TempDir Path temp;

    @Name("combatant.TraceFrame")
    static final class Frame extends Event {
        public long captureId = 1, frameId, presentedCount, monotonicNanos, javaThreadId;
    }

    @Name("combatant.TraceSpan")
    static final class Span extends Event {
        public long captureId = 1, spanId, javaThreadId, startNanos, endNanos;
        public String method = "fixture";
    }

    @Name("combatant.TaskExecution")
    static final class Task extends Event {
        public long captureId = 1, taskId, submittingThreadId, dispatchThreadId, queuedNanos, dispatchNanos, endNanos;
        public String outcome = "RETURNED";
    }

    @Name("combatant.TaskAwait")
    static final class Await extends Event {
        public long captureId = 1, awaitId, taskId, javaThreadId, startNanos, endNanos;
        public boolean exceptional;
    }

    @Name("combatant.NativeGpuCall")
    static final class NativeCall extends Event {
        public long captureId = 1, regionId, javaThreadId, commandBufferId, cpuStartNanos, cpuEndNanos, observerSetupNanos;
        public long nativeCommandBuffer, commandRecordingId;
        public String backend, kind = "DRAW", operation = "draw", pipelineName = "fixture", method = "fixture";
        public boolean exceptional;
    }

    @Name("combatant.GpuInterval")
    static final class Gpu extends Event {
        public long captureId = 1, regionId, commandBufferId, estimatedCpuStartNanos, estimatedCpuEndNanos;
        public long nativeDeviceId, nativeQueue, nativeBatchId, nativeCommandBuffer, commandRecordingId, nativeSubmitReturnNanos;
        public long elapsedNanos, frameId;
        public int nativeSubmitStage = -1, queueFamily;
        public boolean exceptional;
        public boolean clockEstimated = true;
        public String backend, operation = "draw", pipelineName = "fixture";
    }

    @Name("combatant.GpuSubmission")
    static final class Submission extends Event {
        public long captureId = 1, submissionId, commandBufferId, monotonicNanos, queueId = 1;
        public int stage = -1, vkResult;
        public boolean resultKnown;
        public String phase;
    }

    @Name("combatant.GpuSemaphore")
    static final class Semaphore extends Event {
        public long captureId = 1, sequence, submissionId, semaphore = 100, value = 2;
        public int stage = 0;
        public boolean signal;
    }

    @Test void retainedJfrJoinsKeepGpuSeparateAndRejectFailedOrAlreadyCompletedDependencies() throws Exception {
        Path recording = temp.resolve("causal.jfr");
        long thread = Thread.currentThread().threadId();
        try (Recording r = new Recording()) {
            for (Class<? extends Event> type : List.of(Frame.class, Span.class, Task.class, Await.class,
                    NativeCall.class, Gpu.class, Submission.class, Semaphore.class)) r.enable(type);
            r.start();
            frame(1, 100, thread);
            span(1, 100, 105, thread);
            task(1, thread, 105, 110, 140);
            await(1, 1, thread, 125, 145);
            nativeCall(1, 77, "Vulkan", 150, 155, 0, thread);
            enqueue(80, 77, 160);
            result(80, 175, 0);
            gpu(1, 77, "Vulkan", 165, 190);
            frame(2, 200, thread);
            task(2, thread, 205, 210, 215);
            await(2, 2, thread, 220, 230);
            nativeCall(2, 0, "OpenGL", 230, 235, 4, thread);
            gpu(2, 0, "OpenGL", 228, 240);
            nativeCall(3, 78, "Vulkan", 240, 245, 0, thread);
            enqueue(81, 78, 247);
            result(81, 248, -4);
            gpu(3, 78, "Vulkan", 250, 260);
            nativeCall(4, 79, "Vulkan", 260, 265, 0, thread);
            enqueue(82, 79, 266);
            enqueue(83, 79, 267);
            result(82, 268, 0);
            result(83, 269, 0);
            gpu(4, 79, "Vulkan", 271, 280);
            result(90, 270, 0);
            semaphore(1, 90, true);
            semaphore(2, 80, false);
            frame(3, 300, thread);
            r.stop();
            r.dump(recording);
        }

        var dependencies = new DependencyReport.Result("fixture", List.of(
                new DependencyReport.MappedWait(100, 105, thread, false, "jdk.ThreadPark\tfixture\r\nnext"),
                new DependencyReport.MappedWait(195, 200, 0, true, "jdk.GCPhasePause fixture")), 0);
        String summary = CausalReport.write(recording, dependencies);
        assertTrue(summary.contains("causalFrames=2"), summary);
        var edges = rows(recording, ".causal-edges.tsv");
        assertEdge(edges, "TASK_JOIN", "1", true);
        assertEdge(edges, "TASK_JOIN", "2", false);
        assertEdge(edges, "VK_ENQUEUE_TO_GPU", "1", true);
        assertEdge(edges, "GL_ISSUE_TO_GPU", "2", true);
        assertEdge(edges, "VK_ENQUEUE_TO_GPU", "3", false);
        assertEdge(edges, "GPU_EXECUTION", "4", false);
        assertTrue(edges.stream().noneMatch(row -> row.get("kind").equals("VK_RECORD_TO_ENQUEUE")
                && row.get("reference_id").equals("4")));
        var candidates = rows(recording, ".semaphore-candidates.tsv");
        assertEquals(1, candidates.size());
        assertEquals("CANDIDATE_ONLY", candidates.getFirst().get("status"));
        assertTrue(edges.stream().noneMatch(row -> row.get("kind").contains("SEMAPHORE")));
        var paths = rows(recording, ".critical-path.tsv");
        assertEquals(2, paths.stream().filter(row -> row.get("path_target").equals("PRESENT_THREAD")).count());
        assertTrue(paths.stream().filter(row -> row.get("path_target").equals("PRESENT_THREAD"))
                .allMatch(row -> row.get("gpu_estimated_coverage_ns").equals("0")));
        assertTrue(paths.stream().allMatch(row -> Long.parseLong(row.get("observed_coverage_ns"))
                <= Long.parseLong(row.get("window_ns"))));
        assertTrue(paths.stream().anyMatch(row -> row.get("path_target").equals("GPU_ENDPOINT")));
        var steps = rows(recording, ".critical-path-steps.tsv");
        assertTrue(steps.stream().anyMatch(row -> row.get("kind").equals("JVM_WAIT_ESTIMATE")
                && row.get("estimated").equals("true")
                && row.get("source").equals("jdk.ThreadPark fixture  next")));
        assertTrue(steps.stream().anyMatch(row -> row.get("kind").equals("GC_PAUSE_ESTIMATE")
                && row.get("estimated").equals("true")));
    }

    @Test void nativeQueueJoinUsesRecordingIdentityAndSubmitBeginNotReturn() throws Exception {
        Path recording = temp.resolve("native-queues.jfr");
        long thread = Thread.currentThread().threadId();
        try (Recording r = new Recording()) {
            r.enable(Frame.class); r.enable(NativeCall.class); r.enable(Gpu.class); r.start();
            frame(1, 100, thread);
            for (int i = 1; i <= 2; i++) {
                var n = new NativeCall();
                n.regionId = i; n.javaThreadId = thread; n.backend = "Vulkan";
                n.cpuStartNanos = 110; n.cpuEndNanos = 120; n.nativeCommandBuffer = 45; n.commandRecordingId = 70;
                n.commit();
                var g = new Gpu();
                g.regionId = i; g.backend = "Vulkan"; g.nativeDeviceId = 2; g.nativeQueue = 8; g.nativeBatchId = 5;
                g.nativeSubmitStage = 0; g.nativeCommandBuffer = 45; g.commandRecordingId = i == 1 ? 70 : 71;
                g.nativeSubmitReturnNanos = 170; g.estimatedCpuStartNanos = 150; g.estimatedCpuEndNanos = 180;
                g.elapsedNanos = 30; g.frameId = 1; g.queueFamily = 3; g.commit();
            }
            frame(2, 200, thread); r.stop(); r.dump(recording);
        }
        var stage = new VulkanSyncReport.NativeStage(2, 8, 3, 140, 170, thread, java.util.Set.of(45L));
        var sync = new VulkanSyncReport.Result(List.of(), Map.of(VulkanSyncReport.nativeBatch(1, 5, 0), stage), "fixture");
        CausalReport.write(recording, null, sync);
        var edges = rows(recording, ".causal-edges.tsv");
        assertEdge(edges, "VK_NATIVE_SUBMIT_TO_GPU", "1", true);
        assertEdge(edges, "GPU_EXECUTION", "2", false);
        assertTrue(edges.stream().anyMatch(row -> row.get("kind").equals("VK_NATIVE_SUBMIT_TO_GPU") && row.get("from_ns").equals("140")));
        GpuQueueReport.write(recording);
        var queues = rows(recording, ".gpu-queues.tsv");
        assertEquals(1, queues.size());
        assertEquals("60", queues.getFirst().get("interval_sum_ns"));
        assertEquals("30", queues.getFirst().get("mapped_union_ns"));
    }

    private static void assertEdge(List<Map<String, String>> edges, String kind, String id, boolean expected) {
        assertTrue(edges.stream().anyMatch(row -> row.get("kind").equals(kind) && row.get("reference_id").equals(id)
                && row.get("valid_forward_edge").equals(Boolean.toString(expected))), kind + " " + id + " " + expected);
    }

    private static List<Map<String, String>> rows(Path recording, String suffix) throws Exception {
        var lines = Files.readAllLines(recording.resolveSibling(recording.getFileName() + suffix))
                .stream().filter(line -> !line.startsWith("#")).toList();
        String[] header = lines.getFirst().split("\\t", -1);
        var result = new ArrayList<Map<String, String>>();
        for (String line : lines.subList(1, lines.size())) {
            String[] values = line.split("\\t", -1);
            assertEquals(header.length, values.length, line);
            var row = new HashMap<String, String>();
            for (int i = 0; i < header.length; i++) row.put(header[i], values[i]);
            result.add(row);
        }
        return result;
    }

    private static void frame(long id, long time, long thread) {
        var e = new Frame();
        e.frameId = id; e.presentedCount = id; e.monotonicNanos = time; e.javaThreadId = thread;
        e.commit();
    }

    private static void span(long id, long begin, long end, long thread) {
        var e = new Span();
        e.spanId = id; e.javaThreadId = thread; e.startNanos = begin; e.endNanos = end;
        e.commit();
    }

    private static void task(long id, long thread, long queued, long dispatch, long end) {
        var e = new Task();
        e.taskId = id; e.submittingThreadId = thread; e.dispatchThreadId = thread + 1000;
        e.queuedNanos = queued; e.dispatchNanos = dispatch; e.endNanos = end;
        e.commit();
    }

    private static void await(long id, long task, long thread, long begin, long end) {
        var e = new Await();
        e.awaitId = id; e.taskId = task; e.javaThreadId = thread; e.startNanos = begin; e.endNanos = end;
        e.commit();
    }

    private static void nativeCall(long id, long buffer, String backend, long begin, long end, long setup, long thread) {
        var e = new NativeCall();
        e.regionId = id; e.commandBufferId = buffer; e.backend = backend; e.javaThreadId = thread;
        e.cpuStartNanos = begin; e.cpuEndNanos = end; e.observerSetupNanos = setup;
        e.commit();
    }

    private static void gpu(long id, long buffer, String backend, long begin, long end) {
        var e = new Gpu();
        e.regionId = id; e.commandBufferId = buffer; e.backend = backend;
        e.estimatedCpuStartNanos = begin; e.estimatedCpuEndNanos = end;
        e.commit();
    }

    private static void enqueue(long submission, long buffer, long time) {
        var e = new Submission();
        e.submissionId = submission; e.commandBufferId = buffer; e.monotonicNanos = time; e.phase = "ENQUEUED"; e.stage = 0;
        e.commit();
    }

    private static void result(long submission, long time, int result) {
        var e = new Submission();
        e.submissionId = submission; e.monotonicNanos = time; e.vkResult = result; e.resultKnown = true;
        e.phase = "SUBMIT_RESULT";
        e.commit();
    }

    private static void semaphore(long sequence, long submission, boolean signal) {
        var e = new Semaphore();
        e.sequence = sequence; e.submissionId = submission; e.signal = signal;
        e.commit();
    }
}
