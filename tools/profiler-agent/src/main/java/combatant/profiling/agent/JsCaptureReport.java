/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.profiling.agent;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordingFile;

final class JsCaptureReport {
    private JsCaptureReport() {}

    static String write(Path recording) throws IOException {
        Path index = recording.resolveSibling(recording.getFileName() + ".js.tsv");
        long boundaries = 0, profiles = 0;
        try (RecordingFile events = new RecordingFile(recording);
             BufferedWriter out = Files.newBufferedWriter(index)) {
            out.write("capture\texecution\tparentSpan\tobservedFrame\ttask\tthread\tisolate\tstartNs\tendNs\twallNs\tthreadCpuNs\tsetupNs\tteardownNs\texceptional\tstatus\tsampleIntervalUs\tsamples\tv8StartUs\tv8EndUs\tstartBeforeNs\tstartAfterNs\tstopBeforeNs\tstopAfterNs\tprofileFile\tmethod\n");
            while (events.hasMoreEvents()) {
                RecordedEvent event = events.readEvent();
                if (!event.getEventType().getName().equals("combatant.JsExecution")) continue;
                boundaries++;
                String profile = event.getString("profile");
                String file = "";
                if (profile != null && !profile.isEmpty() && "captured".equals(event.getString("profileStatus"))) {
                    file = recording.getFileName() + ".js-" + event.getLong("captureId") + "-" + event.getLong("executionId") + ".cpuprofile";
                    Files.writeString(recording.resolveSibling(file), profile);
                    profiles++;
                }
                for (String field : new String[]{"captureId", "executionId", "parentSpanId", "observedFrameId", "taskId", "javaThreadId"})
                    out.write(event.getLong(field) + "\t");
                out.write(event.getInt("isolateId") + "\t");
                for (String field : new String[]{"startNanos", "endNanos", "wallNanos", "threadCpuNanos", "setupNanos", "teardownNanos"})
                    out.write(event.getLong(field) + "\t");
                out.write(event.getBoolean("exceptional") + "\t" + cell(event.getString("profileStatus")) + "\t");
                out.write(event.getInt("samplingIntervalMicros") + "\t" + event.getInt("samples") + "\t");
                for (String field : new String[]{"v8StartMicros", "v8EndMicros", "profileStartBeforeNanos", "profileStartAfterNanos", "profileStopBeforeNanos", "profileStopAfterNanos"})
                    out.write(event.getLong(field) + "\t");
                out.write(cell(file) + "\t" + cell(event.getString("method")) + "\n");
            }
        }
        if (boundaries == 0) { Files.deleteIfExists(index); return "no V8 boundaries recorded"; }
        return "JS boundaries=" + boundaries + ", sampled profiles=" + profiles + ", index=" + index;
    }

    private static String cell(String value) {
        return value == null ? "" : value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ');
    }
}
