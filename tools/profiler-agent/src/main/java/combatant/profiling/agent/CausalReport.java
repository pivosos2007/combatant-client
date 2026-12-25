/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.profiling.agent;

import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordingFile;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;

import static combatant.profiling.agent.CausalPath.*;

/** Offline graph of retained, identifiable dependencies; missing evidence is never inferred as a wait. */
final class CausalReport {
    private static final int MAX_EVENTS = 500_000;
    private static final int MAX_FRAMES = 100_000;
    private static final int MAX_ITEMS_PER_FRAME = 30_000;
    private static final long MAX_ASSIGNMENTS = 2_000_000;
    private static final long MAX_FRAME_NS = 600_000_000_000L;
    private record Key(long capture, long id) {}
    private record CapturedInterval(long capture, Interval value) {}
    private record Mark(long capture, long frame, long count, long time, long thread) {}
    private record Task(long capture, long id, long submitThread, long worker, long queued, long dispatch, long end, String outcome) {}
    private record Await(long capture, long id, long task, long thread, long begin, long end, boolean exceptional) {}
    private record Native(long capture, long id, long thread, long buffer, long issue, long begin, long end, String backend, boolean exceptional, long nativeBuffer, long recordingId) {}
    private record Gpu(long capture, long id, long buffer, long begin, long end, String backend, boolean mapped, String source, long nativeDevice, long nativeQueue, long nativeBatch,
                       int nativeStage, long nativeBuffer, long recordingId, long submitReturn) {}
    private record Enqueue(long capture, long buffer, long submission, long time, long thread, int stage, long nativeBuffer) {}
    private record Submit(long capture, long id, long time, long thread, long queue, int result, long nativeQueue) {}
    private record Semaphore(long capture, long sequence, long submission, int stage, long handle, long value, boolean signal) {}
    private record SemaphoreKey(long capture, long handle, long value) {}

    private static final class Frame {
        final Mark mark;
        final long begin;
        final List<Interval> intervals = new ArrayList<>();
        final List<Link> links = new ArrayList<>();
        boolean truncated;
        Frame(Mark previous, Mark mark) { this.mark = mark; this.begin = previous.time; }
        boolean full() { return intervals.size() + links.size() >= MAX_ITEMS_PER_FRAME; }
    }

    private static final class Data {
        final List<Mark> presents = new ArrayList<>();
        final Set<Long> captureIds = new HashSet<>();
        final List<CapturedInterval> intervals = new ArrayList<>();
        final Map<Key, Task> tasks = new HashMap<>();
        final Map<Key, Native> natives = new HashMap<>();
        final Map<Key, Enqueue> enqueues = new HashMap<>();
        final Map<Key, Submit> submits = new HashMap<>();
        final Set<Key> ambiguousTasks = new HashSet<>(), ambiguousNatives = new HashSet<>(),
                ambiguousBuffers = new HashSet<>(), ambiguousSubmits = new HashSet<>();
        final List<Await> awaits = new ArrayList<>();
        final Map<Key, Gpu> gpu = new HashMap<>();
        final Set<Key> ambiguousGpu = new HashSet<>();
        final List<Semaphore> semaphores = new ArrayList<>();
        long retained, dropped, lossEvents;
        String captureSummary = "missing";

        boolean reserve() {
            if (retained >= MAX_EVENTS) { dropped++; return false; }
            retained++;
            return true;
        }

        void interval(long capture, long lane, long begin, long end, int priority, String kind, long id, String source) {
            if (lane != 0 && end > begin)
                intervals.add(new CapturedInterval(capture, new Interval(lane, begin, end, priority, kind, id, source)));
        }

        <T> void unique(Map<Key, T> map, Set<Key> ambiguous, Key key, T value) {
            if (key.id <= 0 || ambiguous.contains(key)) return;
            if (map.putIfAbsent(key, value) != null) {
                map.remove(key);
                ambiguous.add(key);
            }
        }

