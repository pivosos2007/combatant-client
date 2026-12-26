/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend.vulkan;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import combatant.client.mixininterface.IVulkanBackendInfo;
import combatant.client.render.engine.rhi.shader.PersistentShaderCache;
import combatant.client.util.logging.DebugLog;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.lwjgl.vulkan.VkPipelineCacheCreateInfo;

import java.nio.ByteBuffer;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static org.lwjgl.vulkan.VK10.*;

/**
 * One persistent Vulkan {@code VkPipelineCache} per Mojang device, keyed by the physical-device
 * pipeline-cache UUID and driver/API identity. Loaded data is checksum-validated by
 * {@link PersistentShaderCache}; Vulkan-created cache data is saved after prewarm and on close.
 */
public final class VulkanShaderCache {
    public static final String NAMESPACE = "vulkan-pipeline";
    private static final long MAX_CACHE_BYTES = 128L * 1024 * 1024;
    private static final Map<VulkanDevice, Entry> CACHES = new IdentityHashMap<>();
    private static final Object MAP_LOCK = new Object();

    private VulkanShaderCache() {
    }

    private static final class Entry {
        private final VulkanDevice device;
        private final String key;
        private final boolean persistent;
        private final Object lock = new Object();
        private final long handle;
        private byte[] lastSaved;
        private boolean destroyed;

        private Entry(VulkanDevice device, String key, boolean persistent, long handle) {
            this.device = device;
            this.key = key;
            this.persistent = persistent;
            this.handle = handle;
        }
    }

    public static String deviceFingerprint(VkPhysicalDeviceProperties properties) {
        if (properties == null) return "";
        byte[] uuid = new byte[16];
        for (int i = 0; i < uuid.length; i++) uuid[i] = properties.pipelineCacheUUID(i);
        return new PersistentShaderCache.KeyBuilder()
                .add("schema", "vulkan-device-v1")
                .addInt("api", properties.apiVersion())
                .addInt("driver", properties.driverVersion())
                .addInt("vendor", properties.vendorID())
                .addInt("device", properties.deviceID())
                .addBytes("uuid", uuid)
                .add("name", properties.deviceNameString())
                .build();
    }

    /** Returns the device cache handle, creating and loading it lazily; 0 means no cache. */
    public static long pipelineCache(VulkanDevice device) {
        if (device == null) return 0L;
        synchronized (MAP_LOCK) {
            Entry entry = CACHES.get(device);
            if (entry != null) return entry.destroyed ? 0L : entry.handle;
            entry = createEntry(device);
            CACHES.put(device, entry);
            return entry.handle;
        }
    }

    /** Monitor guarding the shared pipeline-cache handle, as required by Vulkan external sync. */
    public static Object lock(VulkanDevice device) {
        if (device == null) return VulkanShaderCache.class;
        synchronized (MAP_LOCK) {
            Entry entry = CACHES.get(device);
            return entry == null ? VulkanShaderCache.class : entry.lock;
        }
    }

    private static Entry createEntry(VulkanDevice device) {
        String key = "";
        if (device instanceof IVulkanBackendInfo info) {
            try {
                key = info.combatant$shaderCacheKey();
            } catch (RuntimeException | LinkageError ignored) {
            }
        }
        boolean persistent = key != null && !key.isBlank();
        String resolvedKey = persistent ? key : "volatile-" + Integer.toHexString(System.identityHashCode(device));
        byte[] initial = persistent ? PersistentShaderCache.read(NAMESPACE, resolvedKey) : null;
        long handle = createNative(device.vkDevice(), initial);
        if (handle == 0L && initial != null) {
            PersistentShaderCache.delete(NAMESPACE, resolvedKey);
            handle = createNative(device.vkDevice(), null);
        }
        if (handle == 0L) {
            DebugLog.warnOnce("shader-cache.vulkan.create",
                    "[ShaderCache] Vulkan pipeline cache unavailable for device");
        } else if (initial != null) {
            DebugLog.info("[ShaderCache] Loaded Vulkan pipeline cache ({} bytes) for {}", initial.length,
                    device.getClass().getSimpleName());
        }
        return new Entry(device, resolvedKey, persistent, handle);
    }

