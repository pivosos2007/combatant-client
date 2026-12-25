/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.uniform;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.RenderSystem;
import combatant.client.util.logging.DebugLog;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Single owner of Combatant dynamic uniform allocation.
 * every *Uniforms class is only a std140 writer. This allocator owns one large dynamic uniform ring,
 * suballocates aligned slices, rotates once at frame boundary only if any uniform was written, and clears
 * all current slices centrally.
 */
public final class CombatantUniformAllocator implements AutoCloseable {
    private static final int GPU_BUFFER_USAGE_MAP_WRITE = 130;
    private static final boolean DEBUG_UNIFORMS = Boolean.getBoolean("combatant.render.debug.uniforms");
    private static final int DEFAULT_CAPACITY_BYTES = 1024 * 1024;
    static final int MAX_RING_CAPACITY_BYTES = 1 << 30;
    private static final boolean STRICT_UNIFORM_READS = Boolean.getBoolean("combatant.rhi.strictUniforms");

    private final Map<String, UniformStream> streams = new HashMap<>();
    private final List<MappableRingBuffer> oldRings = new ArrayList<>();
    private final UniformAllocatorStats stats = new UniformAllocatorStats();

    private MappableRingBuffer ring;
    private int capacityBytes;
    private int cursorBytes;
    private int alignment;
    private long frameId;
    private boolean usedThisFrame;
    private boolean ringUsedThisFrame;

    public CombatantUniformAllocator() {
    }

    static int alignUp(int value, int alignment) {
        if (value <= 0) {
            throw new IllegalArgumentException("value must be > 0: " + value);
        }
        if (alignment <= 0) {
            throw new IllegalArgumentException("alignment must be > 0: " + alignment);
        }
        long aligned = alignLong(value, alignment);
        if (aligned <= 0L || aligned > MAX_RING_CAPACITY_BYTES) {
            throw new IllegalStateException("Aligned size exceeds maximum ring capacity: value="
                    + value + ", alignment=" + alignment + ", aligned=" + aligned);
        }
        return (int) aligned;
    }

    private static long alignLong(long value, int alignment) {
        return ((value + alignment - 1L) / alignment) * alignment;
    }

    static int computeInitialCapacity(int alignedBlockSize, int expectedWritesPerFrame, int alignment) {
        if (alignedBlockSize <= 0) {
            throw new IllegalArgumentException("alignedBlockSize must be > 0: " + alignedBlockSize);
        }
        if (alignment <= 0) {
            throw new IllegalArgumentException("alignment must be > 0: " + alignment);
        }
        long writes = Math.max(1L, expectedWritesPerFrame);
        long requested;
        try {
            requested = Math.multiplyExact((long) alignedBlockSize, writes);
        } catch (ArithmeticException overflow) {
            throw new IllegalStateException("Uniform ring initial capacity overflowed: alignedBlockSize="
                    + alignedBlockSize + ", expectedWritesPerFrame=" + expectedWritesPerFrame, overflow);
        }
        long target = Math.max(DEFAULT_CAPACITY_BYTES, requested);
        long aligned = alignLong(target, alignment);
        return smallestPowerOfTwoBounded(aligned);
    }

    static int computeGrownCapacity(int currentCapacity, int cursorBytes, int blockSize, int alignment) {
        if (currentCapacity <= 0 || cursorBytes < 0 || blockSize <= 0 || alignment <= 0) {
            throw new IllegalArgumentException("Invalid ring growth parameters: currentCapacity=" + currentCapacity
                    + ", cursorBytes=" + cursorBytes + ", blockSize=" + blockSize + ", alignment=" + alignment);
        }
        long required = (long) cursorBytes + (long) blockSize;
        if (required <= 0L || required > MAX_RING_CAPACITY_BYTES) {
            throw new IllegalStateException("Uniform ring required capacity exceeds maximum: cursorBytes="
                    + cursorBytes + ", blockSize=" + blockSize);
        }
        long doubled = (long) currentCapacity * 2L;
        long target = Math.min(MAX_RING_CAPACITY_BYTES, Math.max(doubled, required));
        long aligned = alignLong(target, alignment);
        if (aligned > MAX_RING_CAPACITY_BYTES) {
            aligned = alignLong(required, alignment);
        }
        return smallestPowerOfTwoBounded(aligned);
    }