        void read(RecordedEvent e) {
            String type = e.getEventType().getName();
            if (type.equals("jdk.DataLoss")) { lossEvents++; return; }
            if (type.equals("combatant.CaptureSummary")) {
                if (captureIds.size() < 2) captureIds.add(e.getLong("captureId"));
                captureSummary = e.getString("stopReason") + "; " + e.getString("bridgeStatistics")
                        + "; " + e.getString("gpuStatistics");
                return;
            }
            if (type.equals("combatant.TraceFrame")) {
                if (captureIds.size() < 2) captureIds.add(e.getLong("captureId"));
                if (presents.size() >= MAX_FRAMES) { dropped++; return; }
                presents.add(new Mark(e.getLong("captureId"), e.getLong("frameId"), e.getLong("presentedCount"),
                        e.getLong("monotonicNanos"), thread(e)));
                return;
            }
            switch (type) {
                case "combatant.TraceSpan", "combatant.NativeGpuCall", "combatant.GpuInterval",
                        "combatant.TaskExecution", "combatant.TaskAwait", "combatant.GpuSubmission", "combatant.GpuSemaphore" -> {}
                default -> { return; }
            }
            long c = e.getLong("captureId");
            if (captureIds.size() < 2) captureIds.add(c);
            if (!reserve()) return;
            switch (type) {
                case "combatant.TraceSpan" -> interval(c, thread(e), e.getLong("startNanos"), e.getLong("endNanos"),
                        20, "JAVA_SPAN", e.getLong("spanId"), e.getString("method"));
                case "combatant.NativeGpuCall" -> {
                    long begin = e.getLong("cpuStartNanos");
                    long setup = Math.max(0, e.getLong("observerSetupNanos"));
                    var n = new Native(c, e.getLong("regionId"), thread(e), e.getLong("commandBufferId"),
                            begin - setup, begin, e.getLong("cpuEndNanos"), e.getString("backend"), e.getBoolean("exceptional"),
                            optionalLong(e, "nativeCommandBuffer"), optionalLong(e, "commandRecordingId"));
                    unique(natives, ambiguousNatives, new Key(c, n.id), n);
                    interval(c, n.thread, n.begin, n.end, 40, "CPU_BOUNDARY".equals(e.getString("kind")) ? "NATIVE_BOUNDARY" : "NATIVE_CALL", n.id,
                            e.getString("operation") + " | " + e.getString("pipelineName") + " | " + e.getString("method"));
                }
                case "combatant.TaskExecution" -> {
                    var t = new Task(c, e.getLong("taskId"), e.getLong("submittingThreadId"), e.getLong("dispatchThreadId"),
                            e.getLong("queuedNanos"), e.getLong("dispatchNanos"), e.getLong("endNanos"), e.getString("outcome"));
                    unique(tasks, ambiguousTasks, new Key(c, t.id), t);
                    if (dispatched(t)) interval(c, t.worker, t.dispatch, t.end, 10, "TASK_EXECUTION", t.id, t.outcome);
                }
                case "combatant.TaskAwait" -> {
                    var a = new Await(c, e.getLong("awaitId"), e.getLong("taskId"), thread(e),
                            e.getLong("startNanos"), e.getLong("endNanos"), e.getBoolean("exceptional"));
                    awaits.add(a);
                    interval(c, a.thread, a.begin, a.end, 50, "TASK_AWAIT", a.id, "task=" + a.task);
                }
                case "combatant.GpuInterval" -> {
                    var g = new Gpu(c, e.getLong("regionId"), e.getLong("commandBufferId"),
                            e.getLong("estimatedCpuStartNanos"), e.getLong("estimatedCpuEndNanos"), e.getString("backend"),
                            e.getBoolean("clockEstimated"), e.getString("operation") + " | " + e.getString("pipelineName"),
                            optionalLong(e, "nativeDeviceId"), optionalLong(e, "nativeQueue"), optionalLong(e, "nativeBatchId"),
                            e.hasField("nativeSubmitStage") ? e.getInt("nativeSubmitStage") : -1,
                            optionalLong(e, "nativeCommandBuffer"), optionalLong(e, "commandRecordingId"), optionalLong(e, "nativeSubmitReturnNanos"));
                    unique(gpu, ambiguousGpu, new Key(c, g.id), g);
                }
                case "combatant.GpuSubmission" -> {
                    if ("ENQUEUED".equals(e.getString("phase"))) {
                        var q = new Enqueue(c, e.getLong("commandBufferId"), e.getLong("submissionId"),
                                e.getLong("monotonicNanos"), thread(e), e.getInt("stage"), optionalLong(e, "nativeCommandBuffer"));
                        unique(enqueues, ambiguousBuffers, new Key(c, q.buffer), q);
                    } else if (e.getBoolean("resultKnown")) {
                        var s = new Submit(c, e.getLong("submissionId"), e.getLong("monotonicNanos"), thread(e),
                                e.getLong("queueId"), e.getInt("vkResult"), optionalLong(e, "nativeQueue"));
                        unique(submits, ambiguousSubmits, new Key(c, s.id), s);
                    }
                }
                case "combatant.GpuSemaphore" -> semaphores.add(new Semaphore(c, e.getLong("sequence"),
                        e.getLong("submissionId"), e.getInt("stage"), e.getLong("semaphore"), e.getLong("value"), e.getBoolean("signal")));
                default -> { }
            }
        }
    }

