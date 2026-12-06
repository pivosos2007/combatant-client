/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.profiling;

import com.mojang.renderpearl.api.commands.GpuQueryPool;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.OptionalLong;

/** Owns timestamp pools until their primary one-time command-buffer recording is invalidated. */
public final class VulkanRecordingQueries {
    private static final int MAX_COMMAND_POOLS = 1024, MAX_BUFFERS = 32_768, MAX_QUERY_PAGES = 32;
    private static final HashMap<Key, Integer> commandPools = new HashMap<>();
    private static final HashMap<Key, Buffer> buffers = new HashMap<>();
    private static final ArrayDeque<FreePage> freePages = new ArrayDeque<>();
    private static int livePages;
    private static long reusedPages;
    private static long sequence, errors, saturated;
    private static boolean trusted = true;

    private record Key(long device, long handle) {}
    record Recording(long device, long buffer, long generation, int family) {}
    record Submission(long deviceId, long queue, int family, int stage, long captureId, long batchId, long returnedNanos) {}
    private record FreePage(VkDevice device, long handle, int size) {}
    private static final class Buffer {
        final long pool;
        final int family, level;
        final ArrayList<QueryPage> pages = new ArrayList<>();
        Recording recording;
        boolean recordingOpen, submitted, invalid;
        Submission submission;
        Buffer(long pool, int family, int level) { this.pool = pool; this.family = family; this.level = level; }
    }

    private VulkanRecordingQueries() {}

    private static Key key(VkDevice device, long handle) { return new Key(device.address(), handle); }
    private static Key key(VkCommandBuffer buffer) { return key(buffer.getDevice(), buffer.address()); }

    public static synchronized void poolCreated(VkDevice device, VkCommandPoolCreateInfo info, java.nio.LongBuffer handles, int result) {
        if (result != VK12.VK_SUCCESS) return;
        try {
            if ((info.flags() & VK12.VK_COMMAND_POOL_CREATE_PROTECTED_BIT) != 0) return;
            Key key = key(device, handles.get(handles.position()));
            if (commandPools.size() >= MAX_COMMAND_POOLS || commandPools.putIfAbsent(key, info.queueFamilyIndex()) != null) unsupported();
        } catch (RuntimeException | LinkageError failure) { unsupported(); }
    }

    public static synchronized void buffersAllocated(VkDevice device, VkCommandBufferAllocateInfo info, PointerBuffer handles, int result) {
        if (result != VK12.VK_SUCCESS) return;
        try {
            Integer family = commandPools.get(key(device, info.commandPool()));
            if (family == null) return;
            int count = info.commandBufferCount();
            if (count < 0 || count > handles.remaining() || count > MAX_BUFFERS - buffers.size()) { unsupported(); return; }
            for (int i = 0; i < count; i++) {
                Key key = key(device, handles.get(handles.position() + i));
                if (buffers.putIfAbsent(key, new Buffer(info.commandPool(), family, info.level())) != null) { unsupported(); return; }
            }
        } catch (RuntimeException | LinkageError failure) { unsupported(); }
    }

    public static synchronized void recordingBegan(VkCommandBuffer commands, VkCommandBufferBeginInfo info, int result) {
        if (result != VK12.VK_SUCCESS) return;
        try {
            Key key = key(commands);
            Buffer buffer = buffers.get(key);
            if (buffer == null) return;
            retire(buffer);
            int flags = info.flags();
            if (trusted && buffer.level == VK12.VK_COMMAND_BUFFER_LEVEL_PRIMARY
                    && (flags & VK12.VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT) != 0
                    && (flags & VK12.VK_COMMAND_BUFFER_USAGE_SIMULTANEOUS_USE_BIT) == 0) {
                buffer.recording = new Recording(key.device, key.handle, ++sequence, buffer.family);
                buffer.recordingOpen = true;
            }
        } catch (RuntimeException | LinkageError failure) { unsupported(); }
    }

    public static synchronized void recordingEnded(VkCommandBuffer commands, int result) {
        try {
            Buffer buffer = buffers.get(key(commands));
            if (buffer == null) return;
            buffer.recordingOpen = false;
            if (result != VK12.VK_SUCCESS) buffer.invalid = true;
        } catch (RuntimeException | LinkageError failure) { unsupported(); }
    }

    public static synchronized void recordingReset(VkCommandBuffer commands, int result) {
        if (result != VK12.VK_SUCCESS) return;
        try {
            Buffer buffer = buffers.get(key(commands));
            if (buffer != null) retire(buffer);
        } catch (RuntimeException | LinkageError failure) { unsupported(); }
    }

    public static synchronized void buffersFreed(VkDevice device, long pool, PointerBuffer handles) {
        try {
            for (int i = handles.position(); i < handles.limit(); i++) free(device, pool, handles.get(i));
        } catch (RuntimeException | LinkageError failure) { unsupported(); }
    }

