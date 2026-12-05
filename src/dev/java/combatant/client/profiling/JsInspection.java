/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.profiling;

import com.caoccao.javet.interop.IV8InspectorListener;
import com.caoccao.javet.interop.V8Inspector;
import com.caoccao.javet.interop.V8Runtime;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import combatant.profiling.agent.TraceBridge;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.LongAdder;
import jdk.jfr.Category;
import jdk.jfr.Event;
import jdk.jfr.Name;
import jdk.jfr.StackTrace;

final class JsInspection {
    private static final int MAX_ISOLATES = 256;
    private static final int MAX_PROFILE_CHARS = 256 * 1024;
    private static final int SAMPLE_INTERVAL_MICROS = 1000;
    private static final long PROFILE_SPACING_NANOS = 50_000_000L;
    private final int profileLimit;
    private final ArrayList<Isolate> isolates = new ArrayList<>();
    private final ThreadMXBean threads = ManagementFactory.getThreadMXBean();
    private final LongAdder completed = new LongAdder(), failed = new LongAdder(), exported = new LongAdder();
    private int profiles, isolateSequence;
    private volatile boolean closed;

    JsInspection(int profileLimit) { this.profileLimit = profileLimit; }

    private static final class Isolate {
        final WeakReference<V8Runtime> runtime;
        final int id;
        long lastProfile;
        boolean attempted, inUse;
        Isolate(V8Runtime runtime, int id) { this.runtime = new WeakReference<>(runtime); this.id = id; }
    }

    private record Choice(Isolate isolate, boolean profile, String status) {}

    private synchronized Choice select(V8Runtime runtime) {
        if (closed) return new Choice(null, false, "capture_closed");
        isolates.removeIf(entry -> entry.runtime.get() == null && !entry.inUse);
        Isolate isolate = null;
        for (Isolate entry : isolates) if (entry.runtime.get() == runtime) { isolate = entry; break; }
        if (isolate == null) {
            if (isolateSequence >= MAX_ISOLATES) return new Choice(null, false, "isolate_limit");
            isolate = new Isolate(runtime, ++isolateSequence);
            isolates.add(isolate);
        }
        if (isolate.inUse) return new Choice(isolate, false, "isolate_busy");
        if (profiles >= profileLimit) return new Choice(isolate, false, "profile_budget");
        long now = System.nanoTime();
        if (isolate.attempted && now - isolate.lastProfile < PROFILE_SPACING_NANOS)
            return new Choice(isolate, false, "profile_spacing");
        isolate.attempted = true;
        isolate.inUse = true;
        isolate.lastProfile = now;
        profiles++;
        return new Choice(isolate, true, "requested");
    }

    private synchronized void release(Choice choice) {
        if (choice.profile()) choice.isolate().inUse = false;
    }

    private long cpuNanos() {
        if (Thread.currentThread().isVirtual()) return -1;
        try {
            return threads.isCurrentThreadCpuTimeSupported() && threads.isThreadCpuTimeEnabled()
                    ? threads.getCurrentThreadCpuTime() : -1;
        } catch (RuntimeException | LinkageError failure) { return -1; }
    }

    TraceBridge.Zone begin(TraceBridge.JsExecution execution) {
        if (closed) return null;
        long setupStart = System.nanoTime();
        ExecutionEvent event = new ExecutionEvent();
        event.captureId = execution.capture(); event.executionId = execution.id(); event.parentSpanId = execution.parentSpan();
        event.observedFrameId = execution.frame(); event.taskId = execution.task(); event.javaThreadId = execution.thread();
        event.method = execution.method(); event.samplingIntervalMicros = SAMPLE_INTERVAL_MICROS;
        Choice choice = execution.runtime() instanceof V8Runtime runtime ? select(runtime) : new Choice(null, false, "runtime_loader_mismatch");
        event.isolateId = choice.isolate() == null ? 0 : choice.isolate().id;
        event.profileStatus = choice.status();
        ProfileSession profile = null;
        if (choice.profile()) {
            try {
                profile = new ProfileSession((V8Runtime) execution.runtime());
                profile.start(event);
                event.profileStatus = "sampling";
            } catch (Exception | LinkageError failure) {
                if (profile != null) profile.close();
                profile = null;
                event.profileStatus = "start_failed:" + failure.getClass().getSimpleName();
                failed.increment();
                release(choice);
            }
        }
        ProfileSession activeProfile = profile;
        long cpuStart = cpuNanos();
        event.begin();
        event.startNanos = System.nanoTime();
        event.setupNanos = event.startNanos - setupStart;
        return (exceptional, endNanos) -> {
            long cpuEnd = cpuNanos();
            event.endNanos = endNanos;
            event.wallNanos = Math.max(0, endNanos - event.startNanos);
            event.threadCpuNanos = cpuStart >= 0 && cpuEnd >= cpuStart ? cpuEnd - cpuStart : -1;
            event.exceptional = exceptional;
            event.end();
            try {
                if (activeProfile != null) {
                    activeProfile.stop(event);
                    if ("captured".equals(event.profileStatus)) exported.increment();
                    else failed.increment();
                }
            } catch (Exception | LinkageError failure) {
                event.profileStatus = "stop_failed:" + failure.getClass().getSimpleName();
                failed.increment();
            } finally {
                if (activeProfile != null) { activeProfile.close(); release(choice); }
                event.teardownNanos = Math.max(0, System.nanoTime() - endNanos);
                completed.increment();
                if (!closed) event.commit();
            }
        };
    }

