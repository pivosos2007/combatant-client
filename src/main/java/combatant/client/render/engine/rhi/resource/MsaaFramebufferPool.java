/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.render.engine.msaa.MsaaFramebuffer;
import combatant.client.render.engine.rhi.upload.Blaze3dFrameFence;
import combatant.client.render.engine.rhi.upload.FrameFencedReuse;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Queue;

/**
 * Physical pool for multisampled transient render targets.
 *
 * <p>{@link FramebufferPool} owns single-sample {@code TextureTarget}s. Mojang's TextureTarget
 * cannot honestly represent Combatant's backend-created multisample color/S8 topology, so MSAA
 * stays a separate physical pool while sharing the same {@link TransientTargetDescriptor}
 * lifetime/compatibility contract.</p>
 */
public final class MsaaFramebufferPool implements AutoCloseable {
    private static final int MAX_IDLE_TARGETS = Math.max(
            2, Integer.getInteger("combatant.rhi.transientMsaaTargets", 16)
    );
    private static final long MAX_IDLE_BYTES = Math.max(
            16L * 1024L * 1024L,
            Long.getLong("combatant.rhi.transientMsaaBytes", 256L * 1024L * 1024L)
    );

    private final ResourceLeakTracker leakTracker;
    private final FrameResourceRetirementQueue retirement;
    private final Map<String, FrameTransient> frameLive = new HashMap<>();
    private final FrameFencedReuse<FrameTransient> awaitingReuse = new FrameFencedReuse<>();
    private final Map<String, Queue<MsaaFramebuffer>> available = new HashMap<>();
    private final ArrayDeque<MsaaFramebuffer> lru = new ArrayDeque<>();
    private final Map<MsaaFramebuffer, String> availableKeys = new IdentityHashMap<>();
    private final FramebufferMemoryLedger<MsaaFramebuffer> memory = new FramebufferMemoryLedger<>();

    private long acquires;
    private long reuses;
    private long releases;
    private long creates;
    private long evictions;
    private int peakFrameLive;
    private long idleBytes;

    MsaaFramebufferPool(ResourceLeakTracker leakTracker, FrameResourceRetirementQueue retirement) {
        this.leakTracker = leakTracker;
        this.retirement = retirement;
    }

    public MsaaFramebuffer acquireFrameTransient(TransientTargetDescriptor descriptor) {
        if (descriptor == null) throw new IllegalArgumentException("descriptor");
        if (descriptor.lifetime() != TransientTargetDescriptor.Lifetime.FRAME) {
            throw new IllegalArgumentException("MSAA pool currently requires FRAME lifetime: "
                    + descriptor.logicalName());
        }
        if (descriptor.samples() <= 1) {
            throw new IllegalArgumentException("MSAA pool requires samples > 1: "
                    + descriptor.logicalName() + " samples=" + descriptor.samples());
        }
        if (descriptor.colorFormat() != GpuFormat.RGBA8_UNORM
                && descriptor.colorFormat() != combatant.client.render.engine.hdr.SceneColor.FORMAT) {
            throw new IllegalArgumentException("Unsupported transient MSAA color format: "
                    + descriptor.colorFormat());
        }

        String logicalKey = descriptor.logicalKey();
        FrameTransient existing = frameLive.get(logicalKey);
        if (existing != null) {
            if (!existing.descriptor.compatibilityKey().equals(descriptor.compatibilityKey())) {
                throw new IllegalStateException("Transient MSAA descriptor changed while live: "
                        + logicalKey + " old=" + existing.descriptor.compatibilityKey()
                        + " new=" + descriptor.compatibilityKey());
            }
            return existing.target;
        }

        String compatibilityKey = descriptor.compatibilityKey();
        Queue<MsaaFramebuffer> compatible = available.computeIfAbsent(
                compatibilityKey, ignored -> new ArrayDeque<>()
        );
        MsaaFramebuffer target = compatible.poll();
        if (target == null) {
            target = new MsaaFramebuffer(
                    descriptor.logicalName(),
                    descriptor.width(),
                    descriptor.height(),
                    descriptor.depth(),
                    descriptor.samples(), descriptor.colorFormat()
            );
            memory.register(target, FramebufferMemoryLedger.estimateBytes(descriptor.width(), descriptor.height(),
                    target.getSamples(), descriptor.colorFormat(), descriptor.depth()));
            leakTracker.register(target);
            creates++;
        } else {
            lru.remove(target);
            availableKeys.remove(target);
            memory.activate(target);
            idleBytes = Math.max(0L, idleBytes - memory.bytes(target));
            reuses++;
        }

        frameLive.put(logicalKey, new FrameTransient(descriptor, target));
        acquires++;
        peakFrameLive = Math.max(peakFrameLive, frameLive.size());
        return target;
    }