    public static synchronized void bufferFreed(VkDevice device, long pool, VkCommandBuffer commands) {
        try { free(device, pool, commands.address()); }
        catch (RuntimeException | LinkageError failure) { unsupported(); }
    }

    private static void free(VkDevice device, long pool, long handle) {
        Key key = key(device, handle);
        Buffer buffer = buffers.get(key);
        if (buffer == null) return;
        if (buffer.pool != pool) { unsupported(); return; }
        buffers.remove(key);
        retire(buffer);
    }

    public static synchronized void poolReset(VkDevice device, long pool, int result) {
        if (result != VK12.VK_SUCCESS) return;
        try { retirePool(device.address(), pool, false); }
        catch (RuntimeException | LinkageError failure) { unsupported(); }
    }

    public static synchronized void poolDestroyed(VkDevice device, long pool) {
        try {
            retirePool(device.address(), pool, true);
            commandPools.remove(key(device, pool));
        } catch (RuntimeException | LinkageError failure) { unsupported(); }
    }

    private static void retirePool(long device, long pool, boolean remove) {
        var iterator = buffers.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            if (entry.getKey().device != device || entry.getValue().pool != pool) continue;
            retire(entry.getValue());
            if (remove) iterator.remove();
        }
    }

    public static synchronized void beforeDeviceDestroyed(VkDevice device) {
        try {
            // vkDestroyDevice requires the caller to have completed all device work.
            long address = device.address();
            var iterator = buffers.entrySet().iterator();
            while (iterator.hasNext()) {
                var entry = iterator.next();
                if (entry.getKey().device != address) continue;
                retire(entry.getValue());
                iterator.remove();
            }
            commandPools.keySet().removeIf(key -> key.device == address);
            var free = freePages.iterator();
            while (free.hasNext()) {
                FreePage page = free.next();
                if (page.device.address() != address) continue;
                destroy(page.device, page.handle);
                free.remove();
            }
        } catch (RuntimeException | LinkageError failure) { unsupported(); }
    }

    public static synchronized void unsupported() {
        errors++;
        trusted = false;
        for (Buffer buffer : buffers.values()) {
            buffer.invalid = true;
            for (QueryPage page : buffer.pages) page.invalid = true;
        }
    }

    static synchronized Recording recording(VkCommandBuffer commands) {
        if (!trusted) return null;
        Buffer buffer = buffers.get(key(commands));
        return buffer != null && buffer.recordingOpen && !buffer.invalid ? buffer.recording : null;
    }

    static synchronized QueryPage createPage(VkCommandBuffer commands, Recording recording, int count) {
        Buffer buffer = buffers.get(key(commands));
        if (!trusted || buffer == null || buffer.recording != recording || !buffer.recordingOpen || buffer.invalid) return null;
        VkDevice device = commands.getDevice();
        long handle = 0;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            for (var it = freePages.iterator(); it.hasNext();) {
                FreePage free = it.next();
                if (free.device.address() == device.address() && free.size == count) {
                    handle = free.handle;
                    it.remove();
                    reusedPages++;
                    break;
                }
            }
            if (handle == 0) {
                if (livePages >= MAX_QUERY_PAGES) { saturated++; return null; }
                var info = VkQueryPoolCreateInfo.calloc(stack).sType$Default()
                        .queryType(VK12.VK_QUERY_TYPE_TIMESTAMP).queryCount(count);
                var output = stack.callocLong(1);
                if (VK12.vkCreateQueryPool(device, info, null, output) != VK12.VK_SUCCESS) { errors++; return null; }
                handle = output.get(0);
                livePages++;
            }
            VK12.vkResetQueryPool(device, handle, 0, count);
            var page = new QueryPage(device, handle, recording, count);
            buffer.pages.add(page);
            return page;
        } catch (RuntimeException | LinkageError failure) {
            errors++;
            if (handle != 0) destroy(device, handle);
            return null;
        }
    }

    static synchronized void submitted(VkQueue queue, VkSubmitInfo2.Buffer infos, int family, int result, long deviceId, long captureId, long batchId, long returnNanos) {
        if (infos == null || result != VK12.VK_SUCCESS) return;
        try {
            for (int i = infos.position(); i < infos.limit(); i++) {
                var commands = infos.get(i).pCommandBufferInfos();
                if (commands == null) continue;
                for (int j = commands.position(); j < commands.limit(); j++) {
                    Buffer buffer = buffers.get(key(queue.getDevice(), commands.get(j).commandBuffer()));
                    if (buffer == null || buffer.recording == null) continue;
                    if (buffer.submitted || buffer.recordingOpen || family >= 0 && family != buffer.family) {
                        buffer.invalid = true;
                        for (QueryPage page : buffer.pages) page.invalid = true;
                        continue;
                    }
                    buffer.submitted = true;
                    buffer.submission = new Submission(deviceId, queue.address(), buffer.family, i - infos.position(), captureId, batchId, returnNanos);
                    for (QueryPage page : buffer.pages) {
                        page.submission = buffer.submission;
                        page.invalid |= buffer.invalid;
                    }
                }
            }
        } catch (RuntimeException | LinkageError failure) { unsupported(); }
    }

    private static void retire(Buffer buffer) {
        for (QueryPage page : buffer.pages) {
            if (page.retired) continue;
            try {
                if (page.readbackWanted && !buffer.invalid && !page.invalid && page.submission != null && page.written > 0) {
                    page.snapshot = page.readNative(0, page.written);
                }
            } catch (RuntimeException | LinkageError failure) { errors++; }
            finally {
                if (trusted && !buffer.invalid && !page.invalid) freePages.addLast(new FreePage(page.device, page.handle, page.size));
                else destroy(page.device, page.handle);
                page.retired = true;
            }
        }
        buffer.pages.clear();
        buffer.recording = null;
        buffer.recordingOpen = buffer.submitted = buffer.invalid = false;
        buffer.submission = null;
    }

    private static void destroy(VkDevice device, long handle) {
        try { VK12.vkDestroyQueryPool(device, handle, null); livePages--; }
        catch (RuntimeException | LinkageError failure) { errors++; }
    }

    static synchronized String statistics() {
        return "Vulkan recording pools=" + livePages + "/" + MAX_QUERY_PAGES + ", buffers=" + buffers.size()
                + ", cachedPools=" + freePages.size() + ", reusedPools=" + reusedPages + ", lifecycleTrusted=" + trusted + ", lifecycleErrors=" + errors + ", capacityDrops=" + saturated;
    }

    static final class QueryPage implements GpuQueryPool {
        private final VkDevice device;
        private final long handle;
        final Recording recording;
        private final int size;
        private int written;
        private boolean retired, invalid, readbackWanted = true;
        private Submission submission;
        private OptionalLong[] snapshot;

        private QueryPage(VkDevice device, long handle, Recording recording, int size) {
            this.device = device; this.handle = handle; this.recording = recording; this.size = size;
        }

        boolean write(VkCommandBuffer commands, int index) {
            synchronized (VulkanRecordingQueries.class) {
                Buffer buffer = buffers.get(key(commands));
                if (!trusted || retired || invalid || buffer == null || buffer.invalid || !buffer.recordingOpen
                        || buffer.recording != recording || index < 0 || index >= size) return false;
                KHRSynchronization2.vkCmdWriteTimestamp2KHR(commands,
                        KHRSynchronization2.VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT_KHR, handle, index);
                written = Math.max(written, index + 1);
                return true;
            }
        }

        Submission submission() { synchronized (VulkanRecordingQueries.class) { return submission; } }
        boolean retired() { synchronized (VulkanRecordingQueries.class) { return retired || invalid; } }
        @Override public int size() { return size; }
        @Override public OptionalLong getValue(int index) { return getValues(index, 1)[0]; }
        @Override public OptionalLong[] getValues(int first, int count) {
            synchronized (VulkanRecordingQueries.class) {
                if (first < 0 || count < 0 || first > size - count) throw new IndexOutOfBoundsException();
                OptionalLong[] result = empty(count);
                if (!readbackWanted || invalid || !trusted || submission == null) return result;
                if (retired) {
                    if (snapshot != null && first < snapshot.length)
                        System.arraycopy(snapshot, first, result, 0, Math.min(count, snapshot.length - first));
                    return result;
                }
                return readNative(first, count);
            }
        }

        private OptionalLong[] readNative(int first, int count) {
            OptionalLong[] values = empty(count);
            if (count == 0) return values;
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var output = stack.callocLong(count * 2);
                int result = VK12.vkGetQueryPoolResults(device, handle, first, count, output, 16L,
                        VK12.VK_QUERY_RESULT_64_BIT | VK12.VK_QUERY_RESULT_WITH_AVAILABILITY_BIT);
                if (result != VK12.VK_SUCCESS && result != VK12.VK_NOT_READY) { errors++; invalid = true; return values; }
                for (int i = 0; i < count; i++) if (output.get(i * 2 + 1) != 0) values[i] = OptionalLong.of(output.get(i * 2));
            }
            return values;
        }

        private static OptionalLong[] empty(int count) {
            OptionalLong[] values = new OptionalLong[count];
            Arrays.fill(values, OptionalLong.empty());
            return values;
        }

        @Override public void close() {
            synchronized (VulkanRecordingQueries.class) {
                readbackWanted = false;
                snapshot = null;
            }
        }
    }
}
