/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.profiling;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.jtracy.TracyClient;
import com.mojang.renderpearl.frontend.FrontendRenderPipeline;
import com.mojang.renderpearl.backend.vulkan.VulkanQueue;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import combatant.client.render.engine.rhi.shader.ComputeDispatchCommand;
import combatant.client.render.engine.rhi.shader.PatchDrawCommand;
import combatant.client.render.engine.rhi.shader.VolumeCopyCommand;
import combatant.client.render.engine.rhi.shader.VolumeClearCommand;
import combatant.profiling.agent.TraceBridge;

import java.util.Arrays;
import java.util.IdentityHashMap;

final class DrawInspection implements AutoCloseable {
    private static final int MAX_IDENTITIES = 8192;
    private final GpuTimestampCapture timestamps = new GpuTimestampCapture();
    private final IdentityHashMap<Object, BufferState> buffers = new IdentityHashMap<>();
    private final IdentityHashMap<Object, PassInfo> passes = new IdentityHashMap<>();
    private final IdentityHashMap<Object, Long> submissions = new IdentityHashMap<>();
    private final IdentityHashMap<Object, Long> queues = new IdentityHashMap<>();
    private long identity, captureId, observedFrame = -1, glProgram, glProgramPipeline, metadataDropped, tracyErrors;
    private boolean closed;
    private long semaphoreEvents, semaphoreDropped, submissionEvents, submissionDropped;
    private static final long MAX_SEMAPHORE_EVENTS = 200_000;
    private static final long MAX_SUBMISSION_EVENTS = 200_000;

    synchronized void prepare() { timestamps.initialize(); }

    synchronized void started(long capture) { captureId = capture; }

    private BufferState buffer(Object commandBuffer, boolean knownGraphics) {
        if (commandBuffer == null) return null;
        BufferState state = buffers.get(commandBuffer);
        if (state == null) {
            if (buffers.size() >= MAX_IDENTITIES) { metadataDropped++; return null; }
            state = new BufferState(++identity);
            buffers.put(commandBuffer, state);
        }
        state.graphicsQueue |= knownGraphics;
        return state;
    }

    private long identify(IdentityHashMap<Object, Long> map, Object object) {
        if (object == null) return 0;
        Long id = map.get(object);
        if (id != null) return id;
        if (map.size() >= MAX_IDENTITIES) { metadataDropped++; return 0; }
        id = ++identity;
        map.put(object, id);
        return id;
    }

    private record PassInfo(long id, String label, int width, int height, int colorAttachments, boolean depth) {}

    synchronized void pass(Object pass, Object descriptor) {
        if (closed || pass == null || !RenderSystem.isOnRenderThread()) return;
        if (descriptor == null) { passes.remove(pass); return; }
        if (!(descriptor instanceof RenderPassDescriptor info)) return;
        if (pass != descriptor) {
            PassInfo pending = passes.remove(descriptor);
            if (pending != null) { passes.put(pass, pending); return; }
        }
        if (passes.size() >= MAX_IDENTITIES) { metadataDropped++; return; }
        String label = "";
        try { if (info.label() != null) label = info.label().get(); }
        catch (RuntimeException | LinkageError failure) { metadataDropped++; }
        var area = info.renderArea();
        passes.put(pass, new PassInfo(++identity, label == null ? "" : label,
                area.width(), area.height(), info.colorAttachments().size(), info.depthAttachment() != null));
    }

    synchronized void commandBuffer(Object value) {
        if (!closed) buffer(value, true);
    }

    synchronized void binding(String operation, Object commandBuffer, int bindPoint, long handle) {
        if (closed) return;
        if (commandBuffer != null) {
            BufferState state = buffer(commandBuffer, false);
            if (state != null) {
                if (bindPoint == 0) state.graphicsPipeline = handle;
                else if (bindPoint == 1) state.computePipeline = handle;
            }
        } else if (RenderSystem.isOnRenderThread()) {
            if (operation.equals("glUseProgram")) glProgram = handle & 0xffffffffL;
            else if (operation.equals("glBindProgramPipeline")) glProgramPipeline = handle & 0xffffffffL;
        }
    }

    synchronized void enqueued(Object submission, Object commandBuffer, int stage) {
        if (closed) return;
        BufferState state = buffers.remove(commandBuffer);
        if (submissionEvents >= MAX_SUBMISSION_EVENTS) { submissionDropped++; return; }
        long id = identify(submissions, submission);
        if (id == 0) return;
        var event = new CaptureSink.GpuSubmissionEvent();
        event.captureId = captureId;
        event.frameId = observedFrame;
        event.submissionId = id;
        event.commandBufferId = state == null ? 0 : state.id;
        event.stage = stage;
        event.phase = "ENQUEUED";
        submissionEvents++;
        event.monotonicNanos = System.nanoTime();
        event.commit();
    }

