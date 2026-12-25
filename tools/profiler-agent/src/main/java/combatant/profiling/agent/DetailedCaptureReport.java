/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.profiling.agent;

import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordingFile;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

final class DetailedCaptureReport {
    private static final int MAX_JOIN_KEYS = 500_000;
    private static final int MAX_METHOD_GROUPS = 100_000;
    private record Key(long capture, long id) {}
    private record Interval(long elapsed, long startTicks, long endTicks, int bits, double period,
                            int family, long deviceGeneration, boolean estimated, long start, long end,
                            long uncertainty, long referenceTicks, long referenceNanos, String clockStatus, boolean tracySubmitted,
                            int anchors, long secondTicks, long secondNanos, long secondUncertainty, Long anchorDelta,
                            long nativeQueue, long nativeDevice, long nativeBatch, int nativeStage, long nativeBuffer,
                            long recordingId, long nativeSubmitReturn) {
        static Interval read(RecordedEvent e) {
            return new Interval(e.getLong("elapsedNanos"), e.getLong("gpuStartTicks"), e.getLong("gpuEndTicks"),
                    e.getInt("timestampValidBits"), e.getDouble("timestampPeriodNanos"), e.getInt("queueFamily"),
                    e.getLong("contextGeneration"), e.getBoolean("clockEstimated"), e.getLong("estimatedCpuStartNanos"),
                    e.getLong("estimatedCpuEndNanos"), e.getLong("clockSampleUncertaintyNanos"),
                    e.getLong("clockReferenceTicks"), e.getLong("clockReferenceNanos"), e.getString("clockStatus"),
                    e.hasField("tracyGpuSubmitted") && e.getBoolean("tracyGpuSubmitted"),
                    e.hasField("clockAnchorCount") ? e.getInt("clockAnchorCount") : e.getBoolean("clockEstimated") ? 1 : 0,
                    e.hasField("clockSecondReferenceTicks") ? e.getLong("clockSecondReferenceTicks") : 0,
                    e.hasField("clockSecondReferenceNanos") ? e.getLong("clockSecondReferenceNanos") : 0,
                    e.hasField("clockSecondSampleUncertaintyNanos") ? e.getLong("clockSecondSampleUncertaintyNanos") : 0,
                    e.hasField("clockAnchorDeltaKnown") && e.getBoolean("clockAnchorDeltaKnown") ? e.getLong("clockAnchorDeltaNanos") : null,
                    optionalLong(e, "nativeQueue"), optionalLong(e, "nativeDeviceId"), optionalLong(e, "nativeBatchId"),
                    e.hasField("nativeSubmitStage") ? e.getInt("nativeSubmitStage") : -1,
                    optionalLong(e, "nativeCommandBuffer"), optionalLong(e, "commandRecordingId"), optionalLong(e, "nativeSubmitReturnNanos"));
        }
    }
    private static String unsignedOrNull(long value) { return value == 0 ? null : Long.toUnsignedString(value); }
    private static Long nonzeroOrNull(long value) { return value == 0 ? null : value; }
    private static long optionalLong(RecordedEvent e, String field) { return e.hasField(field) ? e.getLong(field) : 0; }
    private record Enqueue(long submission, long nanos, long frame, int stage) {}
    private record Submit(long queue, int family, int result, long nanos, long frame) {}
    private record MethodKey(long capture, long thread, String method) {}
    private static final MethodKey OTHER_METHODS = new MethodKey(0, 0, "GROUP_OVERFLOW");

    private static final class Span {
        final Key key;
        final long parent, thread, frame, task, start, end, wall, cpu;
        final String method;
        final int depth;
        final boolean exceptional;
        long childCoverage;
        int children, invalidChildren, overlappingChildren;

        Span(RecordedEvent e) {
            key = key(e, "spanId");
            parent = e.getLong("parentSpanId"); thread = e.getLong("javaThreadId");
            frame = e.getLong("observedFrameId"); task = e.getLong("taskId");
            start = e.getLong("startNanos"); end = e.getLong("endNanos");
            wall = e.getLong("wallNanos"); cpu = e.getLong("threadCpuNanos");
            method = e.getString("method"); depth = e.getInt("depth"); exceptional = e.getBoolean("exceptional");
        }

        long uncovered() { return Math.max(0, wall - childCoverage); }
    }

