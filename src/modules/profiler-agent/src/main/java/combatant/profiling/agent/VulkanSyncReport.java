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
import java.util.*;

final class VulkanSyncReport {
    private static final int MAX_EVENTS = 200_000;
    record Op(long capture, long sequence, long batch, long device, long queue, int family, int queueIndex, int queueRoles, long submission,
              int stage, long begin, long end, long thread, int result, String operation, long handle, long lifetime,
              String type, long created, long initial, long prior, long value, long mask, boolean trusted, boolean any, long fence) {
        boolean signal() { return operation.equals("QUEUE_SIGNAL") || operation.equals("ACQUIRE_SIGNAL") || operation.equals("HOST_SIGNAL"); }
        boolean waitOp() { return operation.equals("QUEUE_WAIT") || operation.equals("PRESENT_WAIT") || operation.equals("HOST_WAIT"); }
        boolean stageOp() { return operation.equals("SUBMIT_STAGE") || operation.equals("PRESENT_STAGE"); }
        boolean success() { return result == 0 || result == 1000001003 && (operation.equals("ACQUIRE_SIGNAL") || operation.startsWith("PRESENT_")); }
        boolean known() { return device != 0 && lifetime != 0 && trusted && (type.equals("BINARY") || type.equals("TIMELINE")); }
    }
    record Match(Op signal, Op waitOp, String status) {}
    record Resolution(Op waitOp, Op signal, String status) {}
    record StageKey(long capture, long submission, int stage) {}
    record NativeStage(long device, long queue, int family, long begin, long end, long thread, Set<Long> buffers) {}
    static StageKey nativeBatch(long capture, long batch, int stage) { return new StageKey(capture, -batch, stage); }
    record Result(List<Match> matches, Map<StageKey, NativeStage> stages, String summary) {}
    private record LifeKey(long capture, long device, long lifetime) {}
    private record QueueKey(long capture, long device, long queue) {}
    private static final class QueueMetadata {
        int family = -1, index = -1, roles;
        boolean conflict;
        void add(Op o) {
            if (o.family >= 0) { if (family >= 0 && family != o.family) conflict = true; family = o.family; }
            if (o.queueIndex >= 0) { if (index >= 0 && index != o.queueIndex) conflict = true; index = o.queueIndex; }
            roles |= o.queueRoles;
        }
    }
    private record Summary(long emitted, long dropped, long errors, long inFlight, long lifetimeErrors) {}
    private static final Comparator<Op> ORDER = Comparator.comparingLong(Op::begin).thenComparingLong(Op::batch)
            .thenComparingInt(Op::stage).thenComparingInt(o -> o.waitOp() ? 0 : 1).thenComparingLong(Op::sequence);