    synchronized void semaphore(Object submission, int stage, long semaphore, long value, long stageMask, boolean signal) {
        if (closed) return;
        if (semaphoreEvents >= MAX_SEMAPHORE_EVENTS) { semaphoreDropped++; return; }
        long id = identify(submissions, submission);
        if (id == 0) return;
        var event = new CaptureSink.GpuSemaphoreEvent();
        event.captureId = captureId; event.submissionId = id; event.frameId = observedFrame;
        event.javaThreadId = Thread.currentThread().threadId(); event.monotonicNanos = System.nanoTime();
        event.semaphore = semaphore; event.value = value; event.stageMask = stageMask; event.signal = signal;
        event.stage = stage; event.sequence = ++semaphoreEvents;
        event.commit();
    }

    synchronized void submitResult(Object submission, Object queue, int result) {
        if (closed) return;
        if (submissionEvents >= MAX_SUBMISSION_EVENTS) { submissions.remove(submission); submissionDropped++; return; }
        long id = identify(submissions, submission);
        if (id == 0) return;
        submissions.remove(submission);
        var event = new CaptureSink.GpuSubmissionEvent();
        event.captureId = captureId;
        event.frameId = observedFrame;
        event.submissionId = id;
        event.queueId = identify(queues, queue);
        if (queue instanceof VulkanQueue vk) event.queueFamily = vk.queueFamilyIndex();
        event.resultKnown = true;
        event.vkResult = result;
        event.phase = "SUBMIT_RESULT";
        submissionEvents++;
        event.monotonicNanos = System.nanoTime();
        event.commit();
    }

    synchronized TraceBridge.Zone begin(TraceBridge.GpuRegion region) {
        if (closed) return null;
        boolean vulkan = region.operation().startsWith("org.lwjgl.vulkan.");
        boolean owner = RenderSystem.isOnRenderThread();
        String operation = region.operation();
        String nativeName = operation.substring(operation.lastIndexOf('.', operation.indexOf('(')) + 1, operation.indexOf('('));
        if (nativeName.startsWith("ngl") || nativeName.startsWith("nvk")) nativeName = nativeName.substring(1);
        boolean draw = nativeName.startsWith("glDraw") || nativeName.startsWith("glMultiDraw") || nativeName.startsWith("vkCmdDraw");
        boolean dispatch = nativeName.startsWith("glDispatchCompute") || nativeName.startsWith("vkCmdDispatch");
        if (owner) observedFrame = region.frame();
        BufferState state = vulkan ? buffer(region.commandBuffer(), region.graphicsQueue()) : null;
        var event = new CaptureSink.NativeCallEvent();
        event.captureId = region.capture();
        event.regionId = region.id();
        event.parentSpanId = region.parentSpan();
        event.frameId = region.frame();
        event.javaThreadId = Thread.currentThread().threadId();
        event.backend = vulkan ? "Vulkan" : "OpenGL";
        event.operation = operation;
        event.method = region.label();
        event.kind = !region.timestamp() ? "CPU_BOUNDARY" : draw ? "DRAW" : dispatch ? "DISPATCH"
                : nativeName.contains("Barrier") ? "BARRIER"
                : nativeName.contains("Rendering") || nativeName.contains("RenderPass") || nativeName.contains("Subpass")
                    ? "PASS_BOUNDARY" : "TRANSFER_OR_CLEAR";
        event.integerArguments = Arrays.toString(region.integerArguments());
        event.logicalDraws = draw ? logicalDraws(nativeName, operation, region.integerArguments()) : 0;
        event.commandBufferId = state == null ? 0 : state.id;
        PassInfo pass = owner ? passes.get(region.pass()) : null;
        event.passId = pass == null ? 0 : pass.id();
        event.passLabel = pass == null ? "" : pass.label();
        if (pass != null) {
            event.passWidth = pass.width(); event.passHeight = pass.height();
            event.colorAttachments = pass.colorAttachments(); event.depthAttachment = pass.depth();
        }
        event.pipelineName = switch (region.pipeline()) {
            case FrontendRenderPipeline pipeline -> pipeline.name();
            case ComputeDispatchCommand command -> command.pipeline().label();
            case PatchDrawCommand command -> command.pipeline().label();
            case null, default -> "";
        };
        event.commandLabel = switch (region.pipeline()) {
            case ComputeDispatchCommand command -> command.label();
            case PatchDrawCommand command -> command.label();
            case VolumeCopyCommand command -> command.label();
            case VolumeClearCommand command -> command.label();
            case null, default -> "";
        };
        if ((owner || vulkan) && (draw || dispatch)) {
            event.nativePipeline = vulkan ? state == null ? 0 : dispatch ? state.computePipeline : state.graphicsPipeline : glProgram;
            event.nativeProgramPipeline = vulkan ? 0 : glProgramPipeline;
        }
        AutoCloseable zone = null;
        try {
            var opened = TracyClient.beginZone(operation, false);
            if (opened != null) zone = opened::close;
        } catch (RuntimeException | LinkageError failure) { tracyErrors++; }
        GpuTimestampCapture.Start start = region.timestamp()
                ? timestamps.begin(vulkan, region.commandBuffer(), state != null && state.graphicsQueue, event)
                : new GpuTimestampCapture.Start(null, "CPU only");
        event.timingStatus = start.status();
        event.begin();
        event.cpuStartNanos = System.nanoTime();
        event.observerSetupNanos = Math.max(0, event.cpuStartNanos - region.startNanos());
        AutoCloseable openedZone = zone;
        return (exceptional, endNanos) -> end(event, start.ticket(), openedZone, exceptional, endNanos);
    }

