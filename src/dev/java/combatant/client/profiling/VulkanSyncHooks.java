/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.profiling;

import combatant.profiling.agent.TraceBridge;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanQueue;
import org.lwjgl.PointerBuffer;
import jdk.jfr.Category;
import jdk.jfr.Event;
import jdk.jfr.Name;
import jdk.jfr.StackTrace;
import org.lwjgl.vulkan.*;

import java.nio.LongBuffer;
import java.util.HashMap;
import java.util.Map;

/** Observes native structures while their owning callsite's MemoryStack is still alive. */
public final class VulkanSyncHooks {
    private static final int MAX_LIVE = 16_384, MAX_DEVICES = 32, MAX_QUEUES = 256, MAX_BATCH_ITEMS = 8192;
    private static final long MAX_EVENTS = 200_000;
    private static final int SUCCESS = 0, SUBOPTIMAL = 1000001003;
    private static final Map<Long, Long> devices = new HashMap<>();
    private static final Map<Key, QueueInfo> queues = new HashMap<>();
    private static final Map<Key, Life> lives = new HashMap<>();
    private static long identity, capture, batch, sequence, dropped, errors, inFlight;
    private static long lifetimeErrors, nativeInFlight;
    private record Key(long device, long handle) {}
    private static final int GRAPHICS = 1, COMPUTE = 2, TRANSFER = 4, PRESENT = 8;
    private static final class QueueInfo {
        final int family, index;
        int roles;
        QueueInfo(int family, int index) { this.family = family; this.index = index; }
    }
    private static final class Life {
        final long id, created, initial;
        final String type;
        long highWater, baseline, baselineCapture;
        boolean trusted;
        Life(long id, long created, String type, long initial) {
            this.id = id; this.created = created; this.type = type; this.initial = initial;
            highWater = initial; trusted = !type.equals("UNKNOWN");
        }
        void baseline(long c) {
            if (c != 0 && baselineCapture != c) { baselineCapture = c; baseline = highWater; }
        }
    }
    private record Call(long capture, long id, long device, long queue, int family, long submission,
                        long begin, long end, int result, long fence) {}
    private VulkanSyncHooks() {}

    static synchronized void startCapture(long id) {
        capture = id; batch = sequence = dropped = errors = inFlight = 0;
        if (nativeInFlight != 0) dropped++;
    }

    static synchronized void finishCapture(long id) {
        if (capture != id) return;
        var e = new SyncSummary();
        e.captureId = id; e.emitted = sequence; e.dropped = dropped; e.errors = errors;
        e.inFlight = inFlight; e.lifetimeErrors = lifetimeErrors;
        e.commit(); capture = 0;
    }

    public static synchronized long begin() {
        long id = TraceBridge.gpuSyncCapture();
        nativeInFlight++;
        if (id == 0 || id != capture) return 0;
        if (nativeInFlight > inFlight + 1) dropped++;
        inFlight++;
        return id;
    }

    private static long endCapture(long id) {
        nativeInFlight--;
        if (id != 0 && id == capture) { inFlight--; return id; }
        if (capture != 0 && TraceBridge.gpuSyncCapture() == capture) dropped++;
        return 0;
    }

    private static long device(VkDevice device) {
        long address = device.address();
        Long id = devices.get(address);
        if (id != null) return id;
        if (devices.size() >= MAX_DEVICES) { lifetimeErrors++; return 0; }
        long next = ++identity;
        devices.put(address, next);
        return next;
    }

    public static synchronized void unsupported() { failed(); }

    private static void failed() {
        lifetimeErrors++;
        if (capture != 0) errors++;
        for (Life life : lives.values()) life.trusted = false;
    }

    public static synchronized void queueRetrieved(VkDevice dev, int family, int index, PointerBuffer handles) {
        try {
            long device = device(dev), handle = handles.get(handles.position());
            if (device == 0 || handle == 0) { failed(); return; }
            Key key = new Key(device, handle);
            QueueInfo previous = queues.get(key);
            if (previous != null) {
                if (previous.family != family || previous.index != index) failed();
                return;
            }
            if (queues.size() >= MAX_QUEUES) { failed(); return; }
            queues.put(key, new QueueInfo(family, index));
        } catch (RuntimeException | LinkageError failure) { failed(); }
    }