    private static int smallestPowerOfTwoBounded(long bytes) {
        if (bytes <= 0L || bytes > MAX_RING_CAPACITY_BYTES) {
            throw new IllegalStateException("Uniform ring capacity exceeds maximum ("
                    + MAX_RING_CAPACITY_BYTES + " bytes): requested=" + bytes);
        }
        return Mth.smallestEncompassingPowerOfTwo((int) bytes);
    }

    private static void validateWriteInputs(String name, int std140Size, UniformWriter writer) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Uniform name must be non-blank");
        }
        if (std140Size <= 0) {
            throw new IllegalArgumentException("std140Size must be > 0 for uniform '" + name + "': " + std140Size);
        }
        if (writer == null) {
            throw new IllegalArgumentException("writer must not be null for uniform '" + name + "'");
        }
    }

    public GpuBufferSlice write(String name, int std140Size, int expectedWritesPerFrame, UniformWriter writer) {
        validateWriteInputs(name, std140Size, writer);
        ensureRing(std140Size, expectedWritesPerFrame);

        int blockSize = aligned(std140Size);
        UniformStream stream = streams.get(name);
        if (stream == null) {
            stream = new UniformStream(name, blockSize);
            streams.put(name, stream);
        }
        if (stream.cachedBuffer != null) {
            stream.cachedBuffer.close();
            stream.cachedBuffer = null;
            stream.cachedSlice = null;
            stream.lastCachedWriteFrame = Long.MIN_VALUE;
        }
        if (stream.blockSize != blockSize) {
            stream.blockSize = blockSize;
        }

        ensureCapacityFor(blockSize);

        int offset = cursorBytes;
        GpuBuffer currentBuffer = blockingBuffer();
        GpuBufferSlice slice = currentBuffer.slice(offset, blockSize);
        validateUniformSlice(name, slice, blockSize);

        try (GpuBufferSlice.MappedView mappedView = slice.map(false, true)) {
            writer.write(mappedView.data());
        }

        cursorBytes += blockSize;
        usedThisFrame = true;
        ringUsedThisFrame = true;
        stream.usedThisFrame = true;
        stream.current = slice;

        stats.write(blockSize);
        stats.ringCursorBytes(cursorBytes);
        return slice;
    }


    /**
     * Writes a uniform into a dedicated persistent buffer no more often than once per {@code updateEveryFrames}.
     * <p>
     * This is separate from the per-frame dynamic ring. Reusing an old slice from the ring across
     * presented frames is unsafe because later frames can rotate/reuse the same backing buffer. Persistent cached
     * streams keep their own small UBO and can be bound every frame while only being mapped when the cadence says
     * to refresh the data.
     */
    public GpuBufferSlice writeCached(String name,
                                      int std140Size,
                                      int expectedWritesPerFrame,
                                      int updateEveryFrames,
                                      boolean force,
                                      UniformWriter writer) {
        validateWriteInputs(name, std140Size, writer);
        int interval = Math.max(1, updateEveryFrames);
        if (interval <= 1) {
            return write(name, std140Size, expectedWritesPerFrame, writer);
        }

        int blockSize = aligned(std140Size);
        UniformStream stream = streams.get(name);
        if (stream == null) {
            stream = new UniformStream(name, blockSize);
            streams.put(name, stream);
        }
        if (stream.blockSize != blockSize) {
            stream.blockSize = blockSize;
            stream.lastCachedWriteFrame = Long.MIN_VALUE;
            if (stream.cachedBuffer != null) {
                stream.cachedBuffer.close();
                stream.cachedBuffer = null;
                stream.cachedSlice = null;
            }
        }

        if (stream.cachedBuffer == null) {
            stream.cachedBuffer = RenderSystem.getDevice().createBuffer(
                    () -> name + " cached",
                    GPU_BUFFER_USAGE_MAP_WRITE,
                    blockSize
            );
            stream.cachedSlice = stream.cachedBuffer.slice(0, blockSize);
            validateUniformSlice(name, stream.cachedSlice, blockSize);
            stream.lastCachedWriteFrame = Long.MIN_VALUE;
        }

        boolean shouldWrite = force
                || stream.cachedSlice == null
                || stream.lastCachedWriteFrame == Long.MIN_VALUE
                || frameId - stream.lastCachedWriteFrame >= interval;

        if (shouldWrite) {
            try (GpuBufferSlice.MappedView mappedView = stream.cachedSlice.map(false, true)) {
                writer.write(mappedView.data());
            }
            stream.lastCachedWriteFrame = frameId;
            usedThisFrame = true;
            stats.write(blockSize);
        }

        stream.usedThisFrame = true;
        stream.current = stream.cachedSlice;
        return stream.current;
    }

    @Nullable
    public GpuBufferSlice current(String name) {
        UniformStream stream = streams.get(name);
        GpuBufferSlice slice = stream == null ? null : stream.current;
        if (slice == null) {
            stats.staleReadMiss();
            if (STRICT_UNIFORM_READS) {
                throw new IllegalStateException("Uniform '" + name + "' was read before being updated in the current frame");
            }
        }
        return slice;
    }

    public boolean hasCurrent(String name) {
        UniformStream stream = streams.get(name);
        return stream != null && stream.current != null;
    }

    public void invalidate(String name) {
        UniformStream stream = streams.get(name);
        if (stream != null) {
            stream.current = null;
            stream.usedThisFrame = false;
            stream.lastCachedWriteFrame = Long.MIN_VALUE;
        }
    }

    public void beginFrame(long frameId) {
        this.frameId = frameId;
        stats.beginFrame(frameId);
        stats.streamCount(streams.size());
        stats.ringCapacityBytes(capacityBytes);
    }

    public long frameId() {
        return frameId;
    }

    public void onFramePresented() {
        long active = 0L;
        for (UniformStream stream : streams.values()) {
            if (stream.usedThisFrame) active++;
            if (stream.cachedBuffer == null) {
                stream.current = null;
            }
            stream.usedThisFrame = false;
        }

        stats.activeStreams(active);
        stats.streamCount(streams.size());
        stats.ringCapacityBytes(capacityBytes);
        stats.ringCursorBytes(cursorBytes);

        if (ring != null && ringUsedThisFrame) {
            ring.rotate();
            stats.ringRotation();
        }

        cursorBytes = 0;
        usedThisFrame = false;
        ringUsedThisFrame = false;

        if (!oldRings.isEmpty()) {
            try {
                for (MappableRingBuffer oldRing : oldRings) {
                    if (oldRing == null) continue;
                    try {
                        oldRing.close();
                    } catch (RuntimeException t) {
                        DebugLog.warnOnChange(
                                "combatant.uniform.oldring.present.close.failed",
                                t.getClass().getSimpleName(),
                                "[CombatantRHI] failed to close retired uniform ring on present: {}: {}",
                                t.getClass().getSimpleName(),
                                t.getMessage()
                        );
                    }
                }
            } finally {
                oldRings.clear();
            }
        }
    }

    public UniformAllocatorStats stats() {
        return stats;
    }

    public UniformAllocatorStatsSnapshot statsSnapshot() {
        return stats.snapshot();
    }

    private void ensureRing(int std140Size, int expectedWritesPerFrame) {
        if (ring != null) return;
        int resolvedAlignment = resolveUniformOffsetAlignment();
        int alignedBlockSize = alignUp(std140Size, resolvedAlignment);
        int initialCapacity = computeInitialCapacity(alignedBlockSize, expectedWritesPerFrame, resolvedAlignment);
        if (DEBUG_UNIFORMS) {
            DebugLog.error("[CombatantRHI] uniform ring alignment=" + resolvedAlignment + " capacity=" + initialCapacity
                    + " backend=" + RenderSystem.getDevice().getDeviceInfo().backendName());
        }
        MappableRingBuffer nextRing = new MappableRingBuffer(
                () -> "Combatant - Unified Uniform Ring", GPU_BUFFER_USAGE_MAP_WRITE, initialCapacity);
        alignment = resolvedAlignment;
        capacityBytes = initialCapacity;
        ring = nextRing;
        stats.ringCapacityBytes(capacityBytes);
    }

    private void ensureCapacityFor(int blockSize) {
        if ((long) cursorBytes + blockSize <= capacityBytes) return;

        ensureAlignment();
        int newCapacity = computeGrownCapacity(capacityBytes, cursorBytes, blockSize, alignment);
        MappableRingBuffer nextRing = new MappableRingBuffer(
                () -> "Combatant - Unified Uniform Ring", GPU_BUFFER_USAGE_MAP_WRITE, newCapacity);
        oldRings.add(ring);
        capacityBytes = newCapacity;
        cursorBytes = 0;
        ring = nextRing;
        stats.ringGrow();
        stats.ringCapacityBytes(capacityBytes);
    }

    private GpuBuffer blockingBuffer() {
        stats.blockingBufferRequest();
        return ring.currentBuffer();
    }

    private int aligned(int size) {
        ensureAlignment();
        return alignUp(size, alignment);
    }

    private void ensureAlignment() {
        if (alignment <= 0) {
            alignment = resolveUniformOffsetAlignment();
        }
    }

    private static int resolveUniformOffsetAlignment() {
        int value = RenderSystem.getDevice()
                .getDeviceInfo()
                .limits()
                .minUniformOffsetAlignment();
        if (value <= 0) {
            throw new IllegalStateException("GPU reported invalid minUniformOffsetAlignment=" + value);
        }
        return value;
    }

    private void validateUniformSlice(String name, GpuBufferSlice slice, int blockSize) {
        if (slice == null) {
            throw new IllegalStateException("Uniform '" + name + "' produced null slice");
        }
        if (slice.offset() % alignment != 0L) {
            throw new IllegalStateException("Uniform '" + name + "' slice offset is not aligned: offset="
                    + slice.offset() + ", alignment=" + alignment + ", length=" + slice.length());
        }
        if (slice.length() != blockSize) {
            throw new IllegalStateException("Uniform '" + name + "' slice length mismatch: length="
                    + slice.length() + ", blockSize=" + blockSize);
        }
    }

    @Override
    public void close() {
        try {
            for (UniformStream stream : streams.values()) {
                if (stream.cachedBuffer != null) {
                    try {
                        stream.cachedBuffer.close();
                    } catch (RuntimeException t) {
                        DebugLog.warnOnChange(
                                "combatant.uniform.cached.close.failed",
                                stream.name + "|" + t.getClass().getSimpleName(),
                                "[CombatantRHI] failed to close cached uniform buffer '{}': {}: {}",
                                stream.name,
                                t.getClass().getSimpleName(),
                                t.getMessage()
                        );
                    } finally {
                        stream.cachedBuffer = null;
                        stream.cachedSlice = null;
                    }
                }
            }
            streams.clear();
            if (ring != null) {
                try {
                    ring.close();
                } catch (RuntimeException t) {
                    DebugLog.warnOnChange(
                            "combatant.uniform.ring.close.failed",
                            t.getClass().getSimpleName(),
                            "[CombatantRHI] failed to close uniform ring: {}: {}",
                            t.getClass().getSimpleName(),
                            t.getMessage()
                    );
                } finally {
                    ring = null;
                }
            }
            for (MappableRingBuffer oldRing : oldRings) {
                if (oldRing == null) continue;
                try {
                    oldRing.close();
                } catch (RuntimeException t) {
                    DebugLog.warnOnChange(
                            "combatant.uniform.oldring.close.failed",
                            t.getClass().getSimpleName(),
                            "[CombatantRHI] failed to close retired uniform ring: {}: {}",
                            t.getClass().getSimpleName(),
                            t.getMessage()
                    );
                }
            }
            oldRings.clear();
        } finally {
            cursorBytes = 0;
            capacityBytes = 0;
            alignment = 0;
            usedThisFrame = false;
            ringUsedThisFrame = false;
        }
    }

    public interface UniformWriter {
        void write(ByteBuffer buffer);
    }

    private static final class UniformStream {
        private final String name;
        private int blockSize;
        private boolean usedThisFrame;
        private GpuBufferSlice current;
        private GpuBuffer cachedBuffer;
        private GpuBufferSlice cachedSlice;
        private long lastCachedWriteFrame = Long.MIN_VALUE;

        private UniformStream(String name, int blockSize) {
            this.name = name;
            this.blockSize = blockSize;
        }
    }
}
