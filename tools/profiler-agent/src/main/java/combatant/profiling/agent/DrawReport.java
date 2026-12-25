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
import java.util.Map;
import java.util.TreeMap;

final class DrawReport {
    private static final int MAX_GROUPS = 100_000;
    private record Presentation(long count, long frame, long nanos, long thread) {}

    private record Key(String backend, String kind, String method, String operation, String pipelineName, String passLabel, String commandLabel,
                       long pipeline, long programPipeline) {
        static Key of(RecordedEvent event) {
            return new Key(event.getString("backend"), event.getString("kind"), event.getString("method"),
                    event.getString("operation"), event.getString("pipelineName"), event.getString("passLabel"),
                    event.getString("commandLabel"), event.getLong("nativePipeline"),
                    event.getLong("nativeProgramPipeline"));
        }
    }

    private static final class Stats {
        long calls, draws, unknownDrawCounts, issued, resolved, cpuTotal, cpuMax, gpuTotal, gpuMax,
                setupTotal, exceptional, timedWork;
        String cpuPeak = "", gpuPeak = "";
        void cpu(RecordedEvent e) {
            calls++;
            if (!"CPU_BOUNDARY".equals(e.getString("kind"))) timedWork++;
            int logical = e.getInt("logicalDraws");
            if (logical < 0) unknownDrawCounts++; else draws += logical;
            if (e.getBoolean("gpuTimestampIssued")) issued++;
            if (e.getBoolean("exceptional")) exceptional++;
            long elapsed = e.getLong("cpuElapsedNanos");
            cpuTotal += elapsed;
            if (calls == 1 || elapsed > cpuMax) { cpuMax = elapsed; cpuPeak = describe(e); }
            setupTotal += e.getLong("observerSetupNanos");
        }
        void gpu(RecordedEvent e) {
            resolved++;
            long elapsed = e.getLong("elapsedNanos");
            gpuTotal += elapsed;
            if (resolved == 1 || elapsed > gpuMax) { gpuMax = elapsed; gpuPeak = describe(e); }
        }
        String tsv() {
            return calls + "\t" + draws + "\t" + unknownDrawCounts + "\t" + timedWork + "\t" + issued
                    + "\t" + resolved + "\t" + cpuTotal + "\t" + (calls == 0 ? "" : Long.toString(cpuMax))
                    + "\t" + (resolved == 0 ? "" : Long.toString(gpuTotal)) + "\t" + (resolved == 0 ? "" : Long.toString(gpuMax))
                    + "\t" + setupTotal + "\t" + exceptional + "\t" + cell(cpuPeak) + "\t" + cell(gpuPeak);
        }
    }

    private static String describe(RecordedEvent e) {
        return "#" + e.getLong("regionId") + " " + e.getString("operation") + " | " + e.getString("pipelineName")
                + " | " + e.getString("passLabel") + " | " + e.getString("method");
    }

    private static final String COLUMNS = "native_calls\tknown_logical_draws\tunknown_draw_count_calls\ttimed_work_calls"
            + "\ttimestamp_pairs_issued\ttimestamp_pairs_resolved\tcpu_total_ns\tcpu_max_ns\tgpu_interval_sum_ns"
            + "\tgpu_interval_max_ns\tobserver_setup_total_ns\texceptional_calls\tpeak_cpu_call\tpeak_gpu_call";
    private static final Key OVERFLOW = new Key("mixed", "GROUP_OVERFLOW", "", "", "", "", "", 0, 0);