    public static long createNative(VkDevice device, byte[] initial) {
        if (device == null || device.address() == 0L) return 0L;
        ByteBuffer initialData = null;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkPipelineCacheCreateInfo info = VkPipelineCacheCreateInfo.calloc(stack).sType$Default();
            if (initial != null && initial.length > 0 && initial.length <= MAX_CACHE_BYTES) {
                initialData = MemoryUtil.memAlloc(initial.length);
                initialData.put(initial).flip();
                info.pInitialData(initialData);
            }
            LongBuffer out = stack.mallocLong(1);
            int result = vkCreatePipelineCache(device, info, null, out);
            if (result != VK_SUCCESS) return 0L;
            return out.get(0);
        } catch (RuntimeException | LinkageError failure) {
            return 0L;
        } finally {
            if (initialData != null) MemoryUtil.memFree(initialData);
        }
    }

    /** Saves all live persistent caches without destroying them; safe to call after prewarm. */
    public static void flushAll() {
        List<Entry> entries;
        synchronized (MAP_LOCK) {
            entries = new ArrayList<>(CACHES.values());
        }
        for (Entry entry : entries) {
            if (!entry.destroyed) save(entry);
        }
        var stats = PersistentShaderCache.stats();
        if (stats.accesses() > 0 || stats.writes() > 0) {
            DebugLog.renderThread("[ShaderCache] hits={} misses={} writes={} rejects={} read={} KiB written={} KiB",
                    stats.hits(), stats.misses(), stats.writes(), stats.rejects(),
                    stats.bytesRead() / 1024L, stats.bytesWritten() / 1024L);
        }
    }

    private static void save(Entry entry) {
        if (!entry.persistent || entry.handle == 0L || entry.device == null) return;
        VkDevice device = entry.device.vkDevice();
        if (device == null || device.address() == 0L) return;
        synchronized (entry.lock) {
            if (entry.destroyed) return;
            try (MemoryStack stack = MemoryStack.stackPush()) {
                PointerBuffer size = stack.mallocPointer(1);
                int result = vkGetPipelineCacheData(device, entry.handle, size, null);
                if (result != VK_SUCCESS) return;
                long length = size.get(0);
                if (length <= 0L || length > MAX_CACHE_BYTES) return;
                ByteBuffer data = MemoryUtil.memAlloc((int) length);
                try {
                    size.put(0, length);
                    result = vkGetPipelineCacheData(device, entry.handle, size, data);
                    if (result != VK_SUCCESS) return;
                    int actual = (int) Math.min(size.get(0), length);
                    if (actual <= 0) return;
                    byte[] bytes = new byte[actual];
                    data.limit(actual);
                    data.get(bytes);
                    if (entry.lastSaved != null && java.util.Arrays.equals(entry.lastSaved, bytes)) return;
                    if (PersistentShaderCache.write(NAMESPACE, entry.key, bytes, MAX_CACHE_BYTES)) {
                        entry.lastSaved = bytes;
                    }
                } finally {
                    MemoryUtil.memFree(data);
                }
            } catch (RuntimeException | LinkageError failure) {
                DebugLog.warnOnce("shader-cache.vulkan.save",
                        "[ShaderCache] Could not persist Vulkan pipeline cache: %s", failure.getMessage());
            }
        }
    }

    /** Flushes and destroys the device's cache; must run before vkDestroyDevice. */
    public static void close(VulkanDevice device) {
        if (device == null) return;
        Entry entry;
        synchronized (MAP_LOCK) {
            entry = CACHES.remove(device);
        }
        if (entry == null) return;
        save(entry);
        synchronized (entry.lock) {
            if (entry.destroyed) return;
            entry.destroyed = true;
            if (entry.handle != 0L && entry.device.vkDevice() != null) {
                try {
                    vkDestroyPipelineCache(entry.device.vkDevice(), entry.handle, null);
                } catch (RuntimeException | LinkageError ignored) {
                }
            }
        }
    }
}