    private synchronized void end(CaptureSink.NativeCallEvent event, GpuTimestampCapture.Ticket ticket,
                                  AutoCloseable zone, boolean exceptional, long endNanos) {
        event.cpuEndNanos = endNanos;
        event.cpuElapsedNanos = Math.max(0, endNanos - event.cpuStartNanos);
        event.exceptional = exceptional;
        try {
            if (ticket != null) {
                event.gpuTimestampIssued = timestamps.end(ticket, exceptional, endNanos);
                if (!event.gpuTimestampIssued) event.timingStatus = "end timestamp failed";
            }
        } finally {
            try { if (zone != null) zone.close(); }
            catch (Exception | LinkageError failure) { tracyErrors++; }
            finally { event.end(); if (!closed) event.commit(); }
        }
    }

    private static int logicalDraws(String name, String descriptor, int[] args) {
        if (name.contains("IndirectCount")) return -1;
        if (name.startsWith("vkCmdDrawMulti"))
            return descriptor.endsWith("(Lorg/lwjgl/vulkan/VkCommandBuffer;IJIII)V")
                    || descriptor.endsWith("(Lorg/lwjgl/vulkan/VkCommandBuffer;IJIIIJ)V") ? args[0] : -1;
        if (name.startsWith("vkCmdDraw") && name.contains("Indirect")) return args.length >= 2 ? args[0] : -1;
        if (name.startsWith("glMultiDraw")) {
            if (name.contains("Indirect") && args.length >= 3) return args[args.length - 2];
            // Raw RenderPearl multi-draw signatures expose the draw count as an integer argument.
            if (descriptor.endsWith("(IJJI)V") || descriptor.endsWith("(IJIJIJ)V")) return args[args.length - 1];
            return -1;
        }
        return 1;
    }

    synchronized void frameBegin(long frame) {
        observedFrame = frame;
        timestamps.initialize();
    }

    synchronized void frame(long frame) {
        observedFrame = frame;
        timestamps.pump();
    }

    synchronized boolean drain() { return timestamps.drain(); }

    synchronized void backendClosed(Object backend) {
        timestamps.backendClosed(backend);
        buffers.clear(); submissions.clear(); passes.clear(); queues.clear(); glProgram = glProgramPipeline = 0;
    }

    @Override public synchronized void close() {
        if (closed) return;
        timestamps.close();
        closed = true;
        buffers.clear(); submissions.clear(); passes.clear(); queues.clear();
    }

    synchronized String statistics() {
        return timestamps.statistics() + ", metadataDropped=" + metadataDropped + ", semaphoreEvents=" + semaphoreEvents + ", semaphoreDropped=" + semaphoreDropped + ", submissionEvents=" + submissionEvents
                + ", submissionDropped=" + submissionDropped + ", drawTracyErrors=" + tracyErrors;
    }

    private static final class BufferState {
        final long id;
        boolean graphicsQueue;
        long graphicsPipeline, computePipeline;
        BufferState(long id) { this.id = id; }
    }
}