    private static final class MethodStats {
        long count, totalWall, uncovered, maxWall, maxUncovered, cpuTotal, cpuKnown, exceptions, invalid;
        void add(Span s) {
            count++; totalWall += s.wall; uncovered += s.uncovered();
            maxWall = Math.max(maxWall, s.wall); maxUncovered = Math.max(maxUncovered, s.uncovered());
            if (s.cpu >= 0) { cpuKnown++; cpuTotal += s.cpu; }
            if (s.exceptional) exceptions++;
            if (s.invalidChildren != 0 || s.overlappingChildren != 0) invalid++;
        }
    }

    static String write(Path recording) throws IOException {
        var intervals = new HashMap<Key, Interval>();
        var enqueues = new HashMap<Key, Enqueue>();
        var submits = new HashMap<Key, Submit>();
        var ambiguousEnqueues = new HashSet<Key>();
        var ambiguousSubmits = new HashSet<Key>();
        var spans = new HashMap<Key, Span>();
        long joinDropped = 0, dataLoss = 0, nativeRows = 0, taskRows = 0, spanRows = 0;
        try (RecordingFile input = new RecordingFile(recording)) {
            while (input.hasMoreEvents()) {
                RecordedEvent event = input.readEvent();
                switch (event.getEventType().getName()) {
                    case "jdk.DataLoss" -> dataLoss++;
                    case "combatant.NativeGpuCall" -> nativeRows++;
                    case "combatant.TaskExecution" -> taskRows++;
                    case "combatant.GpuInterval" -> {
                        if (!retain(intervals, key(event, "regionId"), Interval.read(event))) joinDropped++;
                    }
                    case "combatant.TraceSpan" -> {
                        spanRows++;
                        Span span = new Span(event);
                        if (!retain(spans, span.key, span)) joinDropped++;
                    }
                    case "combatant.GpuSubmission" -> {
                        if ("ENQUEUED".equals(event.getString("phase"))) {
                            Enqueue value = new Enqueue(event.getLong("submissionId"), event.getLong("monotonicNanos"), event.getLong("frameId"),
                                    event.hasField("stage") ? event.getInt("stage") : -1);
                            if (event.getLong("commandBufferId") != 0) {
                                Key buffer = key(event, "commandBufferId");
                                if (!ambiguousEnqueues.contains(buffer)) {
                                    if (enqueues.containsKey(buffer)) { enqueues.remove(buffer); ambiguousEnqueues.add(buffer); }
                                    else if (enqueues.size() + ambiguousEnqueues.size() >= MAX_JOIN_KEYS) joinDropped++;
                                    else enqueues.put(buffer, value);
                                }
                            }
                        } else if (event.getBoolean("resultKnown")) {
                            Submit value = new Submit(event.getLong("queueId"), event.getInt("queueFamily"), event.getInt("vkResult"),
                                    event.getLong("monotonicNanos"), event.getLong("frameId"));
                            Key submission = key(event, "submissionId");
                            if (!ambiguousSubmits.contains(submission)) {
                                if (submits.containsKey(submission)) { submits.remove(submission); ambiguousSubmits.add(submission); }
                                else if (submits.size() + ambiguousSubmits.size() >= MAX_JOIN_KEYS) joinDropped++;
                                else submits.put(submission, value);
                            }
                        }
                    }
                    default -> { }
                }
            }
        }
        computeChildCoverage(spans);
        String preamble = "# JFR retained events only; loss_events=" + dataLoss + "; join_keys_dropped=" + joinDropped
                + "; join_limit_per_type=" + MAX_JOIN_KEYS + "; ambiguous_buffers=" + ambiguousEnqueues.size()
                + "; ambiguous_submissions=" + ambiguousSubmits.size();
        if (nativeRows != 0) writeCalls(recording, intervals, enqueues, submits, spans, preamble);
        if (spanRows != 0) writeSpans(recording, spans, preamble);
        if (taskRows != 0) writeTasks(recording, preamble);
        return "nativeRows=" + nativeRows + ", spanRows=" + spanRows + ", taskRows=" + taskRows + ", joinKeysDropped=" + joinDropped;
    }

    private static Key key(RecordedEvent e, String field) { return new Key(e.getLong("captureId"), e.getLong(field)); }

    private static <T> boolean retain(Map<Key, T> map, Key key, T value) {
        if (map.size() >= MAX_JOIN_KEYS && !map.containsKey(key)) return false;
        map.put(key, value);
        return true;
    }

