/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.blaze3d.pipeline.TextureTarget;
import combatant.client.render.engine.rhi.upload.Blaze3dFrameFence;
import combatant.client.render.engine.rhi.upload.FrameFencedReuse;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2LongOpenHashMap;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Owns single-sample framebuffer targets for persistent, temporary-borrow and frame-scoped use.
 *
 * <p>Access is confined to the render thread. Returned targets are borrowed, not transferred to
 * the caller; callers must not destroy their buffers. Persistent targets may be replaced on extent
 * changes. Invalidation and terminal close detach live, pending, sealed and idle targets and hand
 * them to the backend retirement queue without waiting for GPU completion; accounting moves to
 * RETIRED and is removed only when the retirement callback runs.
 *
 * <p>The ordinary temporary-borrow path is independent of the frame transient pool. A successful
 * return moves the target from ACTIVE to REUSABLE in the memory ledger and requeues it under its
 * original compatibility key; a reusable target returns to ACTIVE on reuse. Foreign or imported
 * targets are never adopted, queued or destroyed by this pool.
 */
public final class FramebufferPool implements AutoCloseable {
    /**
     * Maximum number of reusable frame targets retained after trimming; not a limit on live allocations.
     */
    private static final int MAX_IDLE_TRANSIENT_TARGETS = Math.max(
            4, Integer.getInteger("combatant.rhi.transientTargets", 64)
    );
    /**
     * Estimated reusable frame-target payload budget in bytes, excluding pending retirement.
     */
    private static final long MAX_IDLE_TRANSIENT_BYTES = Math.max(
            16L * 1024L * 1024L,
            Long.getLong("combatant.rhi.transientBytes", 256L * 1024L * 1024L)
    );
    private static final int MAX_POOLED_FRAME_TRANSIENTS = 256;
    private static final int MAX_POOLED_TRANSIENT_QUEUES = 16;
    private static final int PERSISTENT_VARIANT_COUNT = 8;
    private final Map<String, Map<String, PersistentEntry[]>> persistent = new HashMap<>();
    private int persistentCount;
    private final TemporaryTargetRegistry<TextureTarget> temporaryTargets = new TemporaryTargetRegistry<>();
    private final Map<String, Map<String, FrameTransient>> frameTransient = new HashMap<>();
    private final ArrayDeque<FrameTransient> frameTransientPool = new ArrayDeque<>();
    private final FrameFencedReuse<FrameTransient> awaitingReuse = new FrameFencedReuse<>();
    @SuppressWarnings("unchecked")
    private final Long2ObjectOpenHashMap<ArrayDeque<TextureTarget>>[] availableTransient =
            new Long2ObjectOpenHashMap[GpuFormat.values().length * 2];
    private final ArrayDeque<ArrayDeque<TextureTarget>> transientQueuePool = new ArrayDeque<>();
    private final ArrayDeque<TextureTarget> transientLru = new ArrayDeque<>();
    private final FramebufferMemoryLedger<TextureTarget> memory = new FramebufferMemoryLedger<>();
    /**
     * Idle age threshold, in pool frame-sequence increments, for reusable HDR targets.
     */
    private static final long MAX_IDLE_HDR_FRAMES = Math.max(8L,
            Long.getLong("combatant.rhi.transientHdrIdleFrames", 24L));
    private final Reference2LongOpenHashMap<TextureTarget> idleHdrSinceFrame = new Reference2LongOpenHashMap<>();
    private long frameSequence;
    private int frameTransientCount;

    private final ResourceLeakTracker leakTracker;
    private final FrameResourceRetirementQueue retirement;
    private final TargetFactory targetFactory;

    private long borrows;
    private long releases;
    private long creates;
    private long resizes;
    private long invalidations;
    private long transientAcquires;
    private long transientReuses;
    private long transientReleases;
    private int peakFrameTransients;
    private long transientEvictions;
    private long idleTransientBytes;

    @FunctionalInterface
    interface TargetFactory {
        TextureTarget create(String name, int width, int height, GpuFormat colorFormat, GpuFormat depthFormat);
    }

    FramebufferPool(ResourceLeakTracker leakTracker, FrameResourceRetirementQueue retirement) {
        this(leakTracker, retirement, TextureTarget::new);
    }

