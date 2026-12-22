/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.render.engine.rhi.msaa.MsaaTarget;
import combatant.client.render.engine.rhi.msaa.MsaaTargetFactory;
import combatant.client.render.engine.rhi.upload.Blaze3dFrameFence;
import combatant.client.render.engine.rhi.upload.FrameFencedReuse;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Queue;

/**
 * Owns multisampled frame-scoped targets separately from the single-sample {@link FramebufferPool}.
 *
 * <p>The pool owns frame binding, reuse keys, fence-gated reuse and retirement accounting;
 * {@link MsaaTargetFactory} supplies concrete allocations at the backend boundary.
 *
 * <p>Access is confined to the render thread. Logical bindings last until frame sealing,
 * the next frame begin or invalidation. Physical targets are reused only after their
 * submission fence completes and are retired through the owning backend. Callers borrow
 * the targets and must not resize or destroy them, retain their attachments beyond the
 * logical frame, or record additional uses after invalidation.
 * Compatibility is keyed by requested format, depth, pixel extent and sample count, not the
 * actual sample count reported by the allocated framebuffer. Reuse can cross logical owners.
 * The actual count controls pipeline/attachment compatibility and payload accounting.
 *
 * <p>Idle limits apply only to completed, reusable allocations; live, fence-pinned and
 * retired targets may make total attachment payload exceed both limits. No resolve target
 * or resolved contents are provided by this pool.
 */
public final class MsaaFramebufferPool<T extends MsaaTarget> implements AutoCloseable {
    /**
     * Maximum count of completed reusable targets retained after idle trimming.
     */
    private static final int MAX_IDLE_TARGETS = Math.max(
            2, Integer.getInteger("combatant.rhi.transientMsaaTargets", 16)
    );
    /**
     * Estimated payload budget in bytes for reusable targets, not a bound on total allocations.
     */
    private static final long MAX_IDLE_BYTES = Math.max(
            16L * 1024L * 1024L,
            Long.getLong("combatant.rhi.transientMsaaBytes", 256L * 1024L * 1024L)
    );

    private final ResourceLeakTracker leakTracker;
    private final FrameResourceRetirementQueue retirement;
    private final MsaaTargetFactory<T> targetFactory;
    private final Map<String, FrameTransient<T>> frameLive = new HashMap<>();
    private final FrameFencedReuse<FrameTransient<T>> awaitingReuse = new FrameFencedReuse<>();
    private final Map<String, Queue<T>> available = new HashMap<>();
    private final ArrayDeque<T> lru = new ArrayDeque<>();
    private final Map<T, String> availableKeys = new IdentityHashMap<>();
    private final FramebufferMemoryLedger<T> memory = new FramebufferMemoryLedger<>();

    private long acquires;
    private long reuses;
    private long releases;
    private long creates;
    private long evictions;
    private int peakFrameLive;
    private long idleBytes;

    MsaaFramebufferPool(ResourceLeakTracker leakTracker, FrameResourceRetirementQueue retirement,
                        MsaaTargetFactory<T> targetFactory) {
        this.leakTracker = leakTracker;
        this.retirement = retirement;
        this.targetFactory = java.util.Objects.requireNonNull(targetFactory, "targetFactory");
    }

    /**
     * Acquires the multisampled target for a logical allocation in the current frame.
     * Existing compatible logical bindings are returned unchanged; otherwise a completed target
     * is reused or a new target is created. The pool does not clear attachment contents.
     * Logical identity is the descriptor's unescaped owner/name key; callers must avoid
     * key collisions. The accepted formats are RGBA8_UNORM and the scene HDR format;
     * descriptor admission alone does not establish backend support.
     *
     * @param descriptor FRAME requirements with a requested sample count greater than one
     * @return borrowed target, valid until frame sealing, the next frame begin or invalidation;
     *         inspect its actual sample count before selecting a pipeline
     * @throws IllegalArgumentException for null, non-FRAME, single-sample or unsupported color requirements
     * @throws IllegalStateException if a live logical binding has incompatible requirements or
     *         the active device cannot construct a consistent multisampled target
     */
    public T acquireFrameTransient(TransientTargetDescriptor descriptor) {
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
                && descriptor.colorFormat() != GpuFormat.RGBA16_FLOAT) {
            throw new IllegalArgumentException("Unsupported transient MSAA color format: "
                    + descriptor.colorFormat());
        }

        String logicalKey = descriptor.logicalKey();
        FrameTransient<T> existing = frameLive.get(logicalKey);
        if (existing != null) {
            if (!existing.descriptor.compatibilityKey().equals(descriptor.compatibilityKey())) {
                throw new IllegalStateException("Transient MSAA descriptor changed while live: "
                        + logicalKey + " old=" + existing.descriptor.compatibilityKey()
                        + " new=" + descriptor.compatibilityKey());
            }
            return existing.target;
        }