    static Result write(Path recording) throws IOException {
        var ops = new ArrayList<Op>();
        var summaries = new HashMap<Long, Summary>();
        var ambiguousSummaries = new HashSet<Long>();
        boolean lost = false;
        long omitted = 0;
        try (var file = new RecordingFile(recording)) {
            while (file.hasMoreEvents()) {
                RecordedEvent e = file.readEvent();
                switch (e.getEventType().getName()) {
                    case "jdk.DataLoss" -> lost = true;
                    case "combatant.VulkanSyncSummary" -> {
                        long c = e.getLong("captureId");
                        if (summaries.putIfAbsent(c, new Summary(e.getLong("emitted"), e.getLong("dropped"), e.getLong("errors"),
                                e.getLong("inFlight"), e.getLong("lifetimeErrors"))) != null) ambiguousSummaries.add(c);
                    }
                    case "combatant.VulkanSync" -> {
                        if (ops.size() >= MAX_EVENTS) { omitted++; continue; }
                        ops.add(read(e));
                    }
                    default -> {}
                }
            }
        }
        var sequences = new HashMap<Long, Long>();
        var invalid = new HashSet<>(ambiguousSummaries);
        ops.sort(Comparator.comparingLong(Op::capture).thenComparingLong(Op::sequence));
        for (Op op : ops) {
            long previous = sequences.getOrDefault(op.capture, 0L);
            if (op.sequence != previous + 1) invalid.add(op.capture);
            sequences.put(op.capture, op.sequence);
        }
        var capturedIds = new HashSet<>(sequences.keySet());
        capturedIds.addAll(summaries.keySet());
        for (long id : capturedIds) {
            var s = summaries.get(id);
            if (s == null || s.emitted != sequences.getOrDefault(id, 0L) || s.dropped != 0 || s.errors != 0 || s.inFlight != 0)
                invalid.add(id);
        }
        if (lost || omitted != 0) invalid.addAll(capturedIds);
        var byLife = new LinkedHashMap<LifeKey, List<Op>>();
        var byQueue = new LinkedHashMap<QueueKey, List<Op>>();
        var queueMetadata = new LinkedHashMap<QueueKey, QueueMetadata>();
        var unresolved = new ArrayList<Resolution>();
        for (Op op : ops) {
            if (op.lifetime != 0 && op.device != 0) byLife.computeIfAbsent(new LifeKey(op.capture, op.device, op.lifetime), k -> new ArrayList<>()).add(op);
            else if (op.waitOp()) unresolved.add(new Resolution(op, null, "UNKNOWN_LIFETIME"));
            if (op.device != 0 && op.queue != 0) queueMetadata.computeIfAbsent(new QueueKey(op.capture, op.device, op.queue), k -> new QueueMetadata()).add(op);
            if (op.stageOp() && op.success() && op.device != 0 && op.queue != 0)
                byQueue.computeIfAbsent(new QueueKey(op.capture, op.device, op.queue), k -> new ArrayList<>()).add(op);
        }
        for (var entry : byLife.entrySet()) unresolved.addAll(resolve(entry.getValue(), !invalid.contains(entry.getKey().capture)));
        unresolved.sort(Comparator.comparingLong((Resolution r) -> r.waitOp.capture).thenComparingLong(r -> r.waitOp.sequence));
        var matches = new ArrayList<Match>();
        String preamble = "# Native VkSubmitInfo2 / WSI / host semaphore observations; submission order is not execution order. "
                + "Signal/wait edges describe Vulkan synchronization scopes, not measured GPU completion; timeline matches are conditional on retained observed producers; ordered milestones are necessary lower-bound signal operations, not a choice of actual producer. "
                + "External/imported payloads, uninstrumented calls and future signals outside capture are not resolved. "
                + "JFR loss=" + lost + "; omitted=" + omitted + "; incomplete_capture_ids=" + invalid;
        try (var raw = open(recording, ".vulkan-sync.tsv"); var life = open(recording, ".semaphore-lifecycle.tsv");
             var stages = open(recording, ".queue-stages.tsv"); var deps = open(recording, ".queue-dependencies.tsv");
             var waits = open(recording, ".semaphore-resolution.tsv"); var queues = open(recording, ".vulkan-queues.tsv")) {
            for (var out : List.of(raw, life, stages, deps, waits, queues)) line(out, preamble);
            line(raw, "capture_id\tsequence\tbatch_id\tdevice_id\tqueue_handle\tqueue_family\tqueue_index\tqueue_roles\tsubmission_id\tstage\tbegin_ns\tend_ns\tthread_id\tvk_result\toperation\thandle_or_swapchain\tlifetime_id\ttype\tcreated_ns\tinitial_value\tprior_signal_upper_bound\tvalue_or_command_buffer_or_image_index\tstage_mask\ttrusted\twait_any\tfence_handle");
            line(life, "capture_id\tdevice_id\tlifetime_id\thandle\ttype\tcreated_ns\tinitial_value\tprior_signal_upper_bound\tfirst_sequence\tlast_sequence\tdestroy_observed\ttrusted_all_observations");
            line(stages, "capture_id\tdevice_id\tqueue_handle\tqueue_family\tbatch_id\tsubmission_id\tstage\toperation\tvk_result\tbegin_ns\tend_ns\tthread_id\tfence_handle");
            line(deps, "capture_id\tdevice_id\tkind\tfrom_batch\tfrom_submission\tfrom_stage\tfrom_queue\tto_batch\tto_submission\tto_stage\tto_queue\tlifetime_id\tsignal_value\twait_value\tsignal_stage_mask\twait_stage_mask\tstatus");
            line(waits, "capture_id\tdevice_id\tlifetime_id\twait_sequence\twait_batch\twait_submission\twait_stage\twait_queue\twait_value\tproducer_sequence\tproducer_batch\tproducer_submission\tproducer_stage\tproducer_queue\tstatus");
            line(queues, "capture_id\tdevice_id\tqueue_handle\tqueue_family\tqueue_index\troles\tmetadata_conflict");
            for (var entry : queueMetadata.entrySet()) {
                QueueKey key = entry.getKey(); QueueMetadata q = entry.getValue();
                row(queues, key.capture, key.device, u(key.queue), q.conflict ? null : q.family,
                        q.conflict ? null : q.index, roles(q.roles), q.conflict);
            }
            for (Op o : ops) {
                row(raw, o.capture, o.sequence, o.batch, o.device, u(o.queue), o.family, o.queueIndex, roles(o.queueRoles), o.submission, o.stage, o.begin, o.end,
                        o.thread, o.result, o.operation, u(o.handle), o.lifetime, o.type, o.created, u(o.initial), u(o.prior), u(o.value), u(o.mask), o.trusted, o.any, u(o.fence));
                if (o.stageOp()) row(stages, o.capture, o.device, u(o.queue), o.family, o.batch, o.submission, o.stage, o.operation, o.result, o.begin, o.end, o.thread, u(o.fence));
            }
            for (var group : byLife.values()) {
                Op first = group.getFirst(), last = group.getLast();
                row(life, first.capture, first.device, first.lifetime, u(first.handle), first.type, first.created, u(first.initial), u(first.prior),
                        first.sequence, last.sequence, group.stream().anyMatch(o -> o.operation.startsWith("DESTROY")), group.stream().allMatch(Op::known));
            }
            for (var group : byQueue.values()) {
                group.sort(ORDER);
                Op previous = null;
                for (Op stage : group) {
                    if (previous != null && !invalid.contains(stage.capture) && earlier(previous, stage))
                        edge(deps, previous, stage, previous.operation.equals("PRESENT_STAGE") || stage.operation.equals("PRESENT_STAGE")
                                ? "QUEUE_HOST_ORDER" : "QUEUE_SUBMISSION_ORDER", "ORDER_ONLY");
                    previous = stage;
                }
            }
            for (Resolution resolution : unresolved) {
                Op w = resolution.waitOp, s = resolution.signal;
                row(waits, w.capture, w.device, w.lifetime, w.sequence, w.batch, w.submission, w.stage, u(w.queue), u(w.value),
                        s == null ? null : s.sequence, s == null ? null : s.batch, s == null ? null : s.submission,
                        s == null ? null : s.stage, s == null ? null : u(s.queue), resolution.status);
                if (s != null) {
                    matches.add(new Match(s, w, resolution.status));
                    edge(deps, s, w, "SEMAPHORE_SCOPE", resolution.status);
                }
            }
            for (var entry : summaries.entrySet()) {
                Summary s = entry.getValue();
                line(raw, "# capture=" + entry.getKey() + " emitted=" + s.emitted + " dropped=" + s.dropped + " errors=" + s.errors
                        + " in_flight=" + s.inFlight + " historical_lifetime_errors=" + s.lifetimeErrors);
            }
        }
        var nativeStages = new HashMap<StageKey, NativeStage>();
        var ambiguousStages = new HashSet<StageKey>();
        for (Op op : ops) {
            if (op.stage < 0 || !op.success() || invalid.contains(op.capture)) continue;
            if (op.batch > 0) addStage(nativeStages, ambiguousStages, nativeBatch(op.capture, op.batch, op.stage), op);
            if (op.submission > 0) addStage(nativeStages, ambiguousStages, new StageKey(op.capture, op.submission, op.stage), op);
        }
        ambiguousStages.forEach(nativeStages::remove);
        nativeStages.replaceAll((key, stage) -> new NativeStage(stage.device, stage.queue, stage.family,
                stage.begin, stage.end, stage.thread, Set.copyOf(stage.buffers)));
        long crossQueues = matches.stream().filter(m -> m.signal.queue != 0 && m.waitOp.queue != 0 && m.signal.queue != m.waitOp.queue).count();
        return new Result(List.copyOf(matches), Map.copyOf(nativeStages), "vulkanSyncRows=" + ops.size() + ", semaphoreMatches=" + matches.size()
                + ", crossQueueMatches=" + crossQueues + ", unresolvedWaits=" + (unresolved.size() - matches.size()) + ", incompleteSyncCaptures=" + invalid.size());
    }