    FramebufferPool(ResourceLeakTracker leakTracker, FrameResourceRetirementQueue retirement, TargetFactory targetFactory) {
        this.leakTracker = Objects.requireNonNull(leakTracker, "leakTracker");
        this.retirement = Objects.requireNonNull(retirement, "retirement");
        this.targetFactory = Objects.requireNonNull(targetFactory, "targetFactory");
        idleHdrSinceFrame.defaultReturnValue(Long.MIN_VALUE);
    }

    private TextureTarget createTarget(FramebufferDescriptor descriptor) {
        TextureTarget created = targetFactory.create(descriptor.name(), descriptor.width(), descriptor.height(),
                descriptor.colorFormat(), descriptor.depth() ? GpuFormat.D32_FLOAT : null);
        if (created == null) {
            throw new IllegalStateException("Framebuffer target factory returned null: " + descriptor.name());
        }
        return created;
    }

    private static long estimatePayload(FramebufferDescriptor descriptor) {
        return FramebufferMemoryLedger.estimateBytes(descriptor.width(), descriptor.height(),
                descriptor.colorFormat(), descriptor.depth());
    }

    private static long estimatePayload(TransientTargetDescriptor descriptor) {
        return FramebufferMemoryLedger.estimateBytes(descriptor.width(), descriptor.height(),
                descriptor.colorFormat(), descriptor.depth());
    }

    /** Supplies the current temporary-cache reset generation for lifecycle diagnostics. */
    long temporaryGeneration() {
        return temporaryTargets.generation();
    }

    /**
     * Acquires a persistent RGBA8_UNORM target using the normalized descriptor defaults.
     *
     * @param name logical resource name
     * @param width requested width in pixels
     * @param height requested height in pixels
     * @param depth whether to allocate a D32_FLOAT depth attachment
     * @param owner logical owner used in the pool key
     * @return pool-owned target, subject to replacement or invalidation
     */
    public TextureTarget persistent(String name, int width, int height, boolean depth, String owner) {
        return persistent(name, width, height, depth, GpuFormat.RGBA8_UNORM, owner);
    }

    /**
     * Returns the persistent target for the normalized primitive descriptor, replacing it if
     * its extent differs. No descriptor object is allocated on a cache hit.
     *
     * @param name logical resource name
     * @param width requested width in pixels
     * @param height requested height in pixels
     * @param depth whether to allocate a D32_FLOAT depth attachment
     * @param format RGBA8_UNORM or RGBA16_FLOAT; null selects RGBA8_UNORM
     * @param owner logical owner used in the pool key
     * @return borrowed persistent target, subject to replacement or invalidation
     */
    public TextureTarget persistent(String name, int width, int height, boolean depth,
                                    GpuFormat format, String owner) {
        String logicalName = name == null || name.isBlank() ? "combatant-framebuffer" : name;
        int resolvedWidth = Math.max(1, width);
        int resolvedHeight = Math.max(1, height);
        String resolvedOwner = owner == null || owner.isBlank() ? "unknown" : owner;
        GpuFormat resolvedFormat = format == null ? GpuFormat.RGBA8_UNORM : format;
        if (resolvedFormat != GpuFormat.RGBA8_UNORM && resolvedFormat != GpuFormat.RGBA16_FLOAT) {
            throw new IllegalArgumentException("Unsupported framebuffer color format: " + resolvedFormat);
        }
        return persistentEntry(logicalName, resolvedWidth, resolvedHeight, depth, resolvedFormat,
                true, resolvedOwner, null);
    }

    /**
     * Returns the persistent target for the descriptor key, replacing it if its extent differs.
     * The previous target is retired on replacement; the returned target is not cleared.
     *
     * @param descriptor desired identity and attachment properties
     * @return borrowed persistent target, valid until replacement, invalidation or close
     */
    public TextureTarget persistent(FramebufferDescriptor descriptor) {
        if (descriptor == null) throw new IllegalArgumentException("descriptor");
        return persistentEntry(descriptor.name(), descriptor.width(), descriptor.height(), descriptor.depth(),
                descriptor.colorFormat(), descriptor.persistent(), descriptor.owner(), descriptor);
    }

