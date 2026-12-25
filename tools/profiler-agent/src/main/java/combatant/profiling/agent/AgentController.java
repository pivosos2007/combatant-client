/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.profiling.agent;

import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import jdk.jfr.Configuration;
import jdk.jfr.Recording;
import jdk.jfr.RecordingState;

public final class AgentController implements TraceBridge.Installer, TraceBridge.Controller {
    private Instrumentation instrumentation;
    private TraceTransformer transformer;
    private long generation;
    private Recording recording;
    private Path recordingPath;
    private TraceBridge.Sink sink;
    private String transition = "idle";
    private final Set<String> restorationPrefixes = new LinkedHashSet<>();
    private boolean restoreGpu, restoreJs;
    private long drainStart;
    private volatile String reportStatus = "none";
    private final ThreadPoolExecutor reportExecutor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(2), Thread.ofPlatform().daemon(true).name("combatant-capture-report").factory());

    @Override public void install(Instrumentation value) {
        instrumentation = value;
        if (!value.isRetransformClassesSupported()) throw new IllegalStateException("Retransformation unsupported");
        value.addTransformer(new VulkanSyncTransformer(), false);
        transformer = new TraceTransformer();
        value.addTransformer(transformer, true);
        TraceBridge.install(this);
    }

    @Override public synchronized String trace(TraceBridge.Selection selection, TraceBridge.CaptureOptions options,
                                              TraceBridge.Sink nextSink) {
        var plan = new TraceTransformer.Plan(++generation, selection, options.gpu(), options.drawOnly(), options.jsProfiles() > 0);
        stop();
        transformer.clearCounts();
        transformer.plan = plan;
        restorationPrefixes.add(selection.prefix());
        restoreGpu |= options.gpu();
        restoreJs |= options.jsProfiles() > 0;
        int candidates = 0, rejected = 0, acceptedMethods = 0, acceptedRoots = 0, acceptedGpu = 0, acceptedFrameHooks = 0;
        for (Class<?> type : instrumentation.getAllLoadedClasses()) {
            if (!plan.selectClass(type.getName().replace('.', '/'))) continue;
            if (!instrumentation.isModifiableClass(type)) { rejected++; continue; }
            candidates++;
            boolean accepted = false;
            transformer.beginRetransform(type);
            try { instrumentation.retransformClasses(type); accepted = true; }
            catch (Exception | LinkageError failure) { rejected++; }
            finally {
                TraceTransformer.Outcome result = transformer.endRetransform();
                if (accepted && result != null) {
                    acceptedMethods += result.methods(); acceptedRoots += result.roots(); acceptedGpu += result.gpu(); acceptedFrameHooks += result.frameHooks();
                }
            }
        }
        if ((options.drawOnly() ? acceptedGpu == 0 : acceptedMethods == 0) || (selection.rootClass() != null && acceptedRoots == 0)) {
            String details = transformer.summary();
            stop();
            return "No eligible loaded trace root/method; check selection/descriptor; candidates=" + candidates
                    + ", rejected=" + rejected + ", " + details;
        }
        if (options.trigger() != null && acceptedFrameHooks == 0) {
            String details = transformer.summary();
            stop();
            return "No loaded RHI frame-presented hook; cannot arm frame trigger; " + details;
        }
        try {
            recording = newRecording(options.destination(), 256L * 1024 * 1024);
            recording.setName("Combatant trace " + generation);
            // Custom events are registered by the dev sink before the controller starts the recording.
            for (String event : List.of("combatant.TraceSpan", "combatant.TraceFrame", "combatant.GpuInterval",
                    "combatant.CaptureSummary", "combatant.TaskExecution", "combatant.NativeGpuCall", "combatant.GpuSubmission",
                    "combatant.FrameBegin", "combatant.TaskAwait", "combatant.VulkanSync", "combatant.VulkanSyncSummary", "combatant.JsExecution", "combatant.CaptureTrigger")) recording.enable(event).withThreshold(Duration.ZERO).withoutStackTrace();
            if (options.gpu()) recording.enable("combatant.NativeGpuCall").withThreshold(Duration.ZERO).withStackTrace();
            for (String event : List.of("jdk.ThreadPark", "jdk.JavaMonitorEnter", "jdk.JavaMonitorWait", "jdk.ThreadSleep",
                    "jdk.FileRead", "jdk.FileWrite", "jdk.SocketRead", "jdk.SocketWrite"))
                recording.enable(event).withThreshold(Duration.ofMillis(1)).withStackTrace();
            recording.enable("jdk.GCPhasePause").withThreshold(Duration.ZERO).withoutStackTrace();
            if (options.trigger() != null) {
                // JFR retention is chunk-granular; keep enough history for the entire post-trigger window and drain.
                recording.setMaxAge(Duration.ofSeconds((long) options.trigger().preSeconds() + options.seconds() + 5));
                recording.enable("jdk.ExecutionSample").withPeriod(Duration.ofMillis(20));
                recording.enable("jdk.NativeMethodSample").withPeriod(Duration.ofMillis(20));
            }
            sink = nextSink;
            recordingPath = options.destination();
            sink.prepare();
            recording.start();
            TraceBridge.activate(plan.generation(), selection, options, sink);
            transition = "trace candidates=" + candidates + ", rejected=" + rejected + ", acceptedMethods=" + acceptedMethods
                    + ", acceptedRoots=" + acceptedRoots + ", acceptedGpuBoundaries=" + acceptedGpu + ", acceptedFrameHooks=" + acceptedFrameHooks + ", seconds=" + options.seconds()
                    + ", frameLimit=" + options.frames() + ", GPU native calls=" + options.gpu() + ", drawOnly=" + options.drawOnly() + ", jsProfiles=" + options.jsProfiles()
                    + (options.trigger() == null ? "" : ", arm=" + options.trigger());
            return status();
        } catch (Exception | LinkageError failure) {
            stop();
            throw new IllegalStateException("Trace capture failed", failure);
        }
    }

    private static Recording newRecording(Path destination, long maxSize) throws Exception {
        Files.createDirectories(destination.toAbsolutePath().getParent());
        Recording result = new Recording(Configuration.getConfiguration("profile"));
        try {
            for (String event : List.of("jdk.InitialSystemProperty", "jdk.InitialEnvironmentVariable",
                    "jdk.SystemProcess", "jdk.JVMInformation", "jdk.ProcessStart", "jdk.NetworkUtilization",
                    "jdk.JavaExceptionThrow", "jdk.JavaErrorThrow")) result.disable(event);
            result.enable("jdk.DataLoss");
            result.setToDisk(true);
            result.setMaxSize(maxSize);
            result.setDestination(destination);
            return result;
        } catch (Exception | LinkageError failure) {
            result.close();
            throw failure;
        }
    }

    @Override public synchronized String overview(Path destination, int seconds) {
        if (seconds < 1 || seconds > 600) throw new IllegalArgumentException("Overview duration: 1–600 seconds");
        stop();
        Recording next = null;
        try {
            next = newRecording(destination, 128L * 1024 * 1024);
            next.setName("Combatant overview");
            next.setDuration(Duration.ofSeconds(seconds));
            next.start();
            recording = next;
            recordingPath = destination;
            transition = "overview";
            return status();
        } catch (Exception failure) {
            if (next != null) next.close();
            throw new IllegalStateException("JFR overview failed", failure);
        }
    }

    @Override public synchronized boolean poll() {
        String reason = TraceBridge.stopReason();
        if (reason != null) {
            if (drainStart == 0) drainStart = System.nanoTime();
            boolean drained = sink == null || sink.drainGpu();
            if ((drained && TraceBridge.quiescent()) || System.nanoTime() - drainStart >= 2_000_000_000L) stop(reason);
        }
        else if (recording != null && recording.getState() == RecordingState.STOPPED) stop("time limit");
        return recording != null;
    }

    @Override public synchronized String trigger() {
        if (!TraceBridge.trigger()) return "No armed capture eligible for trigger; " + status();
        return status();
    }

    @Override public synchronized String requestStop() {
        if (!TraceBridge.requestStop("manual")) return stop("manual");
        poll();
        return status();
    }

    @Override public synchronized String stop() { return stop("manual/lifecycle"); }

    private String stop(String reason) {
        TraceBridge.deactivate();
        drainStart = 0;
        transformer.plan = null;
        String details = "";
        TraceBridge.Sink oldSink = sink;
        sink = null;
        if (oldSink != null) {
            try { oldSink.finish(reason, transition + "; " + transformer.summary() + "; " + TraceBridge.statistics()); details = "; " + oldSink.statistics(); }
            catch (RuntimeException | LinkageError failure) { details = "; sink finalization failed: " + failure; }
        }
        if (recording != null) {
            Recording old = recording;
            recording = null;
            try {
                if (old.getState() == RecordingState.RUNNING) old.stop();
                details += "; JFR=" + recordingPath;
            } catch (RuntimeException failure) { details += "; JFR stop failed: " + failure; }
            finally {
                try { old.close(); }
                catch (RuntimeException failure) { details += "; JFR close failed: " + failure; }
            }
            if (recordingPath != null && Files.isRegularFile(recordingPath))
                details += "; " + queueReport(recordingPath);
        }
        // Retransformation is deliberately outside the measured capture window.
        int rejected = restoreClasses();
        transition = "idle; stop=" + reason + "; restorationRejected=" + rejected + details;
        return status();
    }

    private String queueReport(Path path) {
        try {
            reportExecutor.execute(() -> {
                reportStatus = "exporting " + path;
                try { reportStatus = "exported " + path + "; " + CaptureReports.write(path); }
                catch (Exception | LinkageError failure) { reportStatus = "report failed for " + path + ": " + failure; }
            });
            return "report queued for " + path;
        } catch (RejectedExecutionException failure) {
            return "report queue full; raw JFR retained for offline export: " + path;
        }
    }

    private int restoreClasses() {
        if (restorationPrefixes.isEmpty()) return 0;
        List<TraceTransformer.Plan> plans = restorationPrefixes.stream().map(prefix -> new TraceTransformer.Plan(0,
                new TraceBridge.Selection(prefix, null, null, null, 0, 1), restoreGpu, false, restoreJs)).toList();
        int rejected = 0;
        for (Class<?> type : instrumentation.getAllLoadedClasses()) {
            String name = type.getName().replace('.', '/');
            if (plans.stream().noneMatch(plan -> plan.selectClass(name))) continue;
            if (!instrumentation.isModifiableClass(type)) { rejected++; continue; }
            try { instrumentation.retransformClasses(type); }
            catch (Exception | LinkageError failure) { rejected++; }
        }
        // Any in-flight/failed restoration can only leave generation-rejected hooks.
        if (rejected == 0) { restorationPrefixes.clear(); restoreGpu = false; restoreJs = false; }
        return rejected;
    }

    @Override public synchronized String status() {
        return transition + (recording == null ? "" : " [" + recording.getState() + "; JFR=" + recordingPath + "]")
                + "; " + transformer.summary() + "; " + TraceBridge.statistics()
                + (sink == null ? "" : "; " + sink.statistics())
                + "; report=" + reportStatus + ", reportQueue=" + reportExecutor.getQueue().size();
    }
}