    private static boolean dispatched(Task t) {
        return t != null && t.worker > 0 && t.dispatch >= t.queued && t.end >= t.dispatch
                && !"CANCELLED_BEFORE_DISPATCH".equals(t.outcome);
    }

    private static long optionalLong(RecordedEvent e, String field) { return e.hasField(field) ? e.getLong(field) : 0; }

    private static long thread(RecordedEvent e) {
        if (e.hasField("javaThreadId")) return e.getLong("javaThreadId");
        var thread = e.getThread();
        return thread == null ? 0 : thread.getJavaThreadId();
    }

    private static final class Graph {
        final Map<Long, List<Frame>> frames = new HashMap<>();
        long assignments, assignmentAttempts, droppedAssignments, accepted, rejected, overlappingWindows;
        boolean assignmentLimitHit;

        Graph(List<Mark> marks) {
            marks.sort(Comparator.comparingLong(Mark::capture).thenComparingLong(Mark::count));
            for (int i = 1; i < marks.size(); i++) {
                Mark a = marks.get(i - 1), b = marks.get(i);
                long dt = b.time - a.time;
                if (a.capture == b.capture && b.count == a.count + 1 && a.thread == b.thread
                        && b.thread > 0 && dt > 0 && dt <= MAX_FRAME_NS)
                    frames.computeIfAbsent(b.capture, ignored -> new ArrayList<>()).add(new Frame(a, b));
            }
            for (List<Frame> list : frames.values()) {
                list.sort(Comparator.comparingLong(f -> f.begin));
                long lastEnd = Long.MIN_VALUE;
                int kept = 0;
                for (int i = 0; i < list.size(); i++) {
                    Frame frame = list.get(i);
                    if (frame.begin < lastEnd) { overlappingWindows++; continue; }
                    list.set(kept++, frame);
                    lastEnd = frame.mark.time;
                }
                list.subList(kept, list.size()).clear();
            }
        }

        void assign(CapturedInterval captured) {
            Interval v = captured.value;
            var list = frames.get(captured.capture);
            if (list == null || assignmentLimitHit) return;
            for (int i = firstOverlap(list, v.begin()); i < list.size(); i++) {
                Frame f = list.get(i);
                if (f.begin >= v.end()) break;
                if (!reserveAssignment(f)) {
                    if (assignmentLimitHit) break;
                    continue;
                }
                f.intervals.add(v);
                assignments++;
            }
        }

        void assignGc(long capture, DependencyReport.MappedWait wait) {
            var list = frames.get(capture);
            if (list == null || assignmentLimitHit) return;
            for (int i = firstOverlap(list, wait.start()); i < list.size(); i++) {
                Frame f = list.get(i);
                if (f.begin >= wait.end()) break;
                if (!reserveAssignment(f)) {
                    if (assignmentLimitHit) break;
                    continue;
                }
                f.intervals.add(new Interval(f.mark.thread, Math.max(f.begin, wait.start()), Math.min(f.mark.time, wait.end()),
                        60, "GC_PAUSE_ESTIMATE", 0, wait.source()));
                assignments++;
            }
        }

        void link(BufferedWriter out, long capture, Link link, String evidence, boolean eligible) throws IOException {
            boolean valid = eligible && validLink(link);
            int attached = 0;
            if (valid) {
                accepted++;
                var list = frames.get(capture);
                if (list != null) {
                    int i = firstOverlap(list, link.from().nanos());
                    if (i < list.size()) {
                        Frame f = list.get(i);
                        if (link.from().nanos() >= f.begin && link.to().nanos() <= f.mark.time) {
                            if (reserveAssignment(f)) { f.links.add(link); assignments++; attached = 1; }
                        }
                    }
                }
            } else rejected++;
            row(out, capture, link.kind(), link.id(), link.from().lane(), link.from().nanos(),
                    link.to().lane(), link.to().nanos(), link.estimated(), valid, attached == 1, evidence);
        }

        private boolean reserveAssignment(Frame f) {
            if (assignmentAttempts >= MAX_ASSIGNMENTS) {
                assignmentLimitHit = true;
                f.truncated = true;
                droppedAssignments++;
                return false;
            }
            assignmentAttempts++;
            if (f.full()) {
                f.truncated = true;
                droppedAssignments++;
                return false;
            }
            return true;
        }

        private static int firstOverlap(List<Frame> list, long begin) {
            int low = 0, high = list.size();
            while (low < high) {
                int mid = (low + high) >>> 1;
                if (list.get(mid).mark.time <= begin) low = mid + 1; else high = mid;
            }
            return low;
        }
    }