        String compatibilityKey = descriptor.compatibilityKey();
        Queue<T> compatible = available.computeIfAbsent(
                compatibilityKey, ignored -> new ArrayDeque<>()
        );
        T target = compatible.poll();
        if (target == null) {
            target = targetFactory.create(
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

        frameLive.put(logicalKey, new FrameTransient<>(descriptor, target));
        acquires++;
        peakFrameLive = Math.max(peakFrameLive, frameLive.size());
        return target;
    }

    /**
     * Detaches any unsealed frame targets, reclaims completed batches and resets frame-local counters.
     * Targets from a skipped presentation remain pending until a subsequent covering fence;
     * beginning a frame does not itself make them reusable.
     */
    public void beginFrame() {
        // Recover if an exceptional presentation path skipped the previous frame tail.
        deferFrameTransients();
        reclaimFrameTransients();
        acquires = 0L;
        reuses = 0L;
        releases = 0L;
        peakFrameLive = frameLive.size();
    }

    /**
     * Returns whether live frame targets or deferred allocations still need a submission fence.
     */
    boolean hasUnsealedFrameTargets() {
        return !frameLive.isEmpty() || awaitingReuse.hasPending();
    }

    /**
     * Ends live logical bindings and pins their targets until a covering submission fence is sealed.
     */
    private void deferFrameTransients() {
        if (frameLive.isEmpty()) return;
        for (FrameTransient<T> allocation : frameLive.values()) {
            awaitingReuse.defer(allocation);
            memory.pin(allocation.target);
            releases++;
        }
        frameLive.clear();
    }

    /**
     * Transfers current and previously unsealed frame targets to a retained submission fence.
     *
     * @param fence owning backend fence covering their last submitted use
     */
    void sealFrameTargets(Blaze3dFrameFence fence) {
        deferFrameTransients();
        awaitingReuse.seal(fence);
    }

    /**
     * Reclaims completed allocations in submission order without waiting, then trims the idle cache.
     */
    void reclaimFrameTransients() {
        awaitingReuse.reclaim(this::makeAvailable);
        trimIdle();
    }

    /**
     * Publishes a completed target to the queue for its original requested compatibility key
     * and moves its accounting to reusable. A different logical owner can acquire it.
     */
    private void makeAvailable(FrameTransient<T> allocation) {
        String key = allocation.descriptor.compatibilityKey();
        available.computeIfAbsent(key, ignored -> new ArrayDeque<>()).add(allocation.target);
        lru.addLast(allocation.target);
        availableKeys.put(allocation.target, key);
        memory.reclaim(allocation.target);
        idleBytes += memory.bytes(allocation.target);
    }

    /**
     * Retires oldest reusable targets until both idle count and estimated-byte budgets are satisfied.
     */
    private void trimIdle() {
        while (lru.size() > MAX_IDLE_TARGETS || idleBytes > MAX_IDLE_BYTES) {
            T target = lru.pollFirst();
            if (target == null) break;
            String key = availableKeys.remove(target);
            Queue<T> queue = key != null ? available.get(key) : null;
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

    /**
     * Detaches live, unsealed, sealed and reusable allocations into deferred retirement without
     * waiting for GPU completion. The retirement queue must subsequently be sealed by the owning
     * backend after their last ordered use, even when an allocation was previously sealed for reuse.
     */
    public void invalidate() {
        closeTargets();
    }

    /**
     * Transfers live, pending, sealed and idle targets to the retirement queue and clears their pool indexes.
     */
    private void closeTargets() {
        for (FrameTransient<T> allocation : frameLive.values()) {
            retireTarget(allocation.target);
        }
        frameLive.clear();
        awaitingReuse.discard(allocation -> retireTarget(allocation.target));
        for (Queue<T> queue : available.values()) {
            while (!queue.isEmpty()) {
                T target = queue.poll();
                retireTarget(target);
            }
        }
        available.clear();
        lru.clear();
        availableKeys.clear();
        idleBytes = 0L;
    }

    /**
     * Queues destruction after marking the target retired; accounting and leak tracking are removed
     * when the callback executes, even if buffer destruction fails. The retirement queue does
     * not retry a failed cleanup callback; disappearance from accounting is not proof of
     * successful native destruction.
     */
    private void retireTarget(T target) {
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

    /**
     * Returns estimated attachment payload across active, pinned, reusable and retired targets.
     */
    FramebufferMemorySnapshot memorySnapshot() {
        return memory.snapshot();
    }

    /**
     * Returns the number of live logical frame bindings, excluding pinned and reusable targets.
     */
    public int activeFrameTransientCount() {
        return frameLive.size();
    }

    /**
     * Returns the number of live, pending, sealed and reusable targets, excluding retired ones.
     */
    public int pooledCount() {
        int total = frameLive.size() + awaitingReuse.size();
        for (Queue<T> queue : available.values()) total += queue.size();
        return total;
    }

    /**
     * Returns new logical acquisitions since the last frame reset, excluding repeated lookups.
     */
    public long acquires() {
        return acquires;
    }

    /**
     * Returns acquisitions from the completed idle cache since the last frame reset.
     */
    public long reuses() {
        return reuses;
    }

    /**
     * Returns frame targets detached into pending reuse since the last frame reset, not physical destructions.
     */
    public long releases() {
        return releases;
    }

    /**
     * Returns cumulative allocations of new physical targets.
     */
    public long creates() {
        return creates;
    }

    /**
     * Returns cumulative removals of reusable targets by idle trimming.
     */
    public long evictions() {
        return evictions;
    }

    /**
     * Returns the maximum simultaneous live logical bindings since the last frame reset.
     */
    public int peakFrameLive() {
        return peakFrameLive;
    }

    /**
     * Returns estimated bytes of completed reusable targets, excluding targets awaiting retirement.
     */
    public long idleBytes() {
        return idleBytes;
    }

    /**
     * Detaches all pooled targets for deferred destruction; the caller must arrange terminal GPU quiescence.
     */
    @Override
    public void close() {
        closeTargets();
    }

    /**
     * A physical target and the requested descriptor retained through its fence-controlled reuse cycle.
     * @param descriptor original request determining reuse compatibility
     * @param target pool-owned allocation with its actual sample count
     */
    private record FrameTransient<T extends MsaaTarget>(TransientTargetDescriptor descriptor, T target) {
    }
}
