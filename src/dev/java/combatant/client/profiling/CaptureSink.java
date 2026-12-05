/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.profiling;

import combatant.profiling.agent.TraceBridge;
import com.mojang.jtracy.TracyClient;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.concurrent.atomic.LongAdder;
import jdk.jfr.Category;
import jdk.jfr.Event;
import jdk.jfr.FlightRecorder;
import jdk.jfr.Name;
import jdk.jfr.StackTrace;
import jdk.jfr.Timespan;

/** A trace and its JFR sidecar share capture/span IDs. JFR retains a bounded rolling history. */
public final class CaptureSink implements TraceBridge.Sink {
    private final TraceBridge.Selection selection;
    private final TraceBridge.CaptureOptions options;
    private final ThreadMXBean threads = ManagementFactory.getThreadMXBean();
    private final boolean cpuTime = threads.isCurrentThreadCpuTimeSupported() && threads.isThreadCpuTimeEnabled();
    private final ThreadLocal<Boolean> named = new ThreadLocal<>();
    private final DrawInspection gpu;
    private final JsInspection js;
    private final LongAdder tracyMissingZones = new LongAdder();
    private final LongAdder tracyErrors = new LongAdder();
    private volatile boolean closed;
    private volatile boolean detailed;
    private boolean gpuPrepared;
    private long capture, origin;

    public CaptureSink(TraceBridge.Selection selection, TraceBridge.CaptureOptions options) {
        this.selection = selection;
        this.options = options;
        gpu = options.gpu() ? new DrawInspection() : null;
        js = options.jsProfiles() > 0 ? new JsInspection(options.jsProfiles()) : null;
        if (js != null) FlightRecorder.register(JsInspection.ExecutionEvent.class);
        FlightRecorder.register(SpanEvent.class);
        FlightRecorder.register(FrameEvent.class);
        FlightRecorder.register(GpuEvent.class);
        FlightRecorder.register(SummaryEvent.class);
        FlightRecorder.register(TaskEvent.class);
        FlightRecorder.register(NativeCallEvent.class);
        FlightRecorder.register(GpuSubmissionEvent.class);
        FlightRecorder.register(FrameBeginEvent.class);
        FlightRecorder.register(TaskAwaitEvent.class);
        FlightRecorder.register(GpuSemaphoreEvent.class);
        FlightRecorder.register(TriggerEvent.class);
        detailed = options.trigger() == null;
    }

    @Override public void prepare() {
        if (gpu != null && detailed) { gpu.prepare(); gpuPrepared = true; }
    }

    @Override public void triggered(TraceBridge.TriggerMark mark) {
        var event = new TriggerEvent();
        event.captureId = mark.capture(); event.frameId = mark.frame(); event.presentedCount = mark.presented();
        event.monotonicNanos = mark.nanos(); event.intervalNanos = mark.intervalNanos();
        event.thresholdNanos = mark.thresholdNanos(); event.preSeconds = mark.preSeconds(); event.postSeconds = mark.postSeconds();
        event.reason = mark.reason();
        try { event.commit(); }
        finally { detailed = true; }
    }

    @Override public void started(long capture, long originNanos) {
        this.capture = capture;
        origin = originNanos;
        if (gpu != null) gpu.started(capture);
    }

    private long cpuNanos() {
        if (!cpuTime || Thread.currentThread().isVirtual()) return -1;
        try { return threads.getCurrentThreadCpuTime(); }
        catch (RuntimeException | LinkageError failure) { return -1; }
    }