    static String write(Path recording, DependencyReport.Result dependencies) throws IOException {
        return write(recording, dependencies, null);
    }

    static String write(Path recording, DependencyReport.Result dependencies, VulkanSyncReport.Result sync) throws IOException {
        var data = new Data();
        try (RecordingFile in = new RecordingFile(recording)) {
            while (in.hasMoreEvents()) data.read(in.readEvent());
        }
        var graph = new Graph(data.presents);
        // Prioritize explicit links before broad method intervals when a frame is over budget.
        String preamble = "# Retained evidence; data_loss_events=" + data.lossEvents + "; input_budget_dropped=" + data.dropped
                + "; ambiguous_task_ids=" + data.ambiguousTasks.size() + "; ambiguous_native_ids=" + data.ambiguousNatives.size()
                + "; overlapping_windows_rejected=" + graph.overlappingWindows + "; ambiguous_gpu_ids=" + data.ambiguousGpu.size() + "; ambiguous_buffer_ids=" + data.ambiguousBuffers.size() + "; ambiguous_submit_ids=" + data.ambiguousSubmits.size();
        try (var out = open(recording, ".causal-edges.tsv")) {
            line(out, preamble);
            line(out, "# Capture summary: " + singleLine(data.captureSummary));
            line(out, "# Positive lane=Java thread, negative lane=GPU region; zero=unknown. Graph accepts strictly forward edges only. Cross-frame links are retained here but not used in the per-window chain. GPU clock links are estimates; no GPU-to-present dependency is inferred.");
            line(out, "capture_id\tkind\treference_id\tfrom_lane\tfrom_ns\tto_lane\tto_ns\testimated\tvalid_forward_edge\tassigned_to_window_graph\tevidence");
            var tasks = new ArrayList<>(data.tasks.values());
            tasks.sort(Comparator.comparingLong(Task::capture).thenComparingLong(Task::id));
            for (Task t : tasks) {
                if (!dispatched(t)) continue;
                graph.link(out, t.capture, link(t.submitThread, t.queued, t.worker, t.dispatch, "TASK_DISPATCH", t.id, false),
                        "Same task identity; interval may include scheduled delay, not necessarily queue contention", true);
            }
            for (Await a : data.awaits) {
                Task t = data.tasks.get(new Key(a.capture, a.task));
                if (!dispatched(t)) {
                    row(out, a.capture, "TASK_JOIN", a.id, null, null, a.thread, a.end, false, false, false,
                            "Worker execution missing, ambiguous or cancelled");
                    graph.rejected++;
                    continue;
                }
                boolean normal = !a.exceptional && "RETURNED".equals(t.outcome) && a.end >= a.begin
                        && t.worker != a.thread && t.end > a.begin && t.end <= a.end;
                graph.link(out, a.capture, link(t.worker, t.end, a.thread, a.end, "TASK_JOIN", a.id, false),
                        normal ? "Same task identity, normal Future.get return, completion during await"
                                : "Not a demonstrated blocking dependency: exceptional, same thread, already completed or clock ordering",
                        normal);
            }
            var enqueues = new ArrayList<>(data.enqueues.values());
            enqueues.sort(Comparator.comparingLong(Enqueue::capture).thenComparingLong(Enqueue::buffer));
            for (Enqueue q : enqueues) {
                Submit s = data.submits.get(new Key(q.capture, q.submission));
                if (s != null) graph.link(out, q.capture,
                        link(q.thread, q.time, s.thread, s.time, "VK_ENQUEUE_TO_SUBMIT_RETURN", q.submission, false),
                        "Recorded enqueue and VkResult; accepted only for VK_SUCCESS; return does not imply GPU completion", q.stage >= 0 && s.result == 0);
            }
            var natives = new ArrayList<>(data.natives.values());
            natives.sort(Comparator.comparingLong(Native::capture).thenComparingLong(Native::id));
            for (Native n : natives) {
                if (n.buffer <= 0 || n.exceptional) continue;
                Enqueue q = data.enqueues.get(new Key(n.capture, n.buffer));
                if (q != null) graph.link(out, n.capture,
                        link(n.thread, n.end, q.thread, q.time, "VK_RECORD_TO_ENQUEUE", n.id, false),
                        "Same observed command-buffer recording identity; enqueue must follow native return", q.stage >= 0);
            }
            var gpu = new ArrayList<>(data.gpu.values());
            gpu.sort(Comparator.comparingLong(Gpu::capture).thenComparingLong(Gpu::id));
            for (Gpu g : gpu) {
                Native n = data.natives.get(new Key(g.capture, g.id));
                if (!g.mapped || g.id <= 0 || g.end <= g.begin || n == null || n.exceptional
                        || !java.util.Objects.equals(n.backend, g.backend)) {
                    graph.rejected++;
                    row(out, g.capture, "GPU_EXECUTION", g.id, null, null, g.id > 0 ? -g.id : null,
                            g.mapped ? g.begin : null, true, false, false, "Missing matching native call or valid clock mapping");
                    continue;
                }
                if (g.recordingId != 0 && "Vulkan".equalsIgnoreCase(g.backend)) {
                    var stage = nativeStage(sync, g, n);
                    data.interval(g.capture, -g.id, g.begin, g.end, 20, "GPU_ESTIMATE", g.id, g.source);
                    if (stage != null) {
                        if (n.thread != stage.thread()) graph.link(out, g.capture,
                                link(n.thread, n.end, stage.thread(), stage.begin(), "VK_RECORD_TO_NATIVE_SUBMIT", g.id, false),
                                "Matching one-time command-buffer recording and native submit batch", true);
                        graph.link(out, g.capture,
                                link(stage.thread(), stage.begin(), -g.id, g.begin, "VK_NATIVE_SUBMIT_TO_GPU", g.id, true),
                                "Matching native batch, queue, device and recording; GPU clock estimated; submit may return after GPU starts", true);
                    } else {
                        graph.rejected++;
                        row(out, g.capture, "GPU_EXECUTION", g.id, null, null, -g.id, g.begin, true, false, false,
                                "Native recording observed; no complete matching submission metadata");
                    }
                    continue;
                }
                if (n.buffer > 0 && g.buffer == n.buffer && "Vulkan".equalsIgnoreCase(g.backend)) {
                    Enqueue q = data.enqueues.get(new Key(g.capture, g.buffer));
                    Submit s = q == null ? null : data.submits.get(new Key(g.capture, q.submission));
                    if (q != null && s != null) {
                        boolean eligible = q.stage >= 0 && s.result == 0 && n.end <= q.time && q.time <= s.time;
                        if (eligible) data.interval(g.capture, -g.id, g.begin, g.end, 20, "GPU_ESTIMATE", g.id, g.source);
                        graph.link(out, g.capture, link(q.thread, q.time, -g.id, g.begin, "VK_ENQUEUE_TO_GPU", g.id, true),
                                "Matching buffer and VkResult; accepted only for VK_SUCCESS and consistent host order; GPU start estimated",
                                eligible);
                        continue;
                    }
                    // Resolved query without a retained submission is an independent GPU observation.
                    data.interval(g.capture, -g.id, g.begin, g.end, 20, "GPU_ESTIMATE", g.id, g.source);
                } else if (n.buffer == 0 && g.buffer == 0 && "OpenGL".equalsIgnoreCase(g.backend)) {
                    data.interval(g.capture, -g.id, g.begin, g.end, 20, "GPU_ESTIMATE", g.id, g.source);
                    graph.link(out, g.capture, link(n.thread, n.issue, -g.id, g.begin, "GL_ISSUE_TO_GPU", g.id, true),
                            "Matching native region; observer begins before timestamp issue, GPU start estimated; setup is not charged as workload", true);
                    continue;
                } else if (n.buffer == 0 && g.buffer == 0 && "Vulkan".equalsIgnoreCase(g.backend)) {
                    data.interval(g.capture, -g.id, g.begin, g.end, 20, "GPU_ESTIMATE", g.id, g.source);
                }
                graph.rejected++;
                row(out, g.capture, "GPU_EXECUTION", g.id, null, null, -g.id, g.begin, true, false, false,
                        "No unambiguous successful submission for GPU region");
            }
            if (sync != null) linkSemaphoreScopes(graph, out, data, sync);
        }
        long mappedWaits = 0, mappedWaitsOmitted = dependencies == null ? 0 : dependencies.omittedMappedWaits();
        boolean singleCapture = graph.frames.size() == 1 && data.captureIds.size() == 1;
        String jvmMapping = dependencies == null ? "UNAVAILABLE" : !singleCapture
                ? "UNASSIGNED_CAPTURE_ID" : "MAPPED";
        if (dependencies != null && singleCapture) {
            long capture = graph.frames.keySet().iterator().next();
            for (DependencyReport.MappedWait wait : dependencies.mappedWaits()) {
                if (!data.reserve()) { mappedWaitsOmitted++; continue; }
                if (wait.gc()) graph.assignGc(capture, wait);
                else data.interval(capture, wait.thread(), wait.start(), wait.end(), 55, "JVM_WAIT_ESTIMATE", 0, wait.source());
                mappedWaits++;
            }
        } else if (dependencies != null) mappedWaitsOmitted += dependencies.mappedWaits().size();
        // Keep native, mapped waits and await intervals before less specific enclosing method spans.
        data.intervals.sort(Comparator.comparingInt((CapturedInterval x) -> x.value.priority()).reversed()
                .thenComparingLong(CapturedInterval::capture).thenComparingLong(x -> x.value.begin()));
        for (CapturedInterval v : data.intervals) {
            if (graph.assignmentLimitHit) break;
            graph.assign(v);
        }
        long frames = 0, partialFrames = 0, stepsWritten = 0, omittedSteps = 0;
        try (var summary = open(recording, ".critical-path.tsv"); var steps = open(recording, ".critical-path-steps.tsv")) {
            line(summary, preamble + "; assignment_attempts_rejected=" + graph.droppedAssignments + "; assignment_limit_hit=" + graph.assignmentLimitHit);
            line(summary, "# Capture summary: " + singleLine(data.captureSummary));
            line(summary, "# JVM clock mapping: " + jvmMapping + "; retained_mapped_wait_inputs=" + mappedWaits
                    + "; omitted_mapped_wait_inputs=" + mappedWaitsOmitted);
            line(summary, "# Maximum non-overlapping observed wall-interval coverage along a forward dependency chain inside consecutive RHI present markers. Not CPU runnable time, not full critical path, not display scan-out. Gaps contribute zero; missing coverage is unknown. GPU chain ends at an estimated GPU point, not at present. Mapped JVM wait and GC intervals are estimates, not measured thread state or proven exclusive causes. Cross-window dependencies, sampled stacks and uncalibrated GPU timestamps are excluded here.");
            line(summary, "capture_id\tframe_id\tpresented_count\tthread_id\twindow_begin_ns\twindow_end_ns\twindow_ns\tpath_target\tobserved_coverage_ns\tcpu_wall_coverage_ns\tgpu_estimated_coverage_ns\testimated_wall_coverage_ns\tcross_lane_links\testimated_links\tgraph_points\ttruncated_or_ambiguous_input\tpath_steps\twindow_not_covered_ns\tpeak_segment_ns\tpeak_segment_kind\tpeak_segment_source");
            line(steps, preamble);
            line(steps, "# Priority for overlapping observations: mapped GC pause, mapped JVM operation, Task.await, native call, method span, task execution. A priority is an attribution convention, not proof of cause. A path can choose an await rather than the worker branch; consult causal-edges.tsv for alternatives. Gap and causal link weights are zero.");
            line(steps, "capture_id\tframe_id\tpresented_count\tpath_target\tstep\tfrom_lane\tfrom_ns\tto_lane\tto_ns\tkind\treference_id\tcovered_ns\testimated\tsource");
            var captures = new ArrayList<>(graph.frames.keySet());
            captures.sort(Long::compare);
            for (long capture : captures) for (Frame f : graph.frames.get(capture)) {
                frames++;
                boolean partial = f.truncated || data.dropped > 0 || data.lossEvents > 0 || graph.assignmentLimitHit || graph.overlappingWindows > 0 || mappedWaitsOmitted > 0
                        || !data.ambiguousTasks.isEmpty() || !data.ambiguousNatives.isEmpty()
                        || !data.ambiguousGpu.isEmpty() || !data.ambiguousBuffers.isEmpty() || !data.ambiguousSubmits.isEmpty();
                if (partial) partialFrames++;
                Analysis a = analyze(f.begin, f.mark.time, f.mark.thread, f.intervals, f.links);
                for (String target : List.of("PRESENT_THREAD", "GPU_ENDPOINT")) {
                    Result r = target.equals("PRESENT_THREAD") ? a.present() : a.gpu();
                    if (r == null) continue;
                    Step peak = r.steps().stream().filter(step -> step.weight() > 0)
                            .max(Comparator.comparingLong(Step::weight)).orElse(null);
                    row(summary, capture, f.mark.frame, f.mark.count, f.mark.thread, f.begin, f.mark.time,
                            f.mark.time - f.begin, target, r.coverage(), r.cpuCoverage(), r.gpuCoverage(),
                            r.estimatedCoverage(), r.links(), r.estimatedLinks(), a.points(), partial, r.steps().size(),
                            f.mark.time - f.begin - r.coverage(), peak == null ? null : peak.weight(),
                            peak == null ? null : peak.kind(), peak == null ? null : peak.source());
                    int index = 0;
                    for (Step step : r.steps()) {
                        if (stepsWritten >= MAX_ASSIGNMENTS) { omittedSteps++; continue; }
                        row(steps, capture, f.mark.frame, f.mark.count, target, ++index, step.from().lane(),
                                step.from().nanos(), step.to().lane(), step.to().nanos(), step.kind(), step.id(),
                                step.weight(), step.estimated(), step.source());
                        stepsWritten++;
                    }
                }
            }
            line(steps, "# omitted_steps=" + omittedSteps);
        }
        long candidates = writeSemaphoreCandidates(recording, data, preamble);
        return "causalFrames=" + frames + ", partialFrames=" + partialFrames + ", forwardEdges=" + graph.accepted
                + ", rejectedEdges=" + graph.rejected + ", graphAssignmentsRejected=" + graph.droppedAssignments
                + ", graphAssignments=" + graph.assignments + ", assignmentLimitHit=" + graph.assignmentLimitHit
                + ", pathStepsOmitted=" + omittedSteps + ", semaphoreCandidateRows=" + candidates
                + ", jvmMapping=" + jvmMapping + ", mappedWaitsOmitted=" + mappedWaitsOmitted;
    }