    private TextureTarget persistentEntry(String name, int width, int height, boolean depth,
                                          GpuFormat format, boolean persistentFlag, String owner,
                                          @Nullable FramebufferDescriptor descriptor) {
        int variant = persistentVariant(format, depth, persistentFlag);
        Map<String, PersistentEntry[]> byName = persistent.get(owner);
        PersistentEntry[] variants = byName != null ? byName.get(name) : null;
        PersistentEntry entry = variants != null ? variants[variant] : null;
        if (entry == null) {
            if (descriptor == null) {
                descriptor = new FramebufferDescriptor(name, width, height, depth, format,
                        persistentFlag, true, owner);
            }
            long payloadBytes = estimatePayload(descriptor);
            TextureTarget created = createTarget(descriptor);
            registerTarget(created, payloadBytes);
            if (variants == null) {
                variants = new PersistentEntry[PERSISTENT_VARIANT_COUNT];
                if (byName == null) {
                    byName = new HashMap<>();
                    persistent.put(owner, byName);
                }
                byName.put(name, variants);
            }
            variants[variant] = new PersistentEntry(created);
            persistentCount++;
            creates++;
            return created;
        }
        TextureTarget fb = entry.target;
        if (fb.width != width || fb.height != height) {
            if (descriptor == null) {
                descriptor = new FramebufferDescriptor(name, width, height, depth, format,
                        persistentFlag, true, owner);
            }
            long payloadBytes = estimatePayload(descriptor);
            TextureTarget replacement = createTarget(descriptor);
            registerTarget(replacement, payloadBytes);
            entry.target = replacement;
            retireTarget(fb);
            creates++;
            resizes++;
            return replacement;
        }
        return fb;
    }

    private static int persistentVariant(GpuFormat format, boolean depth, boolean persistentFlag) {
        return (format == GpuFormat.RGBA16_FLOAT ? 4 : 0)
                | (depth ? 2 : 0)
                | (persistentFlag ? 1 : 0);
    }

    /**
     * Borrows a temporary RGBA8_UNORM target using the normalized descriptor defaults.
     *
     * @param name allocation label
     * @param width requested width in pixels
     * @param height requested height in pixels
     * @param depth whether to allocate a D32_FLOAT depth attachment
     * @param owner owner component of the compatibility key
     * @return pool-owned target to return with {@link #releaseTemporary(TextureTarget, String)}
     */
    public TextureTarget borrowTemporary(String name, int width, int height, boolean depth, String owner) {
        return borrowTemporary(FramebufferDescriptor.temporary(name, width, height, depth, owner));
    }

    /**
     * Borrows an available compatible target or allocates one if none is available.
     * Contents are not initialized by the pool. Return each successful borrow exactly once.
     * A returned target is reactivated in the memory ledger from REUSABLE to ACTIVE; if
     * activation fails, the target is restored to its queue without being lost. An extent
     * mismatch on a queued target replaces it through retirement before returning the new one.
     *
     * @param descriptor requested extent, format, depth and owner
     * @return borrowed target, exclusively removed from the available temporary queue until returned
     * @throws IllegalArgumentException if the descriptor is null
     * @throws RuntimeException if allocation or ledger activation fails without publishing a borrow
     */
    public TextureTarget borrowTemporary(FramebufferDescriptor descriptor) {
        if (descriptor == null) throw new IllegalArgumentException("descriptor");
        String key = descriptor.tempKey();
        TextureTarget fb = temporaryTargets.poll(key);
        if (fb == null) {
            long payloadBytes = estimatePayload(descriptor);
            TextureTarget created = createTarget(descriptor);
            registerTarget(created, payloadBytes);
            creates++;
            temporaryTargets.recordBorrowed(created, key);
            borrows++;
            return created;
        }
        if (fb.width != descriptor.width() || fb.height != descriptor.height()) {
            TextureTarget replacement;
            try {
                long payloadBytes = estimatePayload(descriptor);
                replacement = createTarget(descriptor);
                registerTarget(replacement, payloadBytes);
            } catch (RuntimeException | Error failure) {
                temporaryTargets.restoreBorrowed(fb);
                throw failure;
            }
            temporaryTargets.discardBorrowed(fb);
            retireTarget(fb);
            creates++;
            resizes++;
            temporaryTargets.recordBorrowed(replacement, key);
            borrows++;
            return replacement;
        }
        try {
            memory.activate(fb);
        } catch (RuntimeException | Error failure) {
            temporaryTargets.restoreBorrowed(fb);
            throw failure;
        }
        borrows++;
        return fb;
    }