    public void beginFrame() {
        // Recover if an exceptional presentation path skipped the previous frame tail.
        deferFrameTransients();
        reclaimFrameTransients();
        acquires = 0L;
        reuses = 0L;
        releases = 0L;
        peakFrameLive = frameLive.size();
    }

    boolean hasUnsealedFrameTargets() {
        return !frameLive.isEmpty() || awaitingReuse.hasPending();
    }

    private void deferFrameTransients() {
        if (frameLive.isEmpty()) return;
        for (FrameTransient allocation : frameLive.values()) {
            awaitingReuse.defer(allocation);
            memory.pin(allocation.target);
            releases++;
        }
        frameLive.clear();
    }

    void sealFrameTargets(Blaze3dFrameFence fence) {
        deferFrameTransients();
        awaitingReuse.seal(fence);
    }

    void reclaimFrameTransients() {
        awaitingReuse.reclaim(this::makeAvailable);
        trimIdle();
    }

    private void makeAvailable(FrameTransient allocation) {
        String key = allocation.descriptor.compatibilityKey();
        available.computeIfAbsent(key, ignored -> new ArrayDeque<>()).add(allocation.target);
        lru.addLast(allocation.target);
        availableKeys.put(allocation.target, key);
        memory.reclaim(allocation.target);
        idleBytes += memory.bytes(allocation.target);
    }

    private void trimIdle() {
        while (lru.size() > MAX_IDLE_TARGETS || idleBytes > MAX_IDLE_BYTES) {
            MsaaFramebuffer target = lru.pollFirst();
            if (target == null) break;
            String key = availableKeys.remove(target);
            Queue<MsaaFramebuffer> queue = key != null ? available.get(key) : null;
            if (queue != null) {
                queue.remove(target);
                if (queue.isEmpty()) available.remove(key);
            }
            long allocationBytes = memory.bytes(target);
            idleBytes = Math.max(0L, idleBytes - allocationBytes);
            retireTarget(target);
            evictions++;
        }
    }

    public void invalidate() {
        closeTargets();
    }

    private void closeTargets() {
        for (FrameTransient allocation : frameLive.values()) {
            retireTarget(allocation.target);
        }
        frameLive.clear();
        awaitingReuse.discard(allocation -> retireTarget(allocation.target));
        for (Queue<MsaaFramebuffer> queue : available.values()) {
            while (!queue.isEmpty()) {
                MsaaFramebuffer target = queue.poll();
                retireTarget(target);
            }
        }
        available.clear();
        lru.clear();
        availableKeys.clear();
        idleBytes = 0L;
    }

    private void retireTarget(MsaaFramebuffer target) {
        memory.retire(target);
        retirement.retire(() -> {
            try {
                target.destroyBuffers();
            } finally {
                memory.closed(target);
                leakTracker.release(target);
            }
        });
    }

    FramebufferMemorySnapshot memorySnapshot() {
        return memory.snapshot();
    }

    public int activeFrameTransientCount() {
        return frameLive.size();
    }

    public int pooledCount() {
        int total = frameLive.size() + awaitingReuse.size();
        for (Queue<MsaaFramebuffer> queue : available.values()) total += queue.size();
        return total;
    }

    public long acquires() {
        return acquires;
    }

    public long reuses() {
        return reuses;
    }

    public long releases() {
        return releases;
    }

    public long creates() {
        return creates;
    }

    public long evictions() {
        return evictions;
    }

    public int peakFrameLive() {
        return peakFrameLive;
    }

    public long idleBytes() {
        return idleBytes;
    }

    @Override
    public void close() {
        closeTargets();
    }

    private record FrameTransient(TransientTargetDescriptor descriptor, MsaaFramebuffer target) {
    }
}