    private record StageGpu(Gpu first, Gpu last) {
        StageGpu add(Gpu g) {
            return new StageGpu(g.begin < first.begin ? g : first, g.end > last.end ? g : last);
        }
    }

    private static VulkanSyncReport.NativeStage nativeStage(VulkanSyncReport.Result sync, Gpu g, Native n) {
        if (sync == null || n == null || n.exceptional || g.nativeBatch <= 0 || g.nativeStage < 0 || g.nativeQueue == 0
                || g.nativeDevice == 0 || g.nativeBuffer == 0 || g.recordingId == 0 || n.recordingId != g.recordingId
                || n.nativeBuffer != g.nativeBuffer || !"Vulkan".equalsIgnoreCase(n.backend)) return null;
        var stage = sync.stages().get(VulkanSyncReport.nativeBatch(g.capture, g.nativeBatch, g.nativeStage));
        if (stage == null || stage.device() != g.nativeDevice || stage.queue() != g.nativeQueue || stage.thread() <= 0
                || !stage.buffers().contains(g.nativeBuffer) || stage.end() != g.submitReturn || n.end > stage.begin()
                || g.begin < stage.begin()) return null;
        return stage;
    }

    private static StageGpu stageGpu(Map<VulkanSyncReport.StageKey, StageGpu> stages, VulkanSyncReport.Op op) {
        StageGpu stage = stages.get(VulkanSyncReport.nativeBatch(op.capture(), op.batch(), op.stage()));
        return stage != null ? stage : stages.get(new VulkanSyncReport.StageKey(op.capture(), op.submission(), op.stage()));
    }

