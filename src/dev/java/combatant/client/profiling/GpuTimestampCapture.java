/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.profiling;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.GpuQueryPool;
import com.mojang.renderpearl.backend.api.GpuDeviceBackend;
import combatant.client.mixininterface.IGlBackendInfo;
import com.mojang.renderpearl.backend.opengl.GlQueryPool;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanQueryPool;
import combatant.client.mixininterface.IVulkanBackendInfo;
import combatant.client.mixins.accessors.FrontendGpuDeviceAccessor;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.KHRSynchronization2;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkQueueFamilyProperties;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.OptionalLong;

final class GpuTimestampCapture implements AutoCloseable {
    private static final int PAIRS_PER_PAGE = 1024;
    private static final int MAX_PAGES = 8;
    private static final int GL_POLL_PAIRS_PER_PUMP = 2048;
    private static final long VK_CALIBRATION_INTERVAL_NANOS = 1_000_000_000L;
    private final ArrayList<Page> pages = new ArrayList<>();
    private final ArrayDeque<Page> freeGlPages = new ArrayDeque<>();
    private GpuDeviceBackend backend;
    private Thread owner;
    private GLCapabilities capabilities;
    private long deviceGeneration;
    private int validBits, queueFamily = -1;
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
            queueFamily = vk.graphicsQueue().queueFamilyIndex();
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var physical = access.combatant$physicalDevice().vkPhysicalDevice();
                var count = stack.mallocInt(1);
                VK12.vkGetPhysicalDeviceQueueFamilyProperties(physical, count, null);
                var properties = VkQueueFamilyProperties.calloc(count.get(0), stack);
                VK12.vkGetPhysicalDeviceQueueFamilyProperties(physical, count, properties);
                if (queueFamily < 0 || queueFamily >= count.get(0)) return false;
                validBits = properties.get(queueFamily).timestampValidBits();
            }
            period = vk.getDeviceInfo().timestampPeriod();
        }
        if (validBits < 1 || validBits > 64 || !Double.isFinite(period) || period <= 0) return false;
        backend = current;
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
        if (vulkan && (!knownGraphics || !(commandBuffer instanceof VkCommandBuffer))) {
            unsupported++;
            return new Start(null, "unknown Vulkan queue");
        }
        try {
            if (!prepare(vulkan)) { unsupported++; return new Start(null, "backend or owner unavailable"); }
            VkCommandBuffer commands = vulkan ? (VkCommandBuffer) commandBuffer : null;
            if (vulkan && commands.getDevice() != ((VulkanDevice) backend).vkDevice()) {
                unsupported++;
                return new Start(null, "foreign Vulkan device");
            }
            Page page = pages.isEmpty() ? null : pages.getLast();
            if (page == null || page.sealed || page.used == PAIRS_PER_PAGE) {
                if (page != null) page.sealed = true;
                page = vulkan ? null : freeGlPages.pollFirst();
                if (page != null) glPagesReused++;
                else {
                    if (pages.size() + freeGlPages.size() >= MAX_PAGES) {
                        saturated++; return new Start(null, "query capacity");
                    }
                    long createStart = System.nanoTime();
                    GpuQueryPool pool = vulkan ? new VkPool((VulkanDevice) backend) : new GlPool();
                    poolCreationNanos += System.nanoTime() - createStart;
                    pagesCreated++;
                    page = new Page(pool);
                }
                pages.add(page);
            }
            int index = page.used++ * 2;
            Ticket ticket = new Ticket(page, index, commands, call, deviceGeneration, validBits, period, queueFamily, calibration);
            timestamp(ticket, index);
            page.open++;
            if (tracy != null) ticket.tracy = tracy.begin(call);
            call.tracyGpuZoneIssued = ticket.tracy != null;
            return new Start(ticket, "issued");
        } catch (RuntimeException | LinkageError failure) {
            errors++;
            disabled = true;
            return new Start(null, "timestamp failure: " + failure.getClass().getSimpleName());
        }
    }

    private static void timestamp(Ticket ticket, int index) {
        if (ticket.page.pool instanceof VkPool vk) {
            KHRSynchronization2.vkCmdWriteTimestamp2KHR(ticket.commands,
                    KHRSynchronization2.VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT_KHR, vk.handle(), index);
        } else ((GlPool) ticket.page.pool).write(index);
    }

    synchronized boolean end(Ticket ticket, boolean exceptional, long endNanos) {
        if (ticket == null || ticket.finished) return false;
        ticket.finished = true;
        if (closed || ticket.deviceGeneration != deviceGeneration) return false;
        ticket.page.open--;
        try {
            if (!sameOwner()) { unresolved++; ticket.page.reusable = false; return false; }
            timestamp(ticket, ticket.index + 1);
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
        for (Page page : pages) page.sealed = true;
        try {
            if (backend instanceof VulkanDevice vk && vk.vkDevice().getCapabilities().VK_EXT_calibrated_timestamps
                    && (!calibrationAttempted || started - lastCalibrationAttempt >= VK_CALIBRATION_INTERVAL_NANOS)) {
                sampleCalibration();
            }
            for (Iterator<Page> iterator = pages.iterator(); iterator.hasNext();) {
                Page page = iterator.next();
                if (!page.pending.isEmpty()) {
                    if (page.pool instanceof VkPool) {
                        int first = page.pending.getFirst().index;
                        int last = page.pending.getLast().index + 2;
                        OptionalLong[] values = page.pool.getValues(first, last - first);
                        for (Iterator<Ticket> work = page.pending.iterator(); work.hasNext();) {
                            Ticket ticket = work.next();
                            OptionalLong begin = values[ticket.index - first];
                            OptionalLong end = values[ticket.index + 1 - first];
                            if (begin.isEmpty() || end.isEmpty()) continue;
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
                    if (page.pool instanceof GlPool && page.reusable) {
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
            if (current) {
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
        backend = null; owner = null; capabilities = null; queueFamily = -1; deviceGeneration++;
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
                + (tracy == null ? "Tracy GPU " + tracyStatus : tracy.statistics());
    }

    private static final class GlPool extends GlQueryPool {
        GlPool() { super(PAIRS_PER_PAGE * 2); }
        void write(int index) { writeTimestamp(index); }
    }

    private static final class VkPool extends VulkanQueryPool {
        VkPool(VulkanDevice device) { super(device, PAIRS_PER_PAGE * 2); }
        long handle() { return vkQueryPool(); }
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