    @Override public TraceBridge.Zone begin(TraceBridge.Span span) {
        if (closed) return null;
        SpanEvent event = new SpanEvent();
        event.captureId = span.capture();
        event.spanId = span.id();
        event.parentSpanId = span.parent();
        event.depth = span.depth();
        event.observedFrameId = span.frame();
        event.taskId = span.task();
        event.javaThreadId = Thread.currentThread().threadId();
        event.method = span.label();
        event.startNanos = span.startNanos();
        long cpuStart = cpuNanos();
        event.begin();
        AutoCloseable opened = null;
        try {
            if (named.get() == null) {
                TracyClient.setThreadName(Thread.currentThread().getName(), 0);
                named.set(Boolean.TRUE);
            }
            var zone = TracyClient.beginZone(span.label(), false);
            if (zone != null) opened = zone::close;
            else tracyMissingZones.increment();
        } catch (RuntimeException | LinkageError failure) { tracyErrors.increment(); }
        AutoCloseable zone = opened;
        return (exceptional, endNanos) -> {
            long cpuEnd = cpuNanos();
            event.endNanos = endNanos;
            event.wallNanos = Math.max(0, endNanos - span.startNanos());
            event.threadCpuNanos = cpuStart >= 0 && cpuEnd >= cpuStart ? cpuEnd - cpuStart : -1;
            event.exceptional = exceptional;
            event.end();
            try {
                if (zone != null) zone.close();
            } catch (Exception | LinkageError failure) {
                tracyErrors.increment();
            } finally {
                if (!closed) event.commit();
            }
        };
    }

    @Override public void frame(TraceBridge.Frame frame) {
        if (closed) return;
        FrameEvent event = new FrameEvent();
        event.captureId = frame.capture();
        event.frameId = frame.frame();
        event.presentedCount = frame.presented();
        event.monotonicNanos = frame.nanos();
        event.javaThreadId = Thread.currentThread().threadId();
        event.clockBeforeNanos = System.nanoTime();
        event.begin();
        event.clockAfterNanos = System.nanoTime();
        event.end();
        event.commit();
        try { TracyClient.markFrame(); }
        catch (RuntimeException | LinkageError failure) { tracyErrors.increment(); }
        if (gpu != null && detailed) gpu.frame(frame.frame());
    }

    @Override public TraceBridge.Zone jsBegin(TraceBridge.JsExecution execution) {
        return closed || js == null ? null : js.begin(execution);
    }

    @Override public TraceBridge.Zone gpuBegin(TraceBridge.GpuRegion region) {
        return closed || gpu == null ? null : gpu.begin(region);
    }

    @Override public void gpuBackendClosed(Object backend) {
        if (gpu != null) gpu.backendClosed(backend);
    }

    @Override public void gpuBinding(String operation, Object commandBuffer, int bindPoint, long handle) {
        if (!closed && gpu != null) gpu.binding(operation, commandBuffer, bindPoint, handle);
    }

    @Override public void gpuPass(Object pass, Object descriptor) {
        if (!closed && gpu != null) gpu.pass(pass, descriptor);
    }

    @Override public void frameBegin(long frameId, long nanos) {
        if (closed) return;
        var event = new FrameBeginEvent();
        event.captureId = capture; event.frameId = frameId; event.monotonicNanos = nanos;
        event.javaThreadId = Thread.currentThread().threadId();
        event.clockBeforeNanos = System.nanoTime();
        event.begin();
        event.clockAfterNanos = System.nanoTime();
        event.end(); event.commit();
        if (gpu != null && detailed) {
            if (!gpuPrepared) { gpu.prepare(); gpuPrepared = true; }
            gpu.frameBegin(frameId);
        }
    }

    @Override public void gpuCommandBuffer(Object commandBuffer) {
        if (!closed && gpu != null) gpu.commandBuffer(commandBuffer);
    }

    @Override public void gpuEnqueued(Object submission, Object commandBuffer, int stage) {
        if (!closed && gpu != null) gpu.enqueued(submission, commandBuffer, stage);
    }

    @Override public void gpuSemaphore(Object submission, int stage, long semaphore, long value, long stageMask, boolean signal) {
        if (!closed && gpu != null) gpu.semaphore(submission, stage, semaphore, value, stageMask, signal);
    }

    @Override public void gpuSubmitResult(Object submission, Object queue, int result) {
        if (!closed && gpu != null) gpu.submitResult(submission, queue, result);
    }

    @Override public boolean drainGpu() { return gpu == null || gpu.drain(); }