    private static void computeChildCoverage(Map<Key, Span> spans) {
        var children = new ArrayList<Span>();
        for (Span s : spans.values()) if (s.parent != 0) children.add(s);
        children.sort(Comparator.comparingLong((Span s) -> s.key.capture).thenComparingLong(s -> s.parent)
                .thenComparingLong(s -> s.start).thenComparingLong(s -> s.end));
        Span previousParent = null;
        long coveredUntil = 0;
        for (Span child : children) {
            Span parent = spans.get(new Key(child.key.capture, child.parent));
            if (parent == null) continue;
            if (previousParent != parent) { previousParent = parent; coveredUntil = parent.start; }
            if (child.thread != parent.thread || child.start < parent.start || child.end > parent.end || child.end < child.start) {
                parent.invalidChildren++;
                continue;
            }
            parent.children++;
            if (child.start < coveredUntil) parent.overlappingChildren++;
            long uncoveredStart = Math.max(coveredUntil, child.start);
            if (child.end > uncoveredStart) parent.childCoverage += child.end - uncoveredStart;
            coveredUntil = Math.max(coveredUntil, child.end);
        }
    }

    private static void writeCalls(Path recording, Map<Key, Interval> intervals, Map<Key, Enqueue> enqueues,
                                   Map<Key, Submit> submits, Map<Key, Span> spans, String preamble) throws IOException {
        try (BufferedWriter out = open(recording, ".calls.tsv"); RecordingFile input = new RecordingFile(recording)) {
            line(out, preamble);
            line(out, "# Missing GPU or submission data is blank, not zero; submit return is not GPU execution start.");
            line(out, "# GPU alignment is estimated; Vulkan may interpolate between two checked anchors. Anchor disagreement and sample brackets are not bounds on nonlinear clock drift. GPU interval is not shader self time.");
            line(out, "capture_id\tregion_id\tframe_id\tjava_thread_id\tparent_span_id\tparent_method\ttask_id\tbackend\tkind\tcaller\tnative_operation\tinteger_arguments\tlogical_draws\tpass_id\tpass_label\tpass_width\tpass_height\tcolor_attachments\tdepth_attachment\tpipeline_name\tcommand_label\tnative_pipeline\tprogram_pipeline\tcommand_buffer_id\tsubmission_id\tsubmit_stage\tenqueue_frame\tenqueue_ns\tqueue_id\tqueue_family\tsubmit_frame\tvk_result\tsubmit_return_ns\trecord_to_submit_return_ns\tcpu_begin_ns\tcpu_end_ns\tcpu_native_wall_ns\tobserver_setup_ns\texceptional\ttimestamp_issued\ttracy_gpu_zone_issued\ttracy_gpu_submitted\ttiming_status\tgpu_interval_ns\tgpu_start_ticks\tgpu_end_ticks\ttimestamp_valid_bits\ttimestamp_period_ns\tdevice_generation\tclock_status\tclock_reference_ticks\tclock_reference_ns\tclock_sample_uncertainty_ns\tclock_anchor_count\tclock_second_reference_ticks\tclock_second_reference_ns\tclock_second_sample_uncertainty_ns\tclock_anchor_delta_ns\tgpu_estimated_cpu_begin_ns\tgpu_estimated_cpu_end_ns\tnative_device_id\tnative_queue_handle\tnative_batch_id\tnative_submit_stage\tnative_command_buffer\tcommand_recording_id\tnative_submit_return_ns\tstack");
            while (input.hasMoreEvents()) {
                RecordedEvent e = input.readEvent();
                if (!"combatant.NativeGpuCall".equals(e.getEventType().getName())) continue;
                long capture = e.getLong("captureId"), region = e.getLong("regionId");
                long parentId = e.getLong("parentSpanId"), buffer = e.getLong("commandBufferId"), cpuEnd = e.getLong("cpuEndNanos");
                Span parent = spans.get(new Key(capture, parentId));
                Interval gpu = intervals.get(new Key(capture, region));
                Enqueue enqueue = enqueues.get(new Key(capture, buffer));
                if (enqueue != null && enqueue.nanos < cpuEnd) enqueue = null;
                Submit submit = enqueue == null ? null : submits.get(new Key(capture, enqueue.submission));
                if (submit != null && submit.nanos < enqueue.nanos) submit = null;
                Integer queueFamily = gpu != null && gpu.family >= 0 ? Integer.valueOf(gpu.family)
                        : submit != null ? Integer.valueOf(submit.family)
                        : e.hasField("recordingQueueFamily") && e.getInt("recordingQueueFamily") >= 0 ? Integer.valueOf(e.getInt("recordingQueueFamily")) : null;
                row(out, capture, region, e.getLong("frameId"), e.getLong("javaThreadId"), parentId,
                        parent == null ? null : parent.method, parent == null ? null : parent.task,
                        e.getString("backend"), e.getString("kind"), e.getString("method"), e.getString("operation"),
                        e.getString("integerArguments"), e.getInt("logicalDraws"), e.getLong("passId"), e.getString("passLabel"),
                        e.getInt("passWidth"), e.getInt("passHeight"), e.getInt("colorAttachments"), e.getBoolean("depthAttachment"),
                        e.getString("pipelineName"), e.getString("commandLabel"), Long.toUnsignedString(e.getLong("nativePipeline")),
                        Long.toUnsignedString(e.getLong("nativeProgramPipeline")), buffer,
                        enqueue == null ? null : enqueue.submission, enqueue == null || enqueue.stage < 0 ? null : enqueue.stage, enqueue == null ? null : enqueue.frame, enqueue == null ? null : enqueue.nanos,
                        submit == null ? null : submit.queue, queueFamily,
                        submit == null ? null : submit.frame, submit == null ? null : submit.result, submit == null ? null : submit.nanos,
                        submit == null || submit.nanos - cpuEnd < 0 ? null : submit.nanos - cpuEnd,
                        e.getLong("cpuStartNanos"), cpuEnd, e.getLong("cpuElapsedNanos"), e.getLong("observerSetupNanos"),
                        e.getBoolean("exceptional"), e.getBoolean("gpuTimestampIssued"),
                        e.hasField("tracyGpuZoneIssued") ? e.getBoolean("tracyGpuZoneIssued") : null,
                        gpu == null ? null : gpu.tracySubmitted, e.getString("timingStatus"),
                        gpu == null ? null : gpu.elapsed, gpu == null ? null : Long.toUnsignedString(gpu.startTicks),
                        gpu == null ? null : Long.toUnsignedString(gpu.endTicks), gpu == null ? null : gpu.bits,
                        gpu == null ? null : gpu.period, gpu == null ? null : gpu.deviceGeneration, gpu == null ? null : gpu.clockStatus,
                        gpu == null || gpu.anchors == 0 ? null : Long.toUnsignedString(gpu.referenceTicks),
                        gpu == null || gpu.anchors == 0 ? null : gpu.referenceNanos, gpu == null || gpu.anchors == 0 ? null : gpu.uncertainty,
                        gpu == null ? null : gpu.anchors,
                        gpu == null || gpu.anchors < 2 ? null : Long.toUnsignedString(gpu.secondTicks),
                        gpu == null || gpu.anchors < 2 ? null : gpu.secondNanos,
                        gpu == null || gpu.anchors < 2 ? null : gpu.secondUncertainty,
                        gpu == null ? null : gpu.anchorDelta,
                        gpu == null || !gpu.estimated ? null : gpu.start, gpu == null || !gpu.estimated ? null : gpu.end,
                        gpu == null || gpu.nativeDevice == 0 ? null : gpu.nativeDevice,
                        gpu == null || gpu.nativeQueue == 0 ? null : Long.toUnsignedString(gpu.nativeQueue),
                        gpu == null || gpu.nativeBatch == 0 ? null : gpu.nativeBatch,
                        gpu == null || gpu.nativeStage < 0 ? null : gpu.nativeStage,
                        unsignedOrNull(gpu == null ? optionalLong(e, "nativeCommandBuffer") : gpu.nativeBuffer),
                        nonzeroOrNull(gpu == null ? optionalLong(e, "commandRecordingId") : gpu.recordingId),
                        gpu == null || gpu.nativeQueue == 0 ? null : gpu.nativeSubmitReturn,
                        stack(e));
            }
        }
    }