    private static void linkSemaphoreScopes(Graph graph, BufferedWriter out, Data data, VulkanSyncReport.Result sync) throws IOException {
        final long allCommands = 0x10000L;
        var stages = new HashMap<VulkanSyncReport.StageKey, StageGpu>();
        for (Gpu g : data.gpu.values()) {
            if (!g.mapped || g.end <= g.begin || !"Vulkan".equalsIgnoreCase(g.backend)) continue;
            Native n = data.natives.get(new Key(g.capture, g.id));
            if (g.recordingId != 0) {
                if (nativeStage(sync, g, n) != null) {
                    var key = VulkanSyncReport.nativeBatch(g.capture, g.nativeBatch, g.nativeStage);
                    stages.compute(key, (k, old) -> old == null ? new StageGpu(g, g) : old.add(g));
                }
                continue;
            }
            Enqueue q = data.enqueues.get(new Key(g.capture, g.buffer));
            if (n == null || n.exceptional || !"Vulkan".equalsIgnoreCase(n.backend) || n.buffer != g.buffer || q == null || q.nativeBuffer == 0 || n.end > q.time) continue;
            Submit s = data.submits.get(new Key(g.capture, q.submission));
            if (s == null || s.result != 0 || s.nativeQueue == 0 || q.time > s.time) continue;
            var key = new VulkanSyncReport.StageKey(g.capture, q.submission, q.stage);
            var nativeStage = sync.stages().get(key);
            if (nativeStage == null || nativeStage.queue() != s.nativeQueue || !nativeStage.buffers().contains(q.nativeBuffer)) continue;
            stages.compute(key, (k, old) -> old == null ? new StageGpu(g, g) : old.add(g));
        }
        for (var match : sync.matches()) {
            var signal = match.signal(); var wait = match.waitOp();
            if (!signal.operation().equals("QUEUE_SIGNAL") || (signal.mask() & allCommands) == 0) continue;
            StageGpu producer = stageGpu(stages, signal);
            if (producer == null) continue;
            Gpu last = producer.last;
            if (wait.operation().equals("HOST_WAIT")) {
                graph.link(out, signal.capture(), link(-last.id, last.end, wait.thread(), wait.end(), "VK_SEMAPHORE_GPU_TO_HOST", wait.sequence(), true),
                        "Observed timeline producer or ordered milestone; ALL_COMMANDS signal, successful host wait; measured region ends during wait; not full GPU completion",
                        wait.thread() > 0 && last.end > wait.begin() && last.end < wait.end());
            } else if (wait.operation().equals("QUEUE_WAIT") && (wait.mask() & allCommands) != 0) {
                StageGpu consumer = stageGpu(stages, wait);
                if (consumer == null) continue;
                Gpu first = consumer.first;
                graph.link(out, signal.capture(), link(-last.id, last.end, -first.id, first.begin, "VK_SEMAPHORE_GPU_TO_GPU", wait.sequence(), true),
                        "Observed semaphore scope and native command buffer/queue join; ALL_COMMANDS on both sides; calibrated GPU regions, not semaphore execution timestamps",
                        last.id != first.id && last.end < first.begin);
            }
        }
    }