    private static void addStage(Map<StageKey, NativeStage> stages, Set<StageKey> ambiguous, StageKey key, Op op) {
        if (op.operation.equals("SUBMIT_STAGE")) {
            if (stages.putIfAbsent(key, new NativeStage(op.device, op.queue, op.family, op.begin, op.end,
                    op.thread, new HashSet<>())) != null) ambiguous.add(key);
        } else if (op.operation.equals("COMMAND_BUFFER")) {
            NativeStage stage = stages.get(key);
            if (stage == null || stage.device != op.device || stage.queue != op.queue || stage.family != op.family
                    || stage.begin != op.begin || stage.end != op.end || !stage.buffers.add(op.value)) ambiguous.add(key);
        }
    }

    static List<Resolution> resolve(List<Op> group, boolean complete) {
        var waits = group.stream().filter(Op::waitOp).toList();
        if (waits.isEmpty()) return List.of();
        Op first = group.getFirst();
        boolean consistent = group.stream().allMatch(o -> o.known() && o.capture == first.capture && o.device == first.device
                && o.lifetime == first.lifetime && o.handle == first.handle && o.type.equals(first.type)
                && o.created == first.created && o.initial == first.initial && o.prior == first.prior);
        if (!complete || !consistent) return waits.stream().map(w -> new Resolution(w, null,
                !complete ? "INCOMPLETE_CAPTURE" : "UNTRUSTED_LIFETIME")).toList();
        return first.type.equals("BINARY") ? binary(group) : timeline(group);
    }