    /**
     * Returns a temporary borrow to its original compatibility queue.
     * The return is immediate; this path does not wait on a GPU fence. The caller must finish
     * recording uses of the borrow before returning it and must not use it afterwards.
     *
     * <p>Only a currently borrowed identity accepted by this pool can return: foreign or imported
     * targets, repeated returns and returns after {@link #closeTemporary()} are ignored without
     * queueing or destroying the target. A successful return transitions the ledger from ACTIVE
     * to REUSABLE before requeueing the target and incrementing {@link #releases()}. If the ledger
     * transition fails, the borrow remains recorded and nothing is queued.</p>
     *
     * @param framebuffer borrowed target; null is ignored
     * @param owner diagnostic owner label retained for API compatibility; not used for ownership
     */
    public void releaseTemporary(TextureTarget framebuffer, String owner) {
        if (framebuffer == null || !temporaryTargets.isBorrowed(framebuffer)) return;
        memory.releaseBorrow(framebuffer);
        if (!temporaryTargets.release(framebuffer)) {
            memory.activate(framebuffer);
            return;
        }
        releases++;
    }

    /**
     * Detaches any unsealed previous-frame targets, reclaims completed batches, and advances the idle-age clock.
     * Resets frame-local acquisition, reuse, release and peak counters after reclamation.
     */
    public void beginFrame() {
        // Recover safely if an exceptional presentation path skipped the normal frame tail.
        deferFrameTransients();
        reclaimFrameTransients();
        frameSequence++;
        if ((frameSequence & 7L) == 0L) trimUnusedHdrTargets();
        transientAcquires = 0L;
        transientReuses = 0L;
        transientReleases = 0L;
        peakFrameTransients = frameTransientCount;
    }

    /**
     * Acquires a single-sample target for a logical allocation in the current frame.
     * Repeated acquisition of the same logical key returns the existing compatible target.
     * New logical allocations may reuse completed targets; contents are not cleared here.
     *
     * @param descriptor frame-lifetime target requirements, including logical identity
     * @return pool-owned target, valid for the current logical frame unless invalidated earlier
     * @throws IllegalArgumentException if the descriptor is null or not FRAME
     * @throws IllegalStateException if the logical key already has incompatible live requirements
     */
    public TextureTarget acquireFrameTransient(TransientTargetDescriptor descriptor) {
        if (descriptor == null) throw new IllegalArgumentException("descriptor");
        if (descriptor.lifetime() != TransientTargetDescriptor.Lifetime.FRAME) {
            throw new IllegalArgumentException("Frame pool requires FRAME lifetime: " + descriptor.logicalName());
        }

        Map<String, FrameTransient> ownerEntries = frameTransient.get(descriptor.owner());
        FrameTransient existing = ownerEntries != null ? ownerEntries.get(descriptor.logicalName()) : null;
        if (existing != null) {
            if (!sameTransientCompatibility(existing.descriptor, descriptor)) {
                throw new IllegalStateException("Transient target descriptor changed while live: "
                        + descriptor.owner() + "|" + descriptor.logicalName()
                        + " old=" + existing.descriptor.compatibilityKey()
                        + " new=" + descriptor.compatibilityKey());
            }
            return existing.target;
        }

        int width = descriptor.width();
        int height = descriptor.height();
        GpuFormat colorFormat = descriptor.colorFormat();
        Long2ObjectOpenHashMap<ArrayDeque<TextureTarget>> buckets =
                transientBuckets(colorFormat, descriptor.depth(), false);
        ArrayDeque<TextureTarget> compatible = buckets != null ? buckets.get(extentKey(width, height)) : null;
        TextureTarget target = compatible != null ? compatible.poll() : null;
        if (target == null) {
            long payloadBytes = estimatePayload(descriptor);
            target = targetFactory.create(descriptor.logicalName(), width, height,
                    colorFormat, descriptor.depth() ? GpuFormat.D32_FLOAT : null);
            if (target == null) {
                throw new IllegalStateException("Framebuffer target factory returned null: " + descriptor.logicalName());
            }
            registerTarget(target, payloadBytes);
            creates++;
        } else {
            transientLru.remove(target);
            memory.activate(target);
            idleTransientBytes = Math.max(0L, idleTransientBytes - memory.bytes(target));
            transientReuses++;
        }
        idleHdrSinceFrame.removeLong(target);
        FrameTransient allocation = frameTransientPool.pollFirst();
        if (allocation == null) allocation = new FrameTransient();
        allocation.descriptor = descriptor;
        allocation.target = target;
        if (ownerEntries == null) {
            ownerEntries = new HashMap<>();
            frameTransient.put(descriptor.owner(), ownerEntries);
        }
        ownerEntries.put(descriptor.logicalName(), allocation);
        frameTransientCount++;
        transientAcquires++;
        peakFrameTransients = Math.max(peakFrameTransients, frameTransientCount);
        return target;
    }

