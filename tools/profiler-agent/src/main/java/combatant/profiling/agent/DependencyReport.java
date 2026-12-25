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
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class DependencyReport {
    private static final int MAX_KEYS = 500_000;
    private static final int MAX_FRAMES = 100_000;
    private static final long MAX_ANCHOR_DISTANCE = 5_000_000_000L;
    private static final long MAX_MAPPING_DISAGREEMENT = 2_000_000L;
    private static final long MAX_FRAME_INTERVAL = 600_000_000_000L;
    private static final long MAX_ASSIGNMENTS = 4_000_000L;
    private static final Set<String> JVM_WAITS = Set.of("jdk.ThreadPark", "jdk.JavaMonitorEnter",
            "jdk.JavaMonitorWait", "jdk.ThreadSleep", "jdk.FileRead", "jdk.FileWrite", "jdk.SocketRead", "jdk.SocketWrite");
    private enum Kind { TRACE, NATIVE_CALL, NATIVE_BOUNDARY, JVM_WAIT, TASK_AWAIT, GC_PAUSE, GPU_ESTIMATE }
    private record Key(long capture, long id) {}
    private record Anchor(Instant jfr, long before, long after) {
        long mid() { return before + (after - before) / 2; }
    }
    private record Estimate(long nanos, long bracket, Long adjacentDelta) {}
    private record Mark(long capture, long frame, long count, long nanos, long thread) {}
    private record Interval(long start, long end, long thread, Kind kind, String source, long id) {}
    record MappedWait(long start, long end, long thread, boolean gc, String source) {}
    record Result(String summary, List<MappedWait> mappedWaits, long omittedMappedWaits) {}
    private record Task(long thread, long dispatch, long end, String outcome) {}
    private record Submission(long queue, int family, int result, long nanos) {}
    private record Trigger(long capture, long frame, long count, long nanos, long interval, long threshold,
                           int pre, int post, String reason) {}
    private record ArmSummary(long capture, long origin, long end, boolean triggered, long threshold, int pre,
                              int post, int arm, String stopReason) {}
    private static final class Coverage {
        long union, last, peak;
        boolean observed;
        String peakSource = "";
        long peakId;
        void add(long start, long end, Interval value) {
            if (end <= start) return;
            if (!observed || start >= last) union += end - start;
            else if (end > last) union += end - last;
            last = observed ? Math.max(last, end) : end;
            if (!observed || end - start > peak) {
                peak = end - start; peakSource = value.source; peakId = value.id;
            }
            observed = true;
        }
    }
    private static final class FrameWindow {
        final Mark present;
        final long start, end;
        final Long begin;
        final Coverage[] coverage = new Coverage[Kind.values().length];
        final Coverage waitUnion = new Coverage();
        FrameWindow(Mark previous, Mark present, Mark begin) {
            this.present = present; this.start = previous.nanos; this.end = present.nanos;
            this.begin = begin != null && begin.thread == present.thread && begin.nanos >= start && begin.nanos <= end
                    ? begin.nanos : null;
            for (int i = 0; i < coverage.length; i++) coverage[i] = new Coverage();
        }
        void add(Interval v) {
            if (v.kind != Kind.GC_PAUSE && v.kind != Kind.GPU_ESTIMATE && v.thread != present.thread) return;
            long from = Math.max(start, v.start), to = Math.min(end, v.end);
            coverage[v.kind.ordinal()].add(from, to, v);
            if (v.kind == Kind.JVM_WAIT || v.kind == Kind.TASK_AWAIT || v.kind == Kind.GC_PAUSE)
                waitUnion.add(from, to, v);
        }
    }

    static Result write(Path recording) throws IOException {
        var anchors = new ArrayList<Anchor>();
        var presents = new ArrayList<Mark>();
        var begins = new HashMap<Key, Mark>();
        var tasks = new HashMap<Key, Task>();
        var submissions = new HashMap<Key, Submission>();
        long omittedKeys = 0, losses = 0;
        Trigger trigger = null;
        ArmSummary arm = null;
        try (RecordingFile in = new RecordingFile(recording)) {
            while (in.hasMoreEvents()) {
                var e = in.readEvent();
                String type = e.getEventType().getName();
                switch (type) {
                    case "jdk.DataLoss" -> losses++;
                    case "combatant.CaptureTrigger" -> trigger = new Trigger(e.getLong("captureId"), e.getLong("frameId"),
                            e.getLong("presentedCount"), e.getLong("monotonicNanos"), e.getLong("intervalNanos"),
                            e.getLong("thresholdNanos"), e.getInt("preSeconds"), e.getInt("postSeconds"), e.getString("reason"));
                    case "combatant.CaptureSummary" -> {
                        if (e.hasField("triggerArmed") && e.getBoolean("triggerArmed"))
                            arm = new ArmSummary(e.getLong("captureId"), e.getLong("originNanos"), e.getLong("endNanos"),
                                    e.getBoolean("triggered"), e.getLong("triggerThresholdNanos"), e.getInt("preSeconds"),
                                    e.getInt("secondsLimit"), e.getInt("armSeconds"), e.getString("stopReason"));
                    }
                    case "combatant.TraceFrame", "combatant.FrameBegin" -> {
                        boolean present = type.equals("combatant.TraceFrame");
                        var mark = new Mark(e.getLong("captureId"), e.getLong("frameId"),
                                present ? e.getLong("presentedCount") : 0, e.getLong("monotonicNanos"), thread(e));
                        if (present) {
                            if (presents.size() < MAX_FRAMES) presents.add(mark); else omittedKeys++;
                        } else if (!retain(begins, new Key(mark.capture, mark.frame), mark, MAX_FRAMES)) omittedKeys++;
                        if (e.hasField("clockBeforeNanos") && e.hasField("clockAfterNanos")) {
                            long before = e.getLong("clockBeforeNanos"), after = e.getLong("clockAfterNanos");
                            if (after >= before && after - before <= MAX_ANCHOR_DISTANCE) {
                                if (anchors.size() < MAX_FRAMES * 2) anchors.add(new Anchor(e.getStartTime(), before, after));
                                else omittedKeys++;
                            }
                        }
                    }
                    case "combatant.TaskExecution" -> {
                        if (!retain(tasks, key(e, "taskId"), new Task(e.getLong("dispatchThreadId"),
                                e.getLong("dispatchNanos"), e.getLong("endNanos"), e.getString("outcome")), MAX_KEYS)) omittedKeys++;
                    }
                    case "combatant.GpuSubmission" -> {
                        if (e.getBoolean("resultKnown") && !retain(submissions, key(e, "submissionId"),
                                new Submission(e.getLong("queueId"), e.getInt("queueFamily"), e.getInt("vkResult"),
                                        e.getLong("monotonicNanos")), MAX_KEYS)) omittedKeys++;
                    }
                    default -> { }
                }
            }
        }
        anchors.sort(Comparator.comparing(Anchor::jfr));
        presents.sort(Comparator.comparingLong(Mark::capture).thenComparingLong(Mark::count));
        var frames = new ArrayList<FrameWindow>();
        for (int i = 1; i < presents.size(); i++) {
            Mark previous = presents.get(i - 1), current = presents.get(i);
            long duration = current.nanos - previous.nanos;
            if (current.capture == previous.capture && current.count == previous.count + 1
                    && current.thread > 0 && current.thread == previous.thread && duration > 0 && duration <= MAX_FRAME_INTERVAL)
                frames.add(new FrameWindow(previous, current, begins.get(new Key(current.capture, current.frame))));
        }
        frames.sort(Comparator.comparingLong(f -> f.start));
        if (arm != null || trigger != null) writeTrigger(recording, arm, trigger, presents, losses, omittedKeys);
        var frameThreads = new java.util.HashSet<Long>();
        for (FrameWindow frame : frames) frameThreads.add(frame.present.thread);
        var intervals = new ArrayList<Interval>();
        var mappedWaits = new ArrayList<MappedWait>();
        long omittedMappedWaits = 0;
        long omittedIntervals = 0, waits = 0, unmappedWaits = 0, awaits = 0, semaphores = 0, submissionsWritten = 0;
        long samples = 0, omittedSamples = 0, unmappedSamples = 0;
        String preamble = "# Retained events only; JFR loss_events=" + losses + "; omitted_join_keys=" + omittedKeys;
        try (var waitOut = open(recording, ".waits.tsv"); var awaitOut = open(recording, ".awaits.tsv");
             var semaphoreOut = open(recording, ".semaphores.tsv"); var submitOut = open(recording, ".submissions.tsv");
             var sampleOut = open(recording, ".samples.tsv"); RecordingFile in = new RecordingFile(recording)) {
            line(waitOut, preamble);
            line(waitOut, "# JVM operation wall intervals, not proof of runnable/blocked state throughout; 1 ms capture threshold for selected wait events. Clock mapping is estimated; >2 ms adjacent-anchor disagreement or duration distortion is rejected. Adjacent delta is not a guaranteed error bound.");
            line(waitOut, "event\tthread_id\tutc_start\tduration_ns\testimated_begin_ns\testimated_end_ns\tbegin_anchor_bracket_ns\tend_anchor_bracket_ns\tbegin_adjacent_delta_ns\tend_adjacent_delta_ns\tstack");
            line(awaitOut, preamble);
            line(awaitOut, "# Observed TaskScope.Task.await call. A normal return proves Future.get returned normally, not that the whole duration was spent waiting for worker execution. Exceptional returns may be timeout, interruption, cancellation or failure.");
            line(awaitOut, "capture_id\tawait_id\ttask_id\tparent_span_id\tobserved_frame_id\tawait_thread_id\tbegin_ns\tend_ns\twall_ns\texceptional\tworker_thread_id\tworker_dispatch_ns\tworker_end_ns\tworker_outcome\tworker_execution_overlap_ns");
            line(semaphoreOut, preamble);
            line(semaphoreOut, "# Successful Java recording of a semaphore operation in a submit stage; VkResult belongs to submission. Raw handles may be reused. No signal/wait pairing or GPU completion inferred from handle/value alone.");
            line(semaphoreOut, "capture_id\tsequence\tsubmission_id\tstage\tobserved_frame_id\tthread_id\trecorded_ns\toperation\tsemaphore_handle\tvalue\tstage_mask\tqueue_id\tqueue_family\tvk_result\tsubmit_return_ns");
            line(submitOut, preamble);
            line(submitOut, "# Buffer ID zero means unobserved command-buffer identity; successful submit does not imply completion.");
            line(submitOut, "capture_id\tsubmission_id\tphase\tstage\tbuffer_id\tobserved_frame_id\tmonotonic_ns\tqueue_id\tqueue_family\tvk_result");
            line(sampleOut, preamble);
            line(sampleOut, "# Retained JVM execution/native-method samples, not exact method calls or thread CPU durations. No sample does not imply no work. NativeMethodSample is not a full native/driver stack. Clock mapping and capture phase are estimated from retained RHI anchors; UTC is retained if mapping fails.");
            line(sampleOut, "event\tsampled_thread_id\tsampled_thread_name\tutc_time\testimated_cpu_ns\tanchor_bracket_ns\tadjacent_anchor_delta_ns\tcapture_phase\tstack");
            while (in.hasMoreEvents()) {
                var e = in.readEvent();
                String type = e.getEventType().getName();
                if (type.equals("jdk.ExecutionSample") || type.equals("jdk.NativeMethodSample")) {
                    if (samples >= MAX_KEYS) { omittedSamples++; continue; }
                    samples++;
                    Estimate sample = estimate(anchors, e.getStartTime());
                    if (sample != null && sample.adjacentDelta != null && sample.adjacentDelta > MAX_MAPPING_DISAGREEMENT) sample = null;
                    if (sample == null) unmappedSamples++;
                    var sampled = e.hasField("sampledThread") ? e.getThread("sampledThread") : null;
                    row(sampleOut, type, sampled == null ? null : sampled.getJavaThreadId(),
                            sampled == null ? null : sampled.getJavaName(), e.getStartTime(), sample == null ? null : sample.nanos,
                            sample == null ? null : sample.bracket, sample == null ? null : sample.adjacentDelta,
                            sample == null ? "UNMAPPED" : trigger != null ? (sample.nanos < trigger.nanos ? "PRE_TRIGGER_ESTIMATE" : "POST_TRIGGER_ESTIMATE")
                                    : arm != null ? (arm.triggered ? "UNKNOWN_TRIGGER_MARKER_MISSING" : "ARMED_ONLY") : "IMMEDIATE_OR_UNKNOWN",
                            DetailedCaptureReport.stack(e));
                    continue;
                }
                Interval interval = null;
                if (JVM_WAITS.contains(type) || type.equals("jdk.GCPhasePause")) {
                    waits++;
                    Estimate start = estimate(anchors, e.getStartTime()), end = estimate(anchors, e.getEndTime());
                    if (start == null || end == null || end.nanos < start.nanos
                            || (start.adjacentDelta != null && start.adjacentDelta > MAX_MAPPING_DISAGREEMENT)
                            || (end.adjacentDelta != null && end.adjacentDelta > MAX_MAPPING_DISAGREEMENT)
                            || Math.abs((end.nanos - start.nanos) - e.getDuration().toNanos()) > MAX_MAPPING_DISAGREEMENT) {
                        start = null; end = null; unmappedWaits++;
                    }
                    String stack = DetailedCaptureReport.stack(e);
                    row(waitOut, type, thread(e), e.getStartTime(), e.getDuration().toNanos(),
                            start == null ? null : start.nanos, end == null ? null : end.nanos,
                            start == null ? null : start.bracket, end == null ? null : end.bracket,
                            start == null ? null : start.adjacentDelta, end == null ? null : end.adjacentDelta, stack);
                    if (start != null) {
                        boolean gc = type.equals("jdk.GCPhasePause");
                        interval = new Interval(start.nanos, end.nanos, thread(e),
                                gc ? Kind.GC_PAUSE : Kind.JVM_WAIT, type + " " + firstFrame(stack), 0);
                        if (end.nanos > start.nanos && (gc || interval.thread > 0)) {
                            if (mappedWaits.size() < MAX_KEYS)
                                mappedWaits.add(new MappedWait(interval.start, interval.end, interval.thread, gc, interval.source));
                            else omittedMappedWaits++;
                        }
                    }
                } else switch (type) {
                    case "combatant.TraceSpan" -> interval = new Interval(e.getLong("startNanos"), e.getLong("endNanos"),
                            thread(e), Kind.TRACE, e.getString("method"), e.getLong("spanId"));
                    case "combatant.NativeGpuCall" -> interval = new Interval(e.getLong("cpuStartNanos"), e.getLong("cpuEndNanos"),
                            thread(e), "CPU_BOUNDARY".equals(e.getString("kind")) ? Kind.NATIVE_BOUNDARY : Kind.NATIVE_CALL,
                            e.getString("operation") + " | " + e.getString("method"), e.getLong("regionId"));
                    case "combatant.GpuInterval" -> {
                        if (e.getBoolean("clockEstimated")) interval = new Interval(e.getLong("estimatedCpuStartNanos"),
                                e.getLong("estimatedCpuEndNanos"), 0, Kind.GPU_ESTIMATE,
                                e.getString("operation") + " | " + e.getString("pipelineName"), e.getLong("regionId"));
                    }
                    case "combatant.TaskAwait" -> {
                        awaits++;
                        long start = e.getLong("startNanos"), end = e.getLong("endNanos");
                        long taskId = e.getLong("taskId");
                        Task task = tasks.get(key(e, "taskId"));
                        boolean dispatched = task != null && task.thread > 0 && task.end >= task.dispatch;
                        row(awaitOut, e.getLong("captureId"), e.getLong("awaitId"), taskId == 0 ? null : taskId,
                                e.getLong("parentSpanId"), e.getLong("observedFrameId"), thread(e), start, end,
                                Math.max(0, end - start), e.getBoolean("exceptional"), dispatched ? task.thread : null,
                                dispatched ? task.dispatch : null, dispatched ? task.end : null, task == null ? null : task.outcome,
                                dispatched ? Math.max(0, Math.min(end, task.end) - Math.max(start, task.dispatch)) : null);
                        interval = new Interval(start, end, thread(e), Kind.TASK_AWAIT, "TaskScope.Task.await task=" + taskId,
                                e.getLong("awaitId"));
                    }
                    case "combatant.GpuSemaphore" -> {
                        semaphores++;
                        Submission submit = submissions.get(key(e, "submissionId"));
                        row(semaphoreOut, e.getLong("captureId"), e.getLong("sequence"), e.getLong("submissionId"), e.getInt("stage"),
                                e.getLong("frameId"), thread(e), e.getLong("monotonicNanos"), e.getBoolean("signal") ? "SIGNAL" : "WAIT",
                                Long.toUnsignedString(e.getLong("semaphore")), Long.toUnsignedString(e.getLong("value")),
                                "0x" + Long.toUnsignedString(e.getLong("stageMask"), 16), submit == null ? null : submit.queue,
                                submit == null ? null : submit.family, submit == null ? null : submit.result, submit == null ? null : submit.nanos);
                    }
                    case "combatant.GpuSubmission" -> {
                        submissionsWritten++;
                        Submission submit = submissions.get(key(e, "submissionId"));
                        row(submitOut, e.getLong("captureId"), e.getLong("submissionId"), e.getString("phase"),
                                e.hasField("stage") && e.getInt("stage") >= 0 ? e.getInt("stage") : null,
                                e.getLong("commandBufferId"), e.getLong("frameId"), e.getLong("monotonicNanos"),
                                submit == null ? null : submit.queue, submit == null ? null : submit.family, submit == null ? null : submit.result);
                    }
                    default -> { }
                }
                if (interval != null && interval.end > interval.start && !frames.isEmpty()
                        && (interval.kind == Kind.GPU_ESTIMATE || interval.kind == Kind.GC_PAUSE || frameThreads.contains(interval.thread))) {
                    if (intervals.size() < MAX_KEYS) intervals.add(interval); else omittedIntervals++;
                }
            }
        }
        // Sorted starts let each category accumulate a clipped interval union without retaining per-frame lists.
        intervals.sort(Comparator.comparingLong(Interval::start));
        long assignments = 0;
        boolean limited = false;
        outer: for (Interval v : intervals) {
            for (int i = firstOverlap(frames, v.start); i < frames.size(); i++) {
                FrameWindow f = frames.get(i);
                if (f.start >= v.end) break;
                if (++assignments > MAX_ASSIGNMENTS) { limited = true; break outer; }
                f.add(v);
            }
        }
        try (var out = open(recording, ".bottlenecks.tsv")) {
            line(out, preamble + "; omitted_intervals=" + omittedIntervals + "; assignment_limit_hit=" + limited
                    + "; unmapped_jvm_events=" + unmappedWaits);
            line(out, "# Windows between consecutive retained RHI frame-presented markers on the same thread, not display scan-out. Worker work is excluded unless an observed await overlaps this thread. GPU estimated overlap is not busy time or a proven dependency. Categories overlap; never sum them.");
            line(out, "# Observed wait union covers selected JVM operation intervals, Task.await and GC pauses; it is not exact blocked time. No retained interval means blank, not zero. Missing coverage remains unknown.");
            var columns = new StringBuilder("capture_id\tframe_id\tpresented_count\tthread_id\twindow_begin_ns\twindow_end_ns\twindow_wall_ns\trhi_begin_ns\tbefore_rhi_begin_ns\tobserved_wait_union_ns\tcapture_phase");
            for (Kind kind : Kind.values()) {
                String name = kind.name().toLowerCase(java.util.Locale.ROOT);
                columns.append('\t').append(name).append("_union_ns\t").append(name).append("_peak_overlap_ns\t")
                        .append(name).append("_peak_id\t").append(name).append("_peak_source");
            }
            line(out, columns.toString());
            for (FrameWindow f : frames) {
                var cells = new ArrayList<Object>();
                java.util.Collections.addAll(cells, f.present.capture, f.present.frame, f.present.count, f.present.thread,
                        f.start, f.end, f.end - f.start, f.begin, f.begin == null ? null : f.begin - f.start,
                        f.waitUnion.observed ? f.waitUnion.union : null, phase(f, arm, trigger));
                for (Coverage c : f.coverage) java.util.Collections.addAll(cells, c.observed ? c.union : null,
                        c.observed ? c.peak : null, c.observed && c.peakId != 0 ? c.peakId : null, c.peakSource);
                row(out, cells.toArray());
            }
        }
        String summary = "frameWindows=" + frames.size() + ", jvmWaits=" + waits + ", unmappedWaits=" + unmappedWaits
                + ", awaits=" + awaits + ", semaphoreOps=" + semaphores + ", submissionRows=" + submissionsWritten
                + ", samples=" + samples + ", unmappedSamples=" + unmappedSamples + ", omittedSamples=" + omittedSamples
                + ", omittedKeys=" + omittedKeys + ", omittedIntervals=" + omittedIntervals + ", assignmentLimitHit=" + limited
                + ", mappedWaitsForGraph=" + mappedWaits.size() + ", omittedMappedWaits=" + omittedMappedWaits;
        return new Result(summary, List.copyOf(mappedWaits), omittedMappedWaits);
    }

    private static String phase(FrameWindow frame, ArmSummary arm, Trigger trigger) {
        if (trigger != null && frame.present.capture == trigger.capture) {
            if (frame.end < trigger.nanos) return "PRE_TRIGGER";
            if (frame.start >= trigger.nanos) return "POST_TRIGGER";
            return "TRIGGER_WINDOW";
        }
        if (arm != null && frame.present.capture == arm.capture)
            return arm.triggered ? "UNKNOWN_TRIGGER_MARKER_MISSING" : "ARMED_ONLY";
        return "IMMEDIATE_OR_UNKNOWN";
    }

    private static void writeTrigger(Path recording, ArmSummary arm, Trigger trigger, List<Mark> presents,
                                     long lossEvents, long omittedKeys) throws IOException {
        long capture = trigger != null ? trigger.capture : arm.capture;
        Long earliest = null, latest = null;
        long preMarkers = 0, postMarkers = 0;
        for (Mark mark : presents) {
            if (mark.capture != capture) continue;
            earliest = earliest == null ? mark.nanos : Math.min(earliest, mark.nanos);
            latest = latest == null ? mark.nanos : Math.max(latest, mark.nanos);
            if (trigger != null) {
                if (mark.nanos <= trigger.nanos) preMarkers++; else postMarkers++;
            }
        }
        Long requestedPreStart = trigger == null ? null : trigger.nanos - trigger.pre * 1_000_000_000L;
        Long availablePre = trigger == null || earliest == null || earliest > trigger.nanos ? null : trigger.nanos - earliest;
        String status = trigger != null ? "TRIGGER_RETAINED" : arm.triggered ? "TRIGGER_MARKER_MISSING" : "NOT_TRIGGERED";
        try (var out = open(recording, ".trigger.tsv")) {
            line(out, "# Frame-marker coverage only. JFR retains chunks by age and byte budget; history can be longer or shorter than requested. Retained markers do not prove complete event coverage. Pre-trigger detail is sampled, not exact tracing.");
            line(out, "capture_id\tstatus\treason\tstop_reason\tthreshold_ns\ttrigger_frame\ttrigger_presented_count\ttrigger_ns\ttrigger_interval_ns\trequested_pre_s\trequested_post_s\tarm_limit_s\trequested_pre_start_ns\tarm_start_ns\tfinish_ns\tearliest_retained_present_ns\tlatest_retained_present_ns\tobserved_pre_marker_span_ns\tpre_markers\tpost_markers\tloss_events\tomitted_join_keys");
            row(out, capture, status, trigger == null ? null : trigger.reason, arm == null ? null : arm.stopReason,
                    trigger != null ? trigger.threshold : arm.threshold, trigger == null ? null : trigger.frame,
                    trigger == null ? null : trigger.count, trigger == null ? null : trigger.nanos,
                    trigger == null || trigger.interval < 0 ? null : trigger.interval,
                    trigger != null ? trigger.pre : arm.pre, trigger != null ? trigger.post : arm.post,
                    arm == null ? null : arm.arm, requestedPreStart, arm == null ? null : arm.origin,
                    arm == null ? null : arm.end, earliest, latest, availablePre,
                    trigger == null ? null : preMarkers, trigger == null ? null : postMarkers, lossEvents, omittedKeys);
        }
    }

    private static int firstOverlap(List<FrameWindow> frames, long time) {
        int low = 0, high = frames.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (frames.get(mid).end <= time) low = mid + 1; else high = mid;
        }
        return low;
    }

    private static Estimate estimate(List<Anchor> anchors, Instant time) {
        if (anchors.isEmpty()) return null;
        int low = 0, high = anchors.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (anchors.get(mid).jfr.isBefore(time)) low = mid + 1; else high = mid;
        }
        Anchor left = low == 0 ? null : anchors.get(low - 1), right = low == anchors.size() ? null : anchors.get(low);
        try {
            long dl = left == null ? Long.MAX_VALUE : Duration.between(left.jfr, time).toNanos();
            long dr = right == null ? Long.MAX_VALUE : Duration.between(time, right.jfr).toNanos();
            Anchor nearest = dl <= dr ? left : right, adjacent = dl <= dr ? right : left;
            if (nearest == null || Math.min(dl, dr) > MAX_ANCHOR_DISTANCE) return null;
            long mapped = Math.addExact(nearest.mid(), Duration.between(nearest.jfr, time).toNanos());
            Long delta = null;
            if (adjacent != null && Math.max(dl, dr) <= MAX_ANCHOR_DISTANCE) {
                long other = Math.addExact(adjacent.mid(), Duration.between(adjacent.jfr, time).toNanos());
                long difference = Math.subtractExact(mapped, other);
                if (difference != Long.MIN_VALUE) delta = Math.abs(difference);
            }
            return new Estimate(mapped, nearest.after - nearest.before, delta);
        } catch (ArithmeticException failure) { return null; }
    }

    private static long thread(RecordedEvent e) {
        if (e.hasField("javaThreadId")) return e.getLong("javaThreadId");
        var t = e.getThread();
        return t == null ? -1 : t.getJavaThreadId();
    }
    private static String firstFrame(String stack) {
        int separator = stack.indexOf(" <- ");
        return separator < 0 ? stack : stack.substring(0, separator);
    }
    private static Key key(RecordedEvent e, String field) { return new Key(e.getLong("captureId"), e.getLong(field)); }
    private static <T> boolean retain(Map<Key, T> map, Key key, T value, int limit) {
        if (map.size() >= limit && !map.containsKey(key)) return false;
        map.put(key, value);
        return true;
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