    private static void writeSpans(Path recording, Map<Key, Span> spans, String preamble) throws IOException {
        var groups = new HashMap<MethodKey, MethodStats>();
        try (BufferedWriter out = open(recording, ".spans.tsv"); RecordingFile input = new RecordingFile(recording)) {
            line(out, preamble);
            line(out, "# Uncovered wall = inclusive wall minus union of retained direct same-thread children. It includes untraced work and observer overhead; not exact exclusive CPU time.");
            line(out, "capture_id\tspan_id\tparent_span_id\tparent_retained\tthread_id\tframe_id\ttask_id\tdepth\tmethod\tstart_ns\tend_ns\tinclusive_wall_ns\tinclusive_thread_cpu_ns\tobserved_child_coverage_ns\tobserved_uncovered_wall_ns\tretained_children\tinvalid_children\toverlapping_children\texceptional");
            while (input.hasMoreEvents()) {
                RecordedEvent event = input.readEvent();
                if (!"combatant.TraceSpan".equals(event.getEventType().getName())) continue;
                Key key = key(event, "spanId");
                Span retained = spans.get(key);
                Span s = retained == null ? new Span(event) : retained;
                row(out, key.capture, key.id, s.parent, s.parent == 0 ? null : spans.containsKey(new Key(key.capture, s.parent)),
                        s.thread, s.frame, s.task, s.depth, s.method, s.start, s.end, s.wall, s.cpu < 0 ? null : s.cpu,
                        retained == null ? null : s.childCoverage, retained == null ? null : s.uncovered(),
                        retained == null ? null : s.children, retained == null ? null : s.invalidChildren,
                        retained == null ? null : s.overlappingChildren, s.exceptional);
                if (retained == null) continue;
                MethodKey method = new MethodKey(key.capture, s.thread, s.method);
                if (groups.size() >= MAX_METHOD_GROUPS && !groups.containsKey(method)) method = OTHER_METHODS;
                groups.computeIfAbsent(method, ignored -> new MethodStats()).add(s);
            }
        }
        var ordered = new ArrayList<>(groups.entrySet());
        ordered.sort(Comparator.<Map.Entry<MethodKey, MethodStats>>comparingLong(e -> e.getValue().uncovered).reversed());
        try (BufferedWriter out = open(recording, ".methods.tsv")) {
            line(out, preamble);
            line(out, "# Only joined spans; sums across threads or recursive inclusive durations are not frame time.");
            line(out, "capture_id\tthread_id\tmethod\tcalls\tinclusive_wall_sum_ns\tobserved_uncovered_wall_sum_ns\tmax_wall_ns\tmax_uncovered_wall_ns\tthread_cpu_known_calls\tinclusive_thread_cpu_sum_ns\texceptional_calls\tinvalid_child_coverage_calls");
            for (var entry : ordered) {
                var key = entry.getKey(); var s = entry.getValue();
                row(out, key.capture, key.thread, key.method, s.count, s.totalWall, s.uncovered, s.maxWall, s.maxUncovered,
                        s.cpuKnown, s.cpuKnown == 0 ? null : s.cpuTotal, s.exceptions, s.invalid);
            }
        }
    }