    @Override public void task(TraceBridge.TaskExecution execution) {
        if (closed) return;
        TraceBridge.TaskLink link = execution.link();
        TaskEvent event = new TaskEvent();
        event.captureId = link.capture();
        event.taskId = link.id();
        event.submittingSpanId = link.submittingSpan();
        event.observedFrameId = link.frame();
        event.submittingThreadId = link.submitThread();
        event.dispatchThreadId = execution.dispatchThread();
        event.queuedNanos = link.queuedNanos();
        event.dispatchNanos = execution.dispatchNanos();
        event.endNanos = execution.endNanos();
        event.outcome = execution.outcome().name();
        event.commit();
    }

    @Override public void taskAwait(TraceBridge.TaskAwait await) {
        if (closed) return;
        var event = new TaskAwaitEvent();
        event.captureId = await.capture(); event.awaitId = await.id(); event.taskId = await.task();
        event.parentSpanId = await.parentSpan(); event.observedFrameId = await.frame(); event.javaThreadId = await.thread();
        event.startNanos = await.start(); event.endNanos = await.end(); event.exceptional = await.exceptional();
        event.commit();
    }

    @Override public void finish(String reason, String statistics) {
        closed = true;
        if (gpu != null) gpu.close();
        if (js != null) js.close();
        SummaryEvent event = new SummaryEvent();
        event.captureId = capture;
        event.originNanos = origin;
        event.endNanos = System.nanoTime();
        event.prefix = selection.prefix();
        event.root = selection.rootClass() == null ? "" : selection.rootClass() + "#" + selection.rootMethod()
                + (selection.descriptor() == null ? "" : selection.descriptor());
        event.region = selection.region() == null ? "" : selection.region().toString();
        event.threadFilter = selection.threadFilter().toString();
        event.depth = selection.depth();
        event.eventBudget = selection.budget();
        event.secondsLimit = options.seconds();
        event.frameLimit = options.frames();
        event.triggerArmed = options.trigger() != null;
        event.triggered = event.triggerArmed && detailed;
        if (options.trigger() != null) {
            event.triggerThresholdNanos = options.trigger().frameThresholdNanos();
            event.preSeconds = options.trigger().preSeconds(); event.armSeconds = options.trigger().armSeconds();
        }
        event.cpuTimeAvailable = cpuTime;
        event.stopReason = reason;
        event.bridgeStatistics = statistics;
        event.gpuStatistics = statistics();
        event.commit();
    }

    @Override public String statistics() {
        return "Tracy missingZones=" + tracyMissingZones.sum() + ", errors=" + tracyErrors.sum()
                + "; " + (gpu == null ? "GPU capture disabled" : gpu.statistics())
                + "; " + (js == null ? "JS capture disabled" : js.statistics());
    }

    @Name("combatant.TraceSpan") @Category({"Combatant", "Trace"}) @StackTrace(false)
    public static final class SpanEvent extends Event {
        public long captureId, spanId, parentSpanId, observedFrameId, taskId, javaThreadId, startNanos, endNanos;
        public int depth;
        public String method;
        public boolean exceptional;
        @Timespan(Timespan.NANOSECONDS) public long wallNanos;
        @Timespan(Timespan.NANOSECONDS) public long threadCpuNanos;
    }

    @Name("combatant.TraceFrame") @Category({"Combatant", "Trace"}) @StackTrace(false)
    public static final class FrameEvent extends Event {
        public long captureId, frameId, presentedCount, monotonicNanos, javaThreadId, clockBeforeNanos, clockAfterNanos;
    }

    @Name("combatant.FrameBegin") @Category({"Combatant", "Trace"}) @StackTrace(false)
    public static final class FrameBeginEvent extends Event {
        public long captureId, frameId, monotonicNanos, javaThreadId, clockBeforeNanos, clockAfterNanos;
    }