    public static synchronized void registeredDevice(VulkanDevice dev) {
        try {
            long id = device(dev.vkDevice());
            role(id, dev.graphicsQueue(), GRAPHICS);
            role(id, dev.computeQueue(), COMPUTE);
            role(id, dev.transferQueue(), TRANSFER);
        } catch (RuntimeException | LinkageError failure) { failed(); }
    }

    private static void role(long device, VulkanQueue queue, int role) {
        if (queue == null || device == 0) return;
        Key key = new Key(device, queue.vkQueue().address());
        QueueInfo info = queues.get(key);
        if (info == null) {
            if (queues.size() >= MAX_QUEUES) { failed(); return; }
            info = new QueueInfo(queue.queueFamilyIndex(), -1);
            queues.put(key, info);
        }
        if (info.family != queue.queueFamilyIndex()) { failed(); return; }
        info.roles |= role;
    }

    public static synchronized void created(VkDevice dev, VkSemaphoreCreateInfo info, LongBuffer resultHandle, int result) {
        if (result != SUCCESS) return;
        try {
            long device = device(dev), handle = resultHandle.get(resultHandle.position());
            if (device == 0 || handle == 0 || lives.size() >= MAX_LIVE) { failed(); return; }
            String type = "BINARY";
            long initial = 0;
            if (info.pNext() != 0) {
                var base = VkBaseInStructure.create(info.pNext());
                type = "UNKNOWN";
                if (base.sType() == VK12.VK_STRUCTURE_TYPE_SEMAPHORE_TYPE_CREATE_INFO) {
                    var spec = VkSemaphoreTypeCreateInfo.create(info.pNext());
                    if (spec.pNext() == 0) {
                        if (spec.semaphoreType() == VK12.VK_SEMAPHORE_TYPE_TIMELINE) { type = "TIMELINE"; initial = spec.initialValue(); }
                        else if (spec.semaphoreType() == VK12.VK_SEMAPHORE_TYPE_BINARY) type = "BINARY";
                    }
                }
            }
            var life = new Life(++identity, System.nanoTime(), type, initial);
            if (lives.put(new Key(device, handle), life) != null) { life.trusted = false; failed(); }
            lifecycle("CREATE", device, handle, life);
        } catch (RuntimeException | LinkageError failure) { failed(); }
    }

    public static synchronized void destroyed(VkDevice dev, long handle) {
        try {
            Long device = devices.get(dev.address());
            if (device == null || handle == 0) return;
            Life life = lives.remove(new Key(device, handle));
            lifecycle("DESTROY", device, handle, life);
        } catch (RuntimeException | LinkageError failure) { failed(); }
    }

    public static synchronized void deviceDestroyed(VkDevice dev) {
        try {
            Long device = devices.remove(dev.address());
            if (device == null) return;
            queues.keySet().removeIf(key -> key.device == device);
            var it = lives.entrySet().iterator();
            while (it.hasNext()) {
                var entry = it.next();
                if (entry.getKey().device != device) continue;
                lifecycle("DESTROY_DEVICE", device, entry.getKey().handle, entry.getValue());
                it.remove();
            }
        } catch (RuntimeException | LinkageError failure) { failed(); }
    }

    private static void lifecycle(String operation, long device, long handle, Life life) {
        long id = TraceBridge.gpuSyncCapture();
        if (id == 0 || id != capture) return;
        long now = System.nanoTime();
        emit(new Call(id, ++batch, device, 0, -1, 0, now, now, SUCCESS, 0), -1, operation, handle, 0, 0, life, false);
    }

