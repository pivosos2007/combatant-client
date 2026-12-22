/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.profiling;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.GpuQueryPool;
import com.mojang.renderpearl.backend.api.CommandEncoderBackend;
import com.mojang.renderpearl.backend.api.GpuDeviceBackend;
import combatant.client.mixininterface.IGlBackendInfo;
import com.mojang.renderpearl.backend.opengl.GlQueryPool;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import combatant.client.mixininterface.IVulkanBackendInfo;
import combatant.client.mixins.accessors.FrontendGpuDeviceAccessor;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkQueueFamilyProperties;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.OptionalLong;

final class GpuTimestampCapture implements AutoCloseable {
    private static final int PAIRS_PER_PAGE = 1024;
    private static final int MAX_PAGES = 8, VK_MAX_PAGES = 32, VK_PAIRS_PER_PAGE = 256;
    private static final int GL_POLL_PAIRS_PER_PUMP = 2048;
    private static final long VK_CALIBRATION_INTERVAL_NANOS = 1_000_000_000L;
    private final ArrayList<Page> pages = new ArrayList<>();
    private final ArrayDeque<Page> freeGlPages = new ArrayDeque<>();
    private GpuDeviceBackend backend;
    private CommandEncoderBackend glEncoder;
    private Thread owner;
    private GLCapabilities capabilities;
    private long deviceGeneration;
    private int validBits, graphicsFamily = -1;
    private int[] vulkanFamilyBits = new int[0];
    private double period;
    private boolean closed, disabled;
    private long resolved, saturated, unsupported, unresolved, invalid, errors, abandonedPages;
    private long pollNanos, pollMaxNanos, polls, poolCreationNanos, pagesCreated, glPagesReused;
    private GpuClockCalibration calibration;
    private TracyGpuTimeline tracy;
    private String tracyStatus = "not initialized";
    private long calibrationNanos, calibrationMaxNanos, calibrationAttempts, calibrationFailures;
    private long lastCalibrationAttempt;
    private boolean calibrationAttempted;
    private String calibrationStatus = "not sampled";

    private static GpuDeviceBackend activeBackend() {
        return RenderSystem.tryGetDevice() instanceof FrontendGpuDeviceAccessor accessor
                ? accessor.combatant$getBackend() : null;
    }

    private boolean sameOwner() {
        if (owner != Thread.currentThread() || !RenderSystem.isOnRenderThread() || activeBackend() != backend) return false;
        if (backend instanceof IGlBackendInfo) {
            try { return GL.getCapabilities() == capabilities; }
            catch (RuntimeException | LinkageError failure) { return false; }
        }
        return backend instanceof VulkanDevice;
    }