    synchronized void close() {
        // In-flight inspector sessions close on their executing thread, even after capture timeout.
        closed = true;
        isolates.clear();
    }

    synchronized String statistics() {
        return "JS boundaries=" + completed.sum() + ", isolates=" + isolateSequence + ", profileAttempts=" + profiles
                + ", profilesCaptured=" + exported.sum() + ", profileFailures=" + failed.sum();
    }

    private static final class ProfileSession implements IV8InspectorListener {
        private final V8Inspector inspector;
        private volatile int expected;
        private volatile JsonObject response;
        private volatile String responseStatus;

        ProfileSession(V8Runtime runtime) throws Exception {
            inspector = runtime.createV8Inspector("Combatant CPU capture");
            inspector.addListeners(this);
        }

        private JsonObject request(int id, String method, String params) throws Exception {
            response = null;
            responseStatus = null;
            expected = id;
            inspector.sendRequest("{\"id\":" + id + ",\"method\":\"" + method + "\"" + params + "}");
            JsonObject result = response;
            if (result == null || result.has("error"))
                throw new IllegalStateException(responseStatus == null ? "CDP response missing or rejected" : responseStatus);
            return result;
        }

        void start(ExecutionEvent event) throws Exception {
            request(1, "Profiler.enable", "");
            request(2, "Profiler.setSamplingInterval", ",\"params\":{\"interval\":" + SAMPLE_INTERVAL_MICROS + "}");
            event.profileStartBeforeNanos = System.nanoTime();
            try { request(3, "Profiler.start", ""); }
            finally { event.profileStartAfterNanos = System.nanoTime(); }
        }

        void stop(ExecutionEvent event) throws Exception {
            event.profileStopBeforeNanos = System.nanoTime();
            JsonObject reply;
            try { reply = request(4, "Profiler.stop", ""); }
            finally { event.profileStopAfterNanos = System.nanoTime(); }
            JsonObject result = reply.getAsJsonObject("result");
            JsonObject profile = result == null ? null : result.getAsJsonObject("profile");
            if (profile == null || !profile.has("nodes") || !profile.has("startTime") || !profile.has("endTime")) {
                event.profileStatus = "invalid_profile";
                return;
            }
            event.v8StartMicros = profile.get("startTime").getAsLong();
            event.v8EndMicros = profile.get("endTime").getAsLong();
            event.samples = profile.has("samples") ? profile.getAsJsonArray("samples").size() : 0;
            String payload = profile.toString();
            if (payload.length() > MAX_PROFILE_CHARS) { event.profileStatus = "profile_size_limit"; return; }
            event.profile = payload;
            event.profileStatus = "captured";
        }

        void close() {
            expected = 0;
            response = null;
            try { inspector.close(); }
            catch (Exception | LinkageError failure) { /* isolate teardown may already have closed this session */ }
        }

        @Override public void receiveResponse(String message) {
            if (expected == 0) return;
            if (message.length() > MAX_PROFILE_CHARS + 4096) { responseStatus = "profile_size_limit"; return; }
            try {
                JsonObject reply = JsonParser.parseString(message).getAsJsonObject();
                if (reply.has("id") && reply.get("id").getAsInt() == expected) response = reply;
            } catch (RuntimeException failure) { responseStatus = "invalid_cdp_response"; }
        }
        @Override public void receiveNotification(String message) {}
        @Override public void sendRequest(String message) {}
        @Override public void flushProtocolNotifications() {}
        @Override public void runIfWaitingForDebugger(int contextGroupId) {}
    }

    @Name("combatant.JsExecution") @Category({"Combatant", "JavaScript"}) @StackTrace(false)
    public static final class ExecutionEvent extends Event {
        public long captureId, executionId, parentSpanId, observedFrameId, taskId, javaThreadId;
        public long startNanos, endNanos, wallNanos, threadCpuNanos, setupNanos, teardownNanos;
        public long profileStartBeforeNanos, profileStartAfterNanos, profileStopBeforeNanos, profileStopAfterNanos;
        public long v8StartMicros, v8EndMicros;
        public int isolateId, samplingIntervalMicros, samples;
        public boolean exceptional;
        public String method, profileStatus, profile;
    }
}