    private static List<Resolution> binary(List<Op> group) {
        var ordered = new ArrayList<>(group.stream().filter(o -> o.signal() || o.waitOp()).toList());
        ordered.sort(ORDER);
        var result = new ArrayList<Resolution>();
        Op pending = null, previous = null;
        boolean ambiguous = false;
        for (Op op : ordered) {
            if (!op.success()) {
                if (op.waitOp()) result.add(new Resolution(op, null, "FAILED_WAIT"));
                continue;
            }
            if (previous != null && previous.batch != op.batch && previous.end > op.begin) {
                // The host order is not observable for overlapping calls, even if return sequence differs.
                return ordered.stream().filter(Op::waitOp).map(w -> new Resolution(w, null, "OVERLAPPING_BINARY_OPERATIONS")).toList();
            }
            previous = op;
            if (op.signal()) {
                if (pending != null) ambiguous = true;
                pending = op;
            } else {
                boolean eligible = !ambiguous && pending != null && earlier(pending, op);
                result.add(new Resolution(op, eligible ? pending : null,
                        eligible ? "BINARY_OBSERVED_PAIR" : ambiguous ? "MULTIPLE_UNCONSUMED_SIGNALS" : "NO_OBSERVED_PRECEDING_SIGNAL"));
                pending = null; ambiguous = false;
            }
        }
        return result;
    }

    private static List<Resolution> timeline(List<Op> group) {
        var signals = new ArrayList<>(group.stream().filter(o -> o.signal() && o.success()).toList());
        signals.sort(Comparator.comparingLong(Op::begin).thenComparingLong(Op::sequence));
        boolean orderedMilestones = orderedSignalQueue(signals);
        var all = new TreeMap<Long, List<Op>>(Long::compareUnsigned);
        for (Op s : signals) all.computeIfAbsent(s.value, v -> new ArrayList<>()).add(s);
        var hostWaits = group.stream().filter(o -> o.waitOp() && o.operation.equals("HOST_WAIT"))
                .sorted(Comparator.comparingLong(Op::end)).toList();
        var hostAvailable = new TreeMap<Long, List<Op>>(Long::compareUnsigned);
        var result = new ArrayList<Resolution>();
        int cursor = 0;
        for (Op w : hostWaits) {
            while (cursor < signals.size() && signals.get(cursor).begin < w.end) {
                Op s = signals.get(cursor++);
                hostAvailable.computeIfAbsent(s.value, v -> new ArrayList<>()).add(s);
            }
            result.add(timelineWait(w, hostAvailable, orderedMilestones));
        }
        for (Op w : group) if (w.waitOp() && !w.operation.equals("HOST_WAIT")) result.add(timelineWait(w, all, orderedMilestones));
        return result;
    }