    private static void writeTasks(Path recording, String preamble) throws IOException {
        try (BufferedWriter out = open(recording, ".tasks.tsv"); RecordingFile input = new RecordingFile(recording)) {
            line(out, preamble);
            line(out, "# TaskScope enqueue/dispatch/return edges only. A task ending does not prove that a frame awaited it.");
            line(out, "capture_id\ttask_id\tsubmitting_span_id\tobserved_frame_id\tsubmit_thread_id\tdispatch_thread_id\tenqueue_ns\tdispatch_ns\tend_ns\tqueue_delay_ns\texecution_wall_ns\toutcome");
            while (input.hasMoreEvents()) {
                RecordedEvent e = input.readEvent();
                if (!"combatant.TaskExecution".equals(e.getEventType().getName())) continue;
                long queued = e.getLong("queuedNanos"), dispatch = e.getLong("dispatchNanos"), end = e.getLong("endNanos");
                boolean dispatched = e.getLong("dispatchThreadId") >= 0;
                row(out, e.getLong("captureId"), e.getLong("taskId"), e.getLong("submittingSpanId"), e.getLong("observedFrameId"),
                        e.getLong("submittingThreadId"), dispatched ? e.getLong("dispatchThreadId") : null, queued,
                        dispatched ? dispatch : null, end, dispatched && dispatch - queued >= 0 ? dispatch - queued : null,
                        dispatched && end - dispatch >= 0 ? end - dispatch : null, e.getString("outcome"));
            }
        }
    }

    static String stack(RecordedEvent event) {
        var stack = event.getStackTrace();
        if (stack == null) return "";
        StringBuilder text = new StringBuilder();
        for (RecordedFrame frame : stack.getFrames()) {
            var method = frame.getMethod();
            if (method == null) continue;
            if (!text.isEmpty()) text.append(" <- ");
            text.append(method.getType().getName()).append('#').append(method.getName()).append(method.getDescriptor());
            if (frame.getLineNumber() >= 0) text.append(':').append(frame.getLineNumber());
        }
        if (stack.isTruncated()) text.append(" [truncated]");
        return text.toString();
    }

    private static BufferedWriter open(Path recording, String suffix) throws IOException {
        return Files.newBufferedWriter(recording.resolveSibling(recording.getFileName() + suffix));
    }

    private static void line(BufferedWriter writer, String line) throws IOException { writer.write(line); writer.newLine(); }

    private static void row(BufferedWriter writer, Object... cells) throws IOException {
        for (int i = 0; i < cells.length; i++) {
            if (i != 0) writer.write('\t');
            if (cells[i] != null) writer.write(cells[i].toString().replace('\t', ' ').replace('\r', ' ').replace('\n', ' '));
        }
        writer.newLine();
    }
}
