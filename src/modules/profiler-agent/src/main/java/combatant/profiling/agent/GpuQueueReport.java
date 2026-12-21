/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.profiling.agent;

import jdk.jfr.consumer.RecordingFile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

final class GpuQueueReport {
    private static final int MAX_INTERVALS = 500_000, MAX_GROUPS = 100_000;
    private record Key(long capture, long device, long queue, int family, long recordedFrame) {}
    record Window(long begin, long end) {}
    private static final class Stats {
        final ArrayList<Window> mapped = new ArrayList<>();
        long measured, uncalibrated, sum, max, maxRegion;
        String maxOperation = "";
        void add(long duration, long region, String operation, Window window) {
            measured++;
            sum = saturatedAdd(sum, duration);
            if (duration > max) { max = duration; maxRegion = region; maxOperation = operation; }
            if (window == null) uncalibrated++;
            else mapped.add(window);
        }
    }

    static String write(Path recording) throws IOException {
        var groups = new HashMap<Key, Stats>();
        long included = 0, omitted = 0;
        boolean dataLoss = false;
        try (var input = new RecordingFile(recording)) {
            while (input.hasMoreEvents()) {
                var e = input.readEvent();
                String name = e.getEventType().getName();
                if (name.equals("jdk.DataLoss")) { dataLoss = true; continue; }
                if (!name.equals("combatant.GpuInterval") || !e.hasField("nativeQueue") || !e.hasField("nativeDeviceId")) continue;
                long queue = e.getLong("nativeQueue"), device = e.getLong("nativeDeviceId");
                if (queue == 0 || device == 0 || e.getBoolean("exceptional")) continue;
                long duration = e.getLong("elapsedNanos");
                if (duration < 0) { omitted++; continue; }
                var key = new Key(e.getLong("captureId"), device, queue, e.getInt("queueFamily"), e.getLong("frameId"));
                Stats stats = groups.get(key);
                if (included >= MAX_INTERVALS || stats == null && groups.size() >= MAX_GROUPS) { omitted++; continue; }
                if (stats == null) { stats = new Stats(); groups.put(key, stats); }
                Window window = null;
                if (e.getBoolean("clockEstimated")) {
                    long begin = e.getLong("estimatedCpuStartNanos"), end = e.getLong("estimatedCpuEndNanos");
                    if (end > begin && end - begin > 0) window = new Window(begin, end);
                }
                stats.add(duration, e.getLong("regionId"), e.getString("operation"), window);
                included++;
            }
        }
        var entries = new ArrayList<>(groups.entrySet());
        entries.sort(Comparator.comparingLong((java.util.Map.Entry<Key, Stats> e) -> e.getKey().capture)
                .thenComparingLong(e -> e.getKey().device).thenComparingLong(e -> e.getKey().recordedFrame)
                .thenComparing((a, b) -> Long.compareUnsigned(a.getKey().queue, b.getKey().queue))
                .thenComparingInt(e -> e.getKey().family));
        try (var out = Files.newBufferedWriter(recording.resolveSibling(recording.getFileName() + ".gpu-queues.tsv"))) {
            out.write("# Recorded frame identifies command recording, not the frame in which GPU executed. Measured intervals may include dependencies, gaps and overlap. Mapped union is coverage of observed estimated intervals, not GPU utilization.\n");
            out.write("# Included=" + included + " omitted=" + omitted + " jfrDataLoss=" + dataLoss + "\n");
            out.write("capture_id\tdevice_id\tnative_queue_handle\tqueue_family\trecorded_frame_id\tmeasured_intervals\tmapped_intervals\tunmapped_intervals\tinterval_sum_ns\tmapped_union_ns\tmax_interval_ns\tmax_region_id\tmax_operation\n");
            for (var entry : entries) {
                Key k = entry.getKey(); Stats s = entry.getValue();
                String operation = s.maxOperation == null ? "" : s.maxOperation.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ');
                out.write(k.capture + "\t" + k.device + "\t" + Long.toUnsignedString(k.queue) + "\t" + k.family + "\t"
                        + k.recordedFrame + "\t" + s.measured + "\t" + s.mapped.size() + "\t" + s.uncalibrated + "\t"
                        + s.sum + "\t" + (s.mapped.isEmpty() ? "" : Long.toString(union(s.mapped))) + "\t" + s.max + "\t"
                        + s.maxRegion + "\t" + operation + "\n");
            }
        }
        return "gpuQueueGroups=" + groups.size() + ", queueIntervals=" + included + ", queueIntervalsOmitted=" + omitted;
    }

    static long union(List<Window> input) {
        var windows = new ArrayList<>(input);
        windows.sort(Comparator.comparingLong(Window::begin).thenComparingLong(Window::end));
        long total = 0, begin = 0, end = 0;
        boolean active = false;
        for (Window w : windows) {
            if (w.end <= w.begin || w.end - w.begin < 0) continue;
            if (!active || w.begin > end) {
                if (active) total = saturatedAdd(total, end - begin);
                begin = w.begin; end = w.end; active = true;
            } else end = Math.max(end, w.end);
        }
        return active ? saturatedAdd(total, end - begin) : total;
    }

    private static long saturatedAdd(long a, long b) { return b < 0 || a > Long.MAX_VALUE - b ? Long.MAX_VALUE : a + b; }
}