    public static void submitted(VkQueue queue, VkSubmitInfo2.Buffer infos, long fence, int result,
                                 Object builder, int family, long id, long start) {
        long end = System.nanoTime();
        long device, queueAddress;
        try {
            synchronized (VulkanSyncHooks.class) {
                device = device(queue.getDevice());
                queueAddress = queue.address();
                QueueInfo info = queues.get(new Key(device, queueAddress));
                if (info != null) family = info.family;
            }
        } catch (RuntimeException | LinkageError failure) {
            synchronized (VulkanSyncHooks.class) { endCapture(id); failed(); }
            return;
        }
        long submission = id == 0 || builder == null ? 0
                : TraceBridge.gpuSubmitted(id, builder, device, queueAddress, family, result, end);
        synchronized (VulkanSyncHooks.class) {
            long c = endCapture(id);
            try {
                var call = new Call(c, c == 0 ? 0 : ++batch, device, queueAddress, family, submission, start, end, result, fence);
                VulkanRecordingQueries.submitted(queue, infos, family, result, device, c, call.id, end);
                if (infos == null) { emit(call, -1, "SUBMIT_EMPTY", 0, 0, 0, null, false); return; }
                int remaining = MAX_BATCH_ITEMS;
                for (int i = infos.position(); i < infos.limit(); i++) {
                    if (--remaining < 0) { failed(); return; }
                    int stage = i - infos.position();
                    VkSubmitInfo2 info = infos.get(i);
                    emit(call, stage, "SUBMIT_STAGE", 0, 0, 0, null, false);
                    var waits = info.pWaitSemaphoreInfos();
                    var signals = info.pSignalSemaphoreInfos();
                    var commands = info.pCommandBufferInfos();
                    if (waits != null && (c != 0 || result == -4)) for (int j = waits.position(); j < waits.limit(); j++) {
                        if (--remaining < 0) { failed(); return; }
                        var op = waits.get(j);
                        semaphore(call, stage, "QUEUE_WAIT", op.semaphore(), op.value(), op.stageMask(), false, false);
                    }
                    if (commands != null && c != 0) for (int j = commands.position(); j < commands.limit(); j++) {
                        if (--remaining < 0) { failed(); return; }
                        emit(call, stage, "COMMAND_BUFFER", 0, commands.get(j).commandBuffer(), 0, null, false);
                    }
                    if (signals != null) for (int j = signals.position(); j < signals.limit(); j++) {
                        if (--remaining < 0) { failed(); return; }
                        var op = signals.get(j);
                        semaphore(call, stage, "QUEUE_SIGNAL", op.semaphore(), op.value(), op.stageMask(), true, false);
                    }
                }
            } catch (RuntimeException | LinkageError failure) { failed(); }
        }
    }

    public static synchronized void acquired(VkDevice dev, long swapchain, long semaphore, long fence, java.nio.IntBuffer imageIndex,
                                            int result, long id, long start) {
        long c = endCapture(id);
        try {
            long device = device(dev);
            var call = new Call(c, c == 0 ? 0 : ++batch, device, 0, -1, 0, start, System.nanoTime(), result, fence);
            if (c != 0 && (result == SUCCESS || result == SUBOPTIMAL))
                emit(call, 0, "ACQUIRE_IMAGE", swapchain, imageIndex.get(imageIndex.position()), 0, null, false);
            semaphore(call, 0, "ACQUIRE_SIGNAL", semaphore, 0, 0, true, false);
        } catch (RuntimeException | LinkageError failure) { failed(); }
    }

    public static synchronized void presented(VkQueue queue, VkPresentInfoKHR info, int result, long id, long start) {
        long c = endCapture(id);
        try {
            long device = device(queue.getDevice());
            QueueInfo queueInfo = queues.get(new Key(device, queue.address()));
            if (queueInfo != null) queueInfo.roles |= PRESENT;
            var call = new Call(c, c == 0 ? 0 : ++batch, device, queue.address(), -1, 0, start, System.nanoTime(), result, 0);
            emit(call, 0, "PRESENT_STAGE", 0, 0, 0, null, false);
            if (c != 0) {
                int count = info.swapchainCount();
                if (count > MAX_BATCH_ITEMS) { failed(); return; }
                var swapchains = info.pSwapchains(); var images = info.pImageIndices();
                for (int i = 0; i < count; i++) emit(call, 0, "PRESENT_IMAGE", swapchains.get(swapchains.position()+i),
                        images.get(images.position()+i), 0, null, false);
            }
            var waits = info.pWaitSemaphores();
            if (waits != null && (c != 0 || (result != SUCCESS && result != SUBOPTIMAL))) for (int i = waits.position(); i < waits.limit(); i++) {
                if (i - waits.position() >= MAX_BATCH_ITEMS) { failed(); return; }
                semaphore(call, 0, "PRESENT_WAIT", waits.get(i), 0, 0, false, false);
            }
        } catch (RuntimeException | LinkageError failure) { failed(); }
    }