    /**
     * Returns whether live frame targets or deferred targets still require a submission fence.
     */
    boolean hasUnsealedFrameTargets() {
        return frameTransientCount > 0 || awaitingReuse.hasPending();
    }

    /**
     * Removes logical frame bindings and pins their physical targets pending a future seal.
     */
    private void deferFrameTransients() {
        if (frameTransientCount == 0) return;
        for (Map<String, FrameTransient> byName : frameTransient.values()) {
            for (FrameTransient allocation : byName.values()) {
                awaitingReuse.defer(allocation);
                memory.pin(allocation.target);
                transientReleases++;
            }
            byName.clear();
        }
        frameTransientCount = 0;
    }

    /**
     * Pins current frame targets and attaches all pending targets to a retained submission fence.
     * The fence must cover their last recorded GPU use, including any skipped presentation.
     *
     * @param fence shared fence of the owning backend
     */
    void sealFrameTargets(Blaze3dFrameFence fence) {
        deferFrameTransients();
        awaitingReuse.seal(fence);
    }

    /**
     * Publishes completed targets without waiting for unfinished fences, then trims the idle cache.
     */
    void reclaimFrameTransients() {
        awaitingReuse.reclaim(this::makeAvailable);
        trimIdleTransients();
    }

    /**
     * Moves one completed frame allocation into the compatible idle queue and updates payload accounting.
     */
    private void makeAvailable(FrameTransient allocation) {
        TransientTargetDescriptor descriptor = allocation.descriptor;
        TextureTarget target = allocation.target;
        Long2ObjectOpenHashMap<ArrayDeque<TextureTarget>> buckets =
                transientBuckets(descriptor.colorFormat(), descriptor.depth(), true);
        long extentKey = extentKey(descriptor.width(), descriptor.height());
        ArrayDeque<TextureTarget> queue = buckets.get(extentKey);
        if (queue == null) {
            queue = transientQueuePool.pollFirst();
            if (queue == null) queue = new ArrayDeque<>();
            buckets.put(extentKey, queue);
        }
        queue.addLast(target);
        transientLru.addLast(target);
        memory.reclaim(target);
        idleTransientBytes += memory.bytes(target);
        if (descriptor.colorFormat() == GpuFormat.RGBA16_FLOAT) {
            idleHdrSinceFrame.put(target, frameSequence);
        }
        allocation.descriptor = null;
        allocation.target = null;
        if (frameTransientPool.size() < MAX_POOLED_FRAME_TRANSIENTS) frameTransientPool.addLast(allocation);
    }

    /**
     * Evicts reusable RGBA16_FLOAT targets whose idle age reaches the configured frame threshold.
     * Age starts when the target becomes reusable, not when it was acquired; the scan runs every
     * eighth frame sequence increment. Eviction schedules retirement rather than immediate deletion.
     */
    private void trimUnusedHdrTargets() {
        for (Iterator<TextureTarget> it = transientLru.iterator(); it.hasNext(); ) {
            TextureTarget target = it.next();
            long idleSince = idleHdrSinceFrame.getLong(target);
            if (idleSince != Long.MIN_VALUE && frameSequence - idleSince >= MAX_IDLE_HDR_FRAMES) {
                it.remove();
                evictAvailableTransient(target);
            }
        }
    }

    /**
     * Evicts the oldest reusable entries until both idle count and estimated-byte limits are met.
     */
    private void trimIdleTransients() {
        while (transientLru.size() > MAX_IDLE_TRANSIENT_TARGETS
                || idleTransientBytes > MAX_IDLE_TRANSIENT_BYTES) {
            TextureTarget target = transientLru.pollFirst();
            if (target == null) break;
            evictAvailableTransient(target);
        }
    }