    private boolean prepare(boolean vulkan) {
        if (closed || disabled || !RenderSystem.isOnRenderThread()) return false;
        GpuDeviceBackend current = activeBackend();
        if (vulkan ? !(current instanceof VulkanDevice) : !(current instanceof IGlBackendInfo)) return false;
        if (backend != null) return sameOwner();
        if (current instanceof IGlBackendInfo) {
            GLCapabilities caps = GL.getCapabilities();
            if (!(caps.OpenGL33 || caps.GL_ARB_timer_query)) return false;
            validBits = GL15C.glGetQueryi(GL33C.GL_TIMESTAMP, GL15C.GL_QUERY_COUNTER_BITS);
            capabilities = caps;
            period = 1.0;
        } else if (current instanceof VulkanDevice vk) {
            if (!(vk instanceof IVulkanBackendInfo access) || access.combatant$physicalDevice() == null) return false;
            graphicsFamily = vk.graphicsQueue().queueFamilyIndex();
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var physical = access.combatant$physicalDevice().vkPhysicalDevice();
                var count = stack.mallocInt(1);
                VK12.vkGetPhysicalDeviceQueueFamilyProperties(physical, count, null);
                var properties = VkQueueFamilyProperties.calloc(count.get(0), stack);
                VK12.vkGetPhysicalDeviceQueueFamilyProperties(physical, count, properties);
                if (count.get(0) < 1) return false;
                vulkanFamilyBits = new int[count.get(0)];
                for (int i = 0; i < vulkanFamilyBits.length; i++) vulkanFamilyBits[i] = properties.get(i).timestampValidBits();
                if (graphicsFamily < 0 || graphicsFamily >= vulkanFamilyBits.length) return false;
                validBits = vulkanFamilyBits[graphicsFamily];
            }
            period = vk.getDeviceInfo().timestampPeriod();
        }
        if ((current instanceof IGlBackendInfo && (validBits < 1 || validBits > 64))
                || !Double.isFinite(period) || period <= 0) return false;
        backend = current;
        glEncoder = current instanceof IGlBackendInfo ? current.createCommandEncoder() : null;
        owner = Thread.currentThread();
        deviceGeneration++;
        return true;
    }

    synchronized void initialize() {
        if (closed || disabled || calibrationAttempted) return;
        try {
            GpuDeviceBackend current = activeBackend();
            if (current == null || !prepare(current instanceof VulkanDevice)) {
                calibrationStatus = "backend unavailable at capture setup";
                return;
            }
            sampleCalibration();
        } catch (RuntimeException | LinkageError failure) {
            calibrationStatus = "calibration setup failed: " + failure.getClass().getSimpleName();
        }
    }

    private void sampleCalibration() {
        long started = System.nanoTime();
        calibrationAttempted = true;
        lastCalibrationAttempt = started;
        calibrationAttempts++;
        try {
            GpuClockCalibration next = GpuClockCalibration.sample(backend);
            if (next == null) {
                calibrationFailures++;
                calibrationStatus = "device clock calibration unavailable";
                return;
            }
            calibration = next;
            calibrationStatus = next.source();
            if (tracy == null) {
                try {
                    tracy = TracyGpuTimeline.acquire(backend instanceof VulkanDevice);
                    tracyStatus = tracy == null ? "context unavailable or context budget exhausted" : "initialized";
                } catch (RuntimeException | LinkageError failure) { tracyStatus = "context failed: " + failure.getClass().getSimpleName(); }
            }
        } catch (RuntimeException | LinkageError failure) {
            calibrationFailures++;
            calibrationStatus = "calibration failed: " + failure.getClass().getSimpleName();
        } finally {
            long elapsed = System.nanoTime() - started;
            calibrationNanos += elapsed;
            calibrationMaxNanos = Math.max(calibrationMaxNanos, elapsed);
        }
    }

    record Start(Ticket ticket, String status) {}

    synchronized Start begin(boolean vulkan, Object commandBuffer, boolean knownGraphics, CaptureSink.NativeCallEvent call) {
        if (vulkan && !(commandBuffer instanceof VkCommandBuffer)) {
            unsupported++;
            return new Start(null, "unknown Vulkan command buffer");
        }
        try {
            // Device discovery and calibration stay on the render thread. Vulkan recording can run on a worker.
            if (closed || disabled || (vulkan ? (backend instanceof VulkanDevice
                    ? RenderSystem.isOnRenderThread() && !sameOwner() : !prepare(true)) : !prepare(false))) {
                unsupported++; return new Start(null, "backend or owner unavailable");
            }
            VkCommandBuffer commands = vulkan ? (VkCommandBuffer) commandBuffer : null;
            VulkanRecordingQueries.Recording recording = null;
            int family = -1, bits = validBits;
            if (vulkan) {
                if (commands.getDevice().address() != ((VulkanDevice) backend).vkDevice().address()) {
                    unsupported++; return new Start(null, "foreign Vulkan device");
                }
                recording = VulkanRecordingQueries.recording(commands);
                if (recording == null) {
                    unsupported++; return new Start(null, "unknown or reusable Vulkan recording");
                }
                family = recording.family();
                bits = family >= 0 && family < vulkanFamilyBits.length ? vulkanFamilyBits[family] : 0;
                call.nativeCommandBuffer = recording.buffer();
                call.commandRecordingId = recording.generation();
                call.recordingQueueFamily = family;
                if (bits < 1 || bits > 64) {
                    unsupported++; return new Start(null, "queue family has no timestamp support");
                }
            }
            int pairsPerPage = vulkan ? VK_PAIRS_PER_PAGE : PAIRS_PER_PAGE;
            Page page = null;
            for (int i = pages.size() - 1; i >= 0; i--) {
                Page candidate = pages.get(i);
                if (!candidate.sealed && candidate.used < pairsPerPage
                        && (vulkan ? candidate.pool instanceof VulkanRecordingQueries.QueryPage vk && vk.recording == recording
                                   : candidate.pool instanceof GlQueryPool)) {
                    page = candidate;
                    break;
                }
            }
            if (page == null) {
                page = vulkan ? null : freeGlPages.pollFirst();
                if (page != null) glPagesReused++;
                else {
                    if (pages.size() + freeGlPages.size() >= (vulkan ? VK_MAX_PAGES : MAX_PAGES)) {
                        saturated++; return new Start(null, "query capacity");
                    }
                    long createStart = System.nanoTime();
                    GpuQueryPool pool = vulkan ? VulkanRecordingQueries.createPage(commands, recording, pairsPerPage * 2)
                            : backend.createTimestampQueryPool(pairsPerPage * 2);
                    poolCreationNanos += System.nanoTime() - createStart;
                    if (pool == null) { saturated++; return new Start(null, "recording query capacity or allocation failure"); }
                    pagesCreated++;
                    page = new Page(pool);
                }
                pages.add(page);
            }
            int index = page.used++ * 2;
            Ticket ticket = new Ticket(page, index, commands, call, deviceGeneration, bits, period, family, calibration);
            if (!timestamp(ticket, index)) { unsupported++; return new Start(null, "recording no longer writable"); }
            page.open++;
            // Independent queues retain their native JFR intervals; the existing Tracy context is graphics-owner only.
            if (tracy != null && (!vulkan || knownGraphics && family == graphicsFamily && sameOwner())) ticket.tracy = tracy.begin(call);
            call.tracyGpuZoneIssued = ticket.tracy != null;
            return new Start(ticket, "issued");
        } catch (RuntimeException | LinkageError failure) {
            errors++;
            disabled = true;
            return new Start(null, "timestamp failure: " + failure.getClass().getSimpleName());
        }
    }

    private boolean timestamp(Ticket ticket, int index) {
        if (ticket.page.pool instanceof VulkanRecordingQueries.QueryPage vk) return vk.write(ticket.commands, index);
        if (glEncoder == null) return false;
        glEncoder.writeTimestamp(ticket.page.pool, index);
        return true;
    }

    synchronized boolean end(Ticket ticket, boolean exceptional, long endNanos) {
        if (ticket == null || ticket.finished) return false;
        ticket.finished = true;
        if (closed || ticket.deviceGeneration != deviceGeneration) return false;
        ticket.page.open--;
        try {
            if ((ticket.commands == null && !sameOwner()) || !timestamp(ticket, ticket.index + 1)) {
                unresolved++; ticket.page.reusable = false; return false;
            }
            ticket.exceptional = exceptional;
            ticket.cpuEndNanos = endNanos;
            var pending = ticket.page.pending;
            if (pending.isEmpty() || pending.getLast().index < ticket.index) pending.add(ticket);
            else {
                int insertion = pending.size();
                while (insertion > 0 && pending.get(insertion - 1).index > ticket.index) insertion--;
                pending.add(insertion, ticket);
            }
            return true;
        } catch (RuntimeException | LinkageError failure) {
            unresolved++;
            ticket.page.reusable = false;
            errors++;
            disabled = true;
            return false;
        } finally {
            if (tracy != null) tracy.end(ticket.tracy);
        }
    }

    synchronized void pump() {
        if (closed || disabled || pages.isEmpty() || !sameOwner()) return;
        long started = System.nanoTime();
        int glBudget = GL_POLL_PAIRS_PER_PUMP;
        for (Page page : pages) if (page.pool instanceof GlQueryPool) page.sealed = true;
        try {
            if (backend instanceof VulkanDevice vk && vk.vkDevice().getCapabilities().VK_EXT_calibrated_timestamps
                    && (!calibrationAttempted || started - lastCalibrationAttempt >= VK_CALIBRATION_INTERVAL_NANOS)) {
                sampleCalibration();
            }
            for (Iterator<Page> iterator = pages.iterator(); iterator.hasNext();) {
                Page page = iterator.next();
                if (!page.pending.isEmpty()) {
                    if (page.pool instanceof VulkanRecordingQueries.QueryPage vkPage) {
                        int first = page.pending.getFirst().index;
                        int last = page.pending.getLast().index + 2;
                        OptionalLong[] values = page.pool.getValues(first, last - first);
                        for (Iterator<Ticket> work = page.pending.iterator(); work.hasNext();) {
                            Ticket ticket = work.next();
                            OptionalLong begin = values[ticket.index - first];
                            OptionalLong end = values[ticket.index + 1 - first];
                            if (begin.isEmpty() || end.isEmpty()) {
                                if (vkPage.retired()) { work.remove(); unresolved++; }
                                continue;
                            }
                            work.remove();
                            publish(ticket, begin.getAsLong(), end.getAsLong());
                        }
                    } else {
                        for (Iterator<Ticket> work = page.pending.iterator(); work.hasNext() && glBudget > 0;) {
                            Ticket ticket = work.next();
                            glBudget--;
                            OptionalLong end = page.pool.getValue(ticket.index + 1);
                            if (end.isEmpty()) break;
                            OptionalLong begin = page.pool.getValue(ticket.index);
                            if (begin.isEmpty()) break;
                            work.remove();
                            publish(ticket, begin.getAsLong(), end.getAsLong());
                        }
                    }
                }
                if (page.open == 0 && page.pending.isEmpty()) {
                    if (page.pool instanceof GlQueryPool && page.reusable) {
                        page.used = 0;
                        page.sealed = false;
                        freeGlPages.addLast(page);
                    } else page.pool.close();
                    iterator.remove();
                }
            }
        } catch (RuntimeException | LinkageError failure) {
            errors++;
            disabled = true;
        } finally {
            long elapsed = System.nanoTime() - started;
            polls++;
            pollNanos += elapsed;
            pollMaxNanos = Math.max(pollMaxNanos, elapsed);
        }
    }

    private void publish(Ticket ticket, long start, long end) {
        long observedAt = System.nanoTime();
        long observationWindow = observedAt - ticket.issuedNanos;
        if (observationWindow < 0 || observationWindow >= Math.scalb(ticket.period, ticket.validBits)) {
            invalid++;
            return;
        }
        long delta = end - start;
        if (ticket.validBits != 64) delta &= (1L << ticket.validBits) - 1;
        double elapsed = delta * ticket.period;
        if (delta < 0 || !Double.isFinite(elapsed) || elapsed > Long.MAX_VALUE) { invalid++; return; }
        CaptureSink.GpuEvent event = new CaptureSink.GpuEvent();
        CaptureSink.NativeCallEvent call = ticket.call;
        event.captureId = call.captureId;
        event.regionId = call.regionId;
        event.parentSpanId = call.parentSpanId;
        event.frameId = call.frameId;
        event.contextGeneration = ticket.deviceGeneration;
        event.commandBufferId = call.commandBufferId;
        event.passId = call.passId;
        event.nativePipeline = call.nativePipeline;
        event.nativeProgramPipeline = call.nativeProgramPipeline;
        event.kind = call.kind;
        event.pipelineName = call.pipelineName;
        event.passLabel = call.passLabel;
        event.commandLabel = call.commandLabel;
        event.backend = call.backend;
        event.queueFamily = ticket.queueFamily;
        event.nativeCommandBuffer = call.nativeCommandBuffer;
        event.commandRecordingId = call.commandRecordingId;
        if (ticket.page.pool instanceof VulkanRecordingQueries.QueryPage vkPage) {
            var submission = vkPage.submission();
            if (submission != null) {
                event.nativeQueue = submission.queue();
                event.nativeDeviceId = submission.deviceId();
                if (submission.captureId() == call.captureId) event.nativeBatchId = submission.batchId();
                event.nativeSubmitStage = submission.stage();
                event.nativeSubmitReturnNanos = submission.returnedNanos();
            }
        }
        event.method = call.method;
        event.operation = call.operation;
        event.cpuStartNanos = call.cpuStartNanos;
        event.cpuEndNanos = ticket.cpuEndNanos;
        event.gpuStartTicks = start;
        event.gpuEndTicks = end;
        event.timestampValidBits = ticket.validBits;
        event.timestampPeriodNanos = ticket.period;
        event.elapsedNanos = Math.round(elapsed);
        GpuClockCalibration issued = ticket.calibration;
        GpuClockCalibration latest = calibration;
        if (issued != null) {
            event.clockAnchorCount = 1;
            event.clockReferenceTicks = issued.gpuTicks();
            event.clockReferenceNanos = issued.cpuNanos();
            event.clockSampleUncertaintyNanos = issued.sampleUncertaintyNanos();
            if (latest != null && latest != issued) {
                event.clockAnchorCount = 2;
                event.clockSecondReferenceTicks = latest.gpuTicks();
                event.clockSecondReferenceNanos = latest.cpuNanos();
                event.clockSecondSampleUncertaintyNanos = latest.sampleUncertaintyNanos();
            }
        }
        var mapping = GpuClockCalibration.map(issued, latest, start, end, ticket.validBits, ticket.period, observedAt);
        event.clockStatus = mapping.status();
        if (mapping.anchorDeltaNanos() != null) {
            event.clockAnchorDeltaKnown = true;
            event.clockAnchorDeltaNanos = mapping.anchorDeltaNanos();
        }
        if (mapping.begin() != null && mapping.end() != null) {
            event.clockEstimated = true;
            event.estimatedCpuStartNanos = mapping.begin();
            event.estimatedCpuEndNanos = mapping.end();
        }
        event.exceptional = ticket.exceptional;
        if (tracy != null && ticket.tracy != null) {
            event.tracyGpuSubmitted = tracy.resolve(ticket.tracy,
                    event.clockEstimated ? event.estimatedCpuStartNanos : null,
                    event.clockEstimated ? event.estimatedCpuEndNanos : null);
        }
        event.commit();
        resolved++;
    }

    synchronized boolean drain() {
        pump();
        return pages.isEmpty() || disabled;
    }

    synchronized void backendClosed(Object closing) {
        if (closing != backend) return;
        release();
        disabled = false;
        calibrationStatus = "backend changed after calibration";
    }

    @Override public synchronized void close() {
        if (closed) return;
        release();
        closed = true;
    }

    private void release() {
        pump();
        boolean current = backend != null && sameOwner();
        for (Page page : pages) {
            unresolved += page.pending.size() + page.open;
            if (current || page.pool instanceof VulkanRecordingQueries.QueryPage) {
                try { page.pool.close(); }
                catch (RuntimeException | LinkageError failure) { errors++; abandonedPages++; }
            } else abandonedPages++;
        }
        pages.clear();
        for (Page page : freeGlPages) {
            if (current) {
                try { page.pool.close(); }
                catch (RuntimeException | LinkageError failure) { errors++; abandonedPages++; }
            } else abandonedPages++;
        }
        freeGlPages.clear();
        backend = null; glEncoder = null; owner = null; capabilities = null; graphicsFamily = -1; vulkanFamilyBits = new int[0]; deviceGeneration++;
        calibration = null;
        calibrationAttempted = false;
        lastCalibrationAttempt = 0;
        if (tracy != null) {
            tracy.close();
            tracyStatus = tracy.statistics();
            tracy = null;
        }
    }

    synchronized String statistics() {
        long pending = 0;
        for (Page page : pages) pending += page.pending.size() + page.open;
        return "GPU resolved=" + resolved + ", pending=" + pending + ", saturated=" + saturated
                + ", unsupported=" + unsupported + ", unresolved=" + unresolved + ", invalid=" + invalid
                + ", errors=" + errors + ", abandonedPages=" + abandonedPages
                + ", polls=" + polls + ", pollNanos=" + pollNanos + ", pollMaxNanos=" + pollMaxNanos
                + ", poolCreationNanos=" + poolCreationNanos + ", pagesCreated=" + pagesCreated
                + ", glPagesReused=" + glPagesReused + ", calibration=" + calibrationStatus
                + ", calibrationNanos=" + calibrationNanos + ", calibrationMaxNanos=" + calibrationMaxNanos
                + ", calibrationAttempts=" + calibrationAttempts + ", calibrationFailures=" + calibrationFailures + "; "
                + (tracy == null ? "Tracy GPU " + tracyStatus : tracy.statistics()) + "; " + VulkanRecordingQueries.statistics();
    }

    private static final class Page {
        final GpuQueryPool pool;
        final ArrayList<Ticket> pending = new ArrayList<>();
        int used, open;
        boolean sealed, reusable = true;
        Page(GpuQueryPool pool) { this.pool = pool; }
    }

    static final class Ticket {
        final Page page;
        final int index;
        final VkCommandBuffer commands;
        final CaptureSink.NativeCallEvent call;
        final long deviceGeneration;
        final long issuedNanos = System.nanoTime();
        final int validBits, queueFamily;
        final double period;
        final GpuClockCalibration calibration;
        boolean finished, exceptional;
        TracyGpuTimeline.Zone tracy;
        long cpuEndNanos;
        Ticket(Page page, int index, VkCommandBuffer commands, CaptureSink.NativeCallEvent call,
               long generation, int validBits, double period, int queueFamily, GpuClockCalibration calibration) {
            this.page = page; this.index = index; this.commands = commands; this.call = call;
            this.deviceGeneration = generation; this.validBits = validBits; this.period = period; this.queueFamily = queueFamily;
            this.calibration = calibration;
        }
    }
}