    public static synchronized void hostWait(VkDevice dev, VkSemaphoreWaitInfo info, int result, long id, long start) {
        long c = endCapture(id);
        if (c == 0) return;
        try {
            var call = new Call(c, ++batch, device(dev), 0, -1, 0, start, System.nanoTime(), result, 0);
            int count = info.semaphoreCount();
            if (count > MAX_BATCH_ITEMS) { failed(); return; }
            var handles = info.pSemaphores(); var values = info.pValues();
            boolean any = count > 1 && (info.flags() & VK12.VK_SEMAPHORE_WAIT_ANY_BIT) != 0;
            for (int i = 0; i < count; i++) semaphore(call, 0, "HOST_WAIT", handles.get(handles.position()+i), values.get(values.position()+i), 0, false, any);
        } catch (RuntimeException | LinkageError failure) { failed(); }
    }

    public static synchronized void hostSignal(VkDevice dev, VkSemaphoreSignalInfo info, int result, long id, long start) {
        long c = endCapture(id);
        try {
            var call = new Call(c, c == 0 ? 0 : ++batch, device(dev), 0, -1, 0, start, System.nanoTime(), result, 0);
            semaphore(call, 0, "HOST_SIGNAL", info.semaphore(), info.value(), 0, true, false);
        } catch (RuntimeException | LinkageError failure) { failed(); }
    }

    private static void semaphore(Call call, int stage, String op, long handle, long value, long mask, boolean signal, boolean any) {
        if (handle == 0) return;
        Life life = lives.get(new Key(call.device, handle));
        if (life != null) {
            life.baseline(call.capture);
            boolean success = call.result == SUCCESS || ((op.equals("ACQUIRE_SIGNAL") || op.equals("PRESENT_WAIT")) && call.result == SUBOPTIMAL);
            if (success && signal && life.type.equals("TIMELINE") && Long.compareUnsigned(value, life.highWater) > 0) life.highWater = value;
            // A failed present may still have enqueued its wait; do not reuse that payload as evidence.
            if (!success && (op.equals("PRESENT_WAIT") || call.result == -4)) life.trusted = false;
        }
        emit(call, stage, op, handle, value, mask, life, any);
    }

    private static void emit(Call call, int stage, String op, long handle, long value, long mask, Life life, boolean any) {
        if (call.capture == 0) return;
        if (sequence >= MAX_EVENTS) { dropped++; return; }
        var e = new SyncEvent();
        e.captureId = call.capture; e.sequence = ++sequence; e.batchId = call.id;
        e.deviceId = call.device; e.queueHandle = call.queue; e.queueFamily = call.family; e.submissionId = call.submission;
        QueueInfo queue = queues.get(new Key(call.device, call.queue));
        e.queueIndex = -1;
        if (queue != null) { e.queueFamily = queue.family; e.queueIndex = queue.index; e.queueRoles = queue.roles; }
        e.stage = stage; e.result = call.result; e.beginNanos = call.begin; e.endNanos = call.end; e.fence = call.fence;
        e.operation = op; e.handle = handle; e.value = value; e.stageMask = mask; e.waitAny = any;
        if (life != null) {
            life.baseline(call.capture);
            e.lifetimeId = life.id; e.createdNanos = life.created; e.initialValue = life.initial;
            e.priorSignalUpperBound = life.baseline; e.type = life.type; e.trusted = life.trusted;
        } else e.type = "UNKNOWN";
        e.commit();
    }

    @Name("combatant.VulkanSync") @Category({"Combatant", "GPU"}) @StackTrace(false)
    public static final class SyncEvent extends Event {
        public long captureId, sequence, batchId, deviceId, queueHandle, submissionId, beginNanos, endNanos, fence;
        public long handle, value, stageMask, lifetimeId, createdNanos, initialValue, priorSignalUpperBound;
        public int queueFamily, queueIndex, queueRoles, stage, result;
        public String operation, type;
        public boolean trusted, waitAny;
    }
    @Name("combatant.VulkanSyncSummary") @Category({"Combatant", "GPU"}) @StackTrace(false)
    public static final class SyncSummary extends Event {
        public long captureId, emitted, dropped, errors, inFlight, lifetimeErrors;
    }
}