    private static Link link(long fromLane, long from, long toLane, long to, String kind, long id, boolean estimate) {
        return new Link(new Point(fromLane, from), new Point(toLane, to), kind, id, estimate);
    }

    private record SignalCandidates(Semaphore first, int count) {}

    private static long writeSemaphoreCandidates(Path recording, Data data, String preamble) throws IOException {
        var signals = new HashMap<SemaphoreKey, SignalCandidates>();
        for (Semaphore s : data.semaphores) {
            Submit submitted = data.submits.get(new Key(s.capture, s.submission));
            if (!s.signal || s.handle == 0 || s.value == 0 || s.stage < 0 || submitted == null || submitted.result != 0) continue;
            var key = new SemaphoreKey(s.capture, s.handle, s.value);
            signals.compute(key, (k, old) -> old == null ? new SignalCandidates(s, 1)
                    : new SignalCandidates(old.first, old.count + 1));
        }
        long rows = 0;
        try (var out = open(recording, ".semaphore-candidates.tsv")) {
            line(out, preamble);
            line(out, "# Candidate lookup only, never graph edges. Equal nonzero raw handle/value is not proof of semaphore type, lifetime, or GPU producer. Timeline waits can also be satisfied by greater values or external/host signals; binary and zero-value operations are unresolved.");
            line(out, "capture_id\twait_sequence\twait_submission\twait_stage\thandle\tvalue\tretained_exact_successful_signals\tcandidate_signal_sequence\tcandidate_submission\tcandidate_stage\tstatus");
            for (Semaphore w : data.semaphores) {
                if (w.signal) continue;
                rows++;
                Submit submitted = data.submits.get(new Key(w.capture, w.submission));
                SignalCandidates found = signals.get(new SemaphoreKey(w.capture, w.handle, w.value));
                boolean eligible = w.handle != 0 && w.value != 0 && w.stage >= 0 && submitted != null && submitted.result == 0;
                Semaphore candidate = eligible && found != null && found.count == 1 && found.first.submission != w.submission
                        ? found.first : null;
                String status = !eligible ? "UNRESOLVED_WAIT" : found == null ? "NO_EXACT_RETAINED_SIGNAL"
                        : candidate == null ? "AMBIGUOUS_OR_SAME_SUBMISSION" : "CANDIDATE_ONLY";
                row(out, w.capture, w.sequence, w.submission, w.stage, Long.toUnsignedString(w.handle),
                        Long.toUnsignedString(w.value), !eligible ? null : found == null ? 0 : found.count,
                        candidate == null ? null : candidate.sequence, candidate == null ? null : candidate.submission,
                        candidate == null ? null : candidate.stage, status);
            }
        }
        return rows;
    }

    private static BufferedWriter open(Path recording, String suffix) throws IOException {
        return Files.newBufferedWriter(recording.resolveSibling(recording.getFileName() + suffix));
    }
    private static void line(BufferedWriter out, String line) throws IOException { out.write(line); out.newLine(); }
    private static String singleLine(String value) { return value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' '); }
    private static void row(BufferedWriter out, Object... cells) throws IOException {
        for (int i = 0; i < cells.length; i++) {
            if (i != 0) out.write('\t');
            if (cells[i] != null) out.write(singleLine(cells[i].toString()));
        }
        out.newLine();
    }
}