    static Path write(Path recording) throws IOException {
        Map<Key, Stats> groups = new HashMap<>();
        Map<Long, Stats> frames = new TreeMap<>();
        Map<Long, Presentation> presentation = new TreeMap<>();
        long lossEvents = 0;
        String summary = "missing (incomplete or truncated capture)";
        try (RecordingFile input = new RecordingFile(recording)) {
            while (input.hasMoreEvents()) {
                RecordedEvent event = input.readEvent();
                String type = event.getEventType().getName();
                if (type.equals("jdk.DataLoss")) { lossEvents++; continue; }
                if (type.equals("combatant.CaptureSummary")) {
                    summary = event.getString("stopReason") + "; " + event.getString("bridgeStatistics")
                            + "; " + event.getString("gpuStatistics");
                    continue;
                }
                if (type.equals("combatant.TraceFrame")) {
                    long frameId = event.getLong("frameId");
                    frames.computeIfAbsent(frameId, ignored -> new Stats());
                    var thread = event.getThread();
                    long threadId = event.hasField("javaThreadId") ? event.getLong("javaThreadId") : thread == null ? -1 : thread.getJavaThreadId();
                    long count = event.getLong("presentedCount");
                    presentation.put(count, new Presentation(count, frameId, event.getLong("monotonicNanos"), threadId));
                    continue;
                }
                boolean cpu = type.equals("combatant.NativeGpuCall");
                if (!cpu && !type.equals("combatant.GpuInterval")) continue;
                Key key = Key.of(event);
                if (groups.size() >= MAX_GROUPS && !groups.containsKey(key)) key = OVERFLOW;
                Stats group = groups.computeIfAbsent(key, ignored -> new Stats());
                Stats frame = frames.computeIfAbsent(event.getLong("frameId"), ignored -> new Stats());
                if (cpu) { group.cpu(event); frame.cpu(event); }
                else { group.gpu(event); frame.gpu(event); }
            }
        }
        if (groups.isEmpty()) return null;
        Path output = recording.resolveSibling(recording.getFileName() + ".draws.tsv");
        Path frameOutput = recording.resolveSibling(recording.getFileName() + ".frames.tsv");
        var ordered = new ArrayList<>(groups.entrySet());
        ordered.sort(Comparator.<Map.Entry<Key, Stats>>comparingLong(e -> e.getValue().gpuMax).reversed()
                .thenComparing(Comparator.<Map.Entry<Key, Stats>>comparingLong(e -> e.getValue().cpuMax).reversed()));
        try (BufferedWriter writer = Files.newBufferedWriter(output)) {
            preamble(writer, summary, lossEvents);
            writer.write("backend\tkind\tcaller\tnative_operation\tpipeline_name\tpass_label\tcommand_label\tnative_pipeline\tprogram_pipeline\t" + COLUMNS);
            writer.newLine();
            for (var entry : ordered) {
                Key key = entry.getKey();
                writer.write(cell(key.backend) + "\t" + cell(key.kind) + "\t" + cell(key.method) + "\t" + cell(key.operation)
                        + "\t" + cell(key.pipelineName) + "\t" + cell(key.passLabel) + "\t" + cell(key.commandLabel) + "\t" + Long.toUnsignedString(key.pipeline)
                        + "\t" + Long.toUnsignedString(key.programPipeline) + "\t" + entry.getValue().tsv());
                writer.newLine();
            }
        }
        Map<Long, Long> presentIntervals = new HashMap<>();
        Presentation previous = null;
        for (Presentation current : presentation.values()) {
            if (previous != null && current.count == previous.count + 1 && current.thread > 0
                    && current.thread == previous.thread && current.nanos > previous.nanos)
                presentIntervals.put(current.frame, current.nanos - previous.nanos);
            previous = current;
        }
        try (BufferedWriter writer = Files.newBufferedWriter(frameOutput)) {
            preamble(writer, summary, lossEvents);
            writer.write("observed_frame_id\tpresent_to_present_ns\t" + COLUMNS); writer.newLine();
            for (var entry : frames.entrySet()) {
                long id = entry.getKey();
                Long duration = presentIntervals.get(id);
                String frameInterval = duration == null ? "" : duration.toString();
                writer.write(id + "\t" + frameInterval + "\t" + entry.getValue().tsv()); writer.newLine();
            }
        }
        return output;
    }

    private static void preamble(BufferedWriter writer, String summary, long lossEvents) throws IOException {
        writer.write("# GPU intervals are timestamp completion intervals, not shader self time or GPU busy time; sums can overlap."); writer.newLine();
        writer.write("# CPU native call wall durations exclude most observer setup; CPU/GPU totals must not be added as frame time."); writer.newLine();
        writer.write("# Missing GPU samples are not zero cost. JFR is bounded; native counts refer to retained events."); writer.newLine();
        writer.write("# DataLoss events=" + lossEvents + "; " + cell(summary)); writer.newLine();
    }

    private static String cell(String value) {
        return value == null ? "" : value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ');
    }
}