    @Name("combatant.NativeGpuCall") @Category({"Combatant", "GPU"}) @StackTrace(true)
    public static final class NativeCallEvent extends Event {
        public long captureId, regionId, parentSpanId, frameId, javaThreadId, commandBufferId, passId;
        public long nativePipeline, nativeProgramPipeline, cpuStartNanos, cpuEndNanos;
        public int logicalDraws, passWidth, passHeight, colorAttachments;
        @Timespan(Timespan.NANOSECONDS) public long cpuElapsedNanos, observerSetupNanos;
        public String backend, kind, operation, method, integerArguments, pipelineName, timingStatus, passLabel, commandLabel;
        public boolean gpuTimestampIssued, tracyGpuZoneIssued, exceptional, depthAttachment;
    }

    @Name("combatant.GpuInterval") @Category({"Combatant", "GPU"}) @StackTrace(false)
    public static final class GpuEvent extends Event {
        public long captureId, regionId, parentSpanId, frameId, contextGeneration, commandBufferId;
        public long cpuStartNanos, cpuEndNanos, gpuStartTicks, gpuEndTicks;
        public long passId, nativePipeline, nativeProgramPipeline;
        public long clockReferenceTicks, clockReferenceNanos, clockSampleUncertaintyNanos;
        public long clockSecondReferenceTicks, clockSecondReferenceNanos, clockSecondSampleUncertaintyNanos, clockAnchorDeltaNanos;
        public int clockAnchorCount;
        public boolean clockAnchorDeltaKnown;
        public long estimatedCpuStartNanos, estimatedCpuEndNanos;
        public boolean clockEstimated, tracyGpuSubmitted;
        public String clockStatus;
        public int queueFamily, timestampValidBits;
        public double timestampPeriodNanos;
        @Timespan(Timespan.NANOSECONDS) public long elapsedNanos;
        public String backend, method, operation, kind, pipelineName, passLabel, commandLabel;
        public boolean exceptional;
    }

    @Name("combatant.GpuSubmission") @Category({"Combatant", "GPU"}) @StackTrace(false)
    public static final class GpuSubmissionEvent extends Event {
        public long captureId, frameId, submissionId, commandBufferId, monotonicNanos, queueId;
        public int queueFamily = -1, vkResult, stage = -1;
        public boolean resultKnown;
        public String phase;
    }

    @Name("combatant.GpuSemaphore") @Category({"Combatant", "GPU"}) @StackTrace(false)
    public static final class GpuSemaphoreEvent extends Event {
        public long captureId, submissionId, frameId, javaThreadId, monotonicNanos, semaphore, value, stageMask, sequence;
        public int stage;
        public boolean signal;
    }

    @Name("combatant.TaskAwait") @Category({"Combatant", "Trace"}) @StackTrace(false)
    public static final class TaskAwaitEvent extends Event {
        public long captureId, awaitId, taskId, parentSpanId, observedFrameId, javaThreadId, startNanos, endNanos;
        public boolean exceptional;
    }

    @Name("combatant.TaskExecution") @Category({"Combatant", "Trace"}) @StackTrace(false)
    public static final class TaskEvent extends Event {
        public long captureId, taskId, submittingSpanId, observedFrameId, submittingThreadId, dispatchThreadId;
        public long queuedNanos, dispatchNanos, endNanos;
        public String outcome;
    }

    @Name("combatant.CaptureTrigger") @Category({"Combatant", "Trace"}) @StackTrace(false)
    public static final class TriggerEvent extends Event {
        public long captureId, frameId, presentedCount, monotonicNanos, intervalNanos, thresholdNanos;
        public int preSeconds, postSeconds;
        public String reason;
    }

    @Name("combatant.CaptureSummary") @Category({"Combatant", "Trace"}) @StackTrace(false)
    public static final class SummaryEvent extends Event {
        public long captureId, originNanos, endNanos, eventBudget;
        public int depth, secondsLimit, frameLimit, preSeconds, armSeconds;
        public long triggerThresholdNanos;
        public boolean cpuTimeAvailable, triggerArmed, triggered;
        public String prefix, root, region, threadFilter, stopReason, bridgeStatistics, gpuStatistics;
    }
}