    /**
     * Removes an idle target from compatibility and accounting indexes and queues it for retirement.
     * The caller must first remove the target from the idle-order deque.
     */
    private void evictAvailableTransient(TextureTarget target) {
        Long2ObjectOpenHashMap<ArrayDeque<TextureTarget>> foundMap = null;
        long foundKey = 0L;
        ArrayDeque<TextureTarget> foundQueue = null;
        for (Long2ObjectOpenHashMap<ArrayDeque<TextureTarget>> buckets : availableTransient) {
            if (buckets == null || buckets.isEmpty()) continue;
            for (var entry : buckets.long2ObjectEntrySet()) {
                ArrayDeque<TextureTarget> queue = entry.getValue();
                if (queue.remove(target)) {
                    foundMap = buckets;
                    foundKey = entry.getLongKey();
                    foundQueue = queue;
                    break;
                }
            }
            if (foundQueue != null) break;
        }
        if (foundQueue != null && foundQueue.isEmpty()) {
            foundMap.remove(foundKey);
            if (transientQueuePool.size() < MAX_POOLED_TRANSIENT_QUEUES) {
                transientQueuePool.addLast(foundQueue);
            }
        }
        long bytes = memory.bytes(target);
        idleTransientBytes = Math.max(0L, idleTransientBytes - bytes);
        idleHdrSinceFrame.removeLong(target);
        retireTarget(target);
        transientEvictions++;
    }

    /**
     * Registers the estimated attachment payload and diagnostic identity of a newly allocated target.
     */
    private void registerTarget(TextureTarget target, long payloadBytes) {
        memory.register(target, payloadBytes);
        leakTracker.register(target);
    }

    /**
     * Returns an on-demand estimate of all tracked attachment payload, including retired targets.
     */
    FramebufferMemorySnapshot memorySnapshot() {
        return memory.snapshot();
    }

    /**
     * Invalidates persistent and temporary caches, including live, pending, sealed and idle frame
     * targets. All detached targets enter the retirement queue; awaiting-reuse batches are
     * discarded and are not published after invalidation. Outstanding ordinary borrows are
     * detached immediately and later returns are ignored rather than re-pooled.
     */
    public void invalidate() {
        invalidations++;
        closeTemporary();
        closePersistent();
    }

    /**
     * Invalidates all persistent and temporary caches; the current implementation does not filter by sizeDependent.
     */
    public void invalidateSizeDependent() {
        invalidations++;
        closeTemporary();
        closePersistent();
    }

    /**
     * Detaches ordinary temporary targets, frame targets, pending/sealed reuse batches and idle
     * caches into the owning retirement queue. Outstanding ordinary borrows are detached here;
     * later returns are ignored rather than returned to the cache.
     */
    public void closeTemporary() {
        temporaryTargets.closeAll(this::retireTarget);
        closeFrameTransients();
    }

    /**
     * Detaches live, pending, sealed and idle frame targets into the owning retirement path.
     */
    private void closeFrameTransients() {
        try {
            for (Map<String, FrameTransient> byName : frameTransient.values()) {
                for (FrameTransient allocation : byName.values()) {
                    retireTarget(allocation.target);
                }
            }
            awaitingReuse.discard(allocation -> retireTarget(allocation.target));
            for (Long2ObjectOpenHashMap<ArrayDeque<TextureTarget>> buckets : availableTransient) {
                if (buckets == null) continue;
                for (ArrayDeque<TextureTarget> queue : buckets.values()) {
                    while (!queue.isEmpty()) {
                        retireTarget(queue.poll());
                    }
                }
            }
        } finally {
            for (Map<String, FrameTransient> byName : frameTransient.values()) byName.clear();
            frameTransient.clear();
            frameTransientCount = 0;
            for (int index = 0; index < availableTransient.length; index++) availableTransient[index] = null;
            transientQueuePool.clear();
            transientLru.clear();
            frameTransientPool.clear();
            idleHdrSinceFrame.clear();
            idleTransientBytes = 0L;
        }
    }

    /**
     * Removes every persistent binding and queues its target for deferred destruction.
     */
    public void closePersistent() {
        try {
            for (Map<String, PersistentEntry[]> byName : persistent.values()) {
                for (PersistentEntry[] variants : byName.values()) {
                    for (PersistentEntry entry : variants) {
                        if (entry != null) retireTarget(entry.target);
                    }
                }
            }
        } finally {
            persistent.clear();
            persistentCount = 0;
        }
    }