    private static boolean orderedSignalQueue(List<Op> signals) {
        if (signals.isEmpty()) return false;
        Op previous = null;
        long queue = signals.getFirst().queue;
        if (queue == 0) return false;
        var ordered = new ArrayList<>(signals);
        ordered.sort(ORDER);
        for (Op signal : ordered) {
            if (!signal.operation.equals("QUEUE_SIGNAL") || signal.queue != queue) return false;
            if (previous != null && (!earlier(previous, signal) || Long.compareUnsigned(previous.value, signal.value) >= 0)) return false;
            previous = signal;
        }
        return true;
    }

    private static Resolution timelineWait(Op w, NavigableMap<Long, List<Op>> candidates, boolean orderedMilestones) {
        if (!w.success()) return new Resolution(w, null, "FAILED_WAIT");
        if (w.any) return new Resolution(w, null, "HOST_WAIT_ANY_UNRESOLVED");
        if (Long.compareUnsigned(w.prior, w.value) >= 0) return new Resolution(w, null, "PRIOR_SIGNAL_MAY_SATISFY");
        var tail = candidates.tailMap(w.value, true);
        var first = tail.firstEntry();
        if (first == null) return new Resolution(w, null, "NO_OBSERVED_SUFFICIENT_SIGNAL");
        boolean multiple = first.getValue().size() != 1 || tail.higherKey(first.getKey()) != null;
        if (multiple && !orderedMilestones) return new Resolution(w, null, "MULTIPLE_SUFFICIENT_SIGNALS");
        Op s = first.getValue().getFirst();
        if (s.batch == w.batch && s.stage >= w.stage)
            return new Resolution(w, null, "SAME_OR_LATER_STAGE_UNRESOLVED");
        return new Resolution(w, s, multiple ? "TIMELINE_ORDERED_MILESTONE"
                : w.operation.equals("HOST_WAIT") ? "TIMELINE_OBSERVED_HOST_WAIT" : "TIMELINE_OBSERVED_UNIQUE");
    }

    private static boolean earlier(Op a, Op b) {
        return a.batch == b.batch ? a.stage < b.stage : a.end <= b.begin;
    }
    private static Op read(RecordedEvent e) {
        return new Op(e.getLong("captureId"), e.getLong("sequence"), e.getLong("batchId"), e.getLong("deviceId"), e.getLong("queueHandle"),
                e.getInt("queueFamily"), e.getInt("queueIndex"), e.getInt("queueRoles"), e.getLong("submissionId"), e.getInt("stage"), e.getLong("beginNanos"), e.getLong("endNanos"),
                e.getThread() == null ? 0 : e.getThread().getJavaThreadId(), e.getInt("result"), e.getString("operation"), e.getLong("handle"), e.getLong("lifetimeId"),
                e.getString("type"), e.getLong("createdNanos"), e.getLong("initialValue"), e.getLong("priorSignalUpperBound"), e.getLong("value"),
                e.getLong("stageMask"), e.getBoolean("trusted"), e.getBoolean("waitAny"), e.getLong("fence"));
    }
    private static void edge(BufferedWriter out, Op s, Op w, String kind, String status) throws IOException {
        row(out, s.capture, s.device, kind, s.batch, s.submission, s.stage, u(s.queue), w.batch, w.submission, w.stage, u(w.queue),
                s.lifetime == 0 ? null : s.lifetime, s.signal() ? u(s.value) : null, w.waitOp() ? u(w.value) : null,
                s.signal() ? u(s.mask) : null, w.waitOp() ? u(w.mask) : null, status);
    }
    private static String roles(int mask) {
        var roles = new ArrayList<String>(4);
        if ((mask & 1) != 0) roles.add("GRAPHICS");
        if ((mask & 2) != 0) roles.add("COMPUTE");
        if ((mask & 4) != 0) roles.add("TRANSFER");
        if ((mask & 8) != 0) roles.add("PRESENT");
        return String.join("|", roles);
    }
    private static String u(long value) { return Long.toUnsignedString(value); }
    private static BufferedWriter open(Path p, String suffix) throws IOException { return Files.newBufferedWriter(p.resolveSibling(p.getFileName() + suffix)); }
    private static void line(BufferedWriter out, String line) throws IOException { out.write(line); out.newLine(); }
    private static void row(BufferedWriter out, Object... cells) throws IOException {
        for (int i = 0; i < cells.length; i++) {
            if (i != 0) out.write('\t');
            if (cells[i] != null) out.write(cells[i].toString().replace('\t', ' ').replace('\r', ' ').replace('\n', ' '));
        }
        out.newLine();
    }
}