    /**
     * Moves accounting to RETIRED before enqueueing destruction; the callback removes accounting
     * and diagnostic identity even if buffer destruction fails.
     */
    private void retireTarget(TextureTarget target) {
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
     * Detaches all targets, including outstanding temporary borrows, pending and sealed frame
     * batches, and schedules retirement through the owning queue. No GPU wait occurs here.
     * The owner must quiesce submissions before the terminal retirement drain and must not use
     * outstanding references after this call. Later borrow returns are ignored.
     */
    @Override
    public void close() {
        closeTemporary();
        closePersistent();
    }

    public int persistentCount() {
        return persistentCount;
    }

    /**
     * Returns the number of targets currently counted as borrowed, reusable or pending frame work,
     * excluding retired targets.
     */
    public int temporaryCount() {
        int total = temporaryTargets.queuedCount() + temporaryTargets.borrowedCount();
        for (Long2ObjectOpenHashMap<ArrayDeque<TextureTarget>> buckets : availableTransient) {
            if (buckets == null) continue;
            for (ArrayDeque<TextureTarget> queue : buckets.values()) total += queue.size();
        }
        total += frameTransientCount + awaitingReuse.size();
        return total;
    }

    /**
     * Returns the number of logical frame bindings still live, excluding pending or sealed allocations.
     */
    public int activeFrameTransientCount() {
        return frameTransientCount;
    }

    /**
     * Returns new logical frame acquisitions since the last frame reset, excluding repeated lookups.
     */
    public long transientAcquires() {
        return transientAcquires;
    }

    /**
     * Returns acquisitions from the completed idle frame-target cache since the last frame reset.
     */
    public long transientReuses() {
        return transientReuses;
    }

    /**
     * Returns frame targets detached into pending reuse since the last frame reset; not a destruction count.
     */
    public long transientReleases() {
        return transientReleases;
    }

    /**
     * Returns the maximum number of simultaneously live logical frame bindings since the last frame reset.
     */
    public int peakFrameTransients() {
        return peakFrameTransients;
    }

    /**
     * Returns the cumulative number of reusable frame targets removed by idle trimming.
     */
    public long transientEvictions() {
        return transientEvictions;
    }

    /**
     * Returns estimated bytes of reusable frame targets, excluding ordinary temporary targets and pending retirement.
     */
    public long idleTransientBytes() {
        return idleTransientBytes;
    }

    public long borrows() {
        return borrows;
    }

    public long releases() {
        return releases;
    }

    /**
     * Returns the cumulative number of newly allocated targets, including replacements.
     */
    public long creates() {
        return creates;
    }

    /**
     * Returns the cumulative number of extent-driven persistent or temporary replacements.
     */
    public long resizes() {
        return resizes;
    }

    /**
     * Returns the cumulative number of explicit invalidation calls, not the number of retired targets.
     */
    public long invalidations() {
        return invalidations;
    }

    private static boolean sameTransientCompatibility(TransientTargetDescriptor first,
                                                      TransientTargetDescriptor second) {
        return first.colorFormat() == second.colorFormat()
                && first.depth() == second.depth()
                && first.width() == second.width()
                && first.height() == second.height();
    }

    private Long2ObjectOpenHashMap<ArrayDeque<TextureTarget>> transientBuckets(GpuFormat format,
                                                                                boolean depth,
                                                                                boolean create) {
        int index = (format.ordinal() << 1) | (depth ? 1 : 0);
        Long2ObjectOpenHashMap<ArrayDeque<TextureTarget>> buckets = availableTransient[index];
        if (buckets == null && create) {
            buckets = new Long2ObjectOpenHashMap<>();
            availableTransient[index] = buckets;
        }
        return buckets;
    }

    private static long extentKey(int width, int height) {
        return ((long) width << 32) | (height & 0xffffffffL);
    }

    private static final class FrameTransient {
        TransientTargetDescriptor descriptor;
        TextureTarget target;
    }

    private static final class PersistentEntry {
        TextureTarget target;

        PersistentEntry(TextureTarget target) {
            this.target = target;
        }
    }
}
