/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import combatant.client.render.engine.msaa.MsaaFramebuffer;
import combatant.client.render.engine.rhi.upload.Blaze3dFrameFence;
import combatant.client.util.logging.DebugLog;
import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;
import combatant.client.render.engine.rhi.shader.MeshPipelineDescriptor;

import java.util.Collection;

/**
 * Coordinates Combatant-owned framebuffer pools, graph allocations, textures, atlas pages,
 * read-only tables and native mesh pipelines for one RHI backend lifetime.
 *
 * <p>Use from the render thread. Framebuffer and cache accessors expose borrowed handles;
 * callers must not destroy them independently. Explicitly owned resources may instead be
 * transferred to the retirement queue. The presentation path seals pending work with a
 * fence from the owning backend before completed allocations are reclaimed.</p>
 *
 * <p>This manager neither owns externally supplied scene attachments nor establishes GPU
 * quiescence. Its owner must prepare the backend for teardown before calling {@link #close()}.</p>
 */
public final class RenderResourceManager implements AutoCloseable {
    private final ResourceLeakTracker leakTracker = new ResourceLeakTracker();
    private final FrameResourceRetirementQueue retirementQueue = new FrameResourceRetirementQueue();
    private final FramebufferPool framebufferPool = new FramebufferPool(leakTracker, retirementQueue);
    private final MsaaFramebufferPool<MsaaFramebuffer> msaaFramebufferPool =
            new MsaaFramebufferPool<>(leakTracker, retirementQueue, MsaaFramebuffer::new);
    private final TexturePool texturePool = new TexturePool(leakTracker, retirementQueue);
    private final FrameGraphPhysicalResourcePool frameGraphResources = new FrameGraphPhysicalResourcePool(retirementQueue);
    private final SamplerCache samplerCache = new SamplerCache();
    private final GlyphAtlasManager glyphAtlasManager = new GlyphAtlasManager();
    private final ReadOnlyTableArena readOnlyTables = new ReadOnlyTableArena();
    private final NativeMeshPipelineCache nativeMeshPipelines = new NativeMeshPipelineCache();
    private long frameId;
    private boolean hdrFramebufferSupported = true;

    /**
     * Transfers a resource to the pending frame retirement batch. The caller must stop
     * recording new uses and must not close it independently. Destruction requires a later
     * seal and completed fence, or a quiescent backend teardown.
     *
     * @param resource close action or owned resource; {@code null} is ignored
     */
    public void retire(AutoCloseable resource) {
        retirementQueue.retire(resource);
    }

    /**
     * Transfers an independent, nonblocking release action to the pending retirement batch.
     * It must not depend on the ordering of other retirements in the batch.
     *
     * @param borrow non-null pin or lease to release after frame completion
     * @throws NullPointerException if {@code borrow} is null
     */
    public void retainFrameBorrow(AutoCloseable borrow) {
        retirementQueue.retainFrameBorrow(borrow);
    }

    /**
     * Ends caller ownership of a texture and schedules physical destruction through the texture pool.
     *
     * @param texture owned texture; null and already pending retirements are ignored
     */
    public void retireTexture(GpuTexture texture) {
        texturePool.retire(texture);
    }

    /**
     * Acquires a pool-owned RGBA8 target. A matching logical target is reused until its
     * extent changes or the pool is invalidated; contents are not cleared by acquisition.
     *
     * @param name logical target name
     * @param width requested width in pixels, clamped to at least one
     * @param height requested height in pixels, clamped to at least one
     * @param depth whether to allocate a depth attachment
     * @param owner logical owner namespace
     * @return borrowed persistent framebuffer; do not destroy or return it as a temporary borrow
     */
    public TextureTarget persistentFramebuffer(String name, int width, int height, boolean depth, String owner) {
        return framebufferPool.persistent(name, width, height, depth, owner);
    }

    /**
     * Acquires a persistent intermediate target in an explicit color format. An extent change
     * replaces the allocation and retires the old target. This does not replace Minecraft's
     * or Iris' externally owned scene attachments.
     *
     * @param name logical target name
     * @param width width in pixels, clamped to at least one
     * @param height height in pixels, clamped to at least one
     * @param depth whether to allocate a depth attachment
     * @param format RGBA8_UNORM or RGBA16_FLOAT; null selects RGBA8_UNORM
     * @param owner logical owner namespace
     * @return pool-owned framebuffer, borrowed until replacement or invalidation
     * @throws IllegalArgumentException if the normalized color format is unsupported
     */
    public TextureTarget persistentFramebuffer(String name, int width, int height, boolean depth,
                                               GpuFormat format, String owner) {
        return framebufferPool.persistent(FramebufferDescriptor.persistent(
                name, width, height, depth, format, owner));
    }

    /**
     * Attempts an RGBA16_FLOAT persistent target, falling back to RGBA8_UNORM after any
     * {@link RuntimeException} or {@link LinkageError} from the HDR acquisition. Such a failure
     * disables both fallback-enabled HDR acquisition paths on this manager until reload.
     * The caller must inspect the actual attachment format and select a compatible pipeline;
     * allocation does not perform color conversion, tone mapping or compositing.
     *
     * @param name logical target name
     * @param width requested width in pixels, clamped to at least one
     * @param height requested height in pixels, clamped to at least one
     * @param depth whether to allocate a depth attachment
     * @param owner logical owner namespace
     * @return borrowed target in the successfully acquired format
     */
    public TextureTarget persistentHdrFramebuffer(String name, int width, int height,
                                                  boolean depth, String owner) {
        if (hdrFramebufferSupported) {
            try {
                return persistentFramebuffer(name, width, height, depth, GpuFormat.RGBA16_FLOAT, owner);
            } catch (RuntimeException | LinkageError unsupported) {
                hdrFramebufferSupported = false; // Don't repeatedly attempt a failed allocation per frame.
                DebugLog.warnOnce("rhi.hdr.framebuffer.fallback",
                        "[RHI] RGBA16F framebuffer unavailable (%s); falling back to RGBA8",
                        unsupported.getMessage());
            }
        }
        return persistentFramebuffer(name, width, height, depth, GpuFormat.RGBA8_UNORM, owner);
    }

    /**
     * Borrows an RGBA8 temporary framebuffer. Return it exactly once through
     * {@link #releaseFramebuffer(TextureTarget, String)} after its last ordered use.
     *
     * <p>This path delegates to {@link FramebufferPool#borrowTemporary(String, int, int, boolean, String)}
     * and currently inherits its memory-ledger reuse limitation: after a successful return,
     * reacquiring the same target can fail in the ledger transition. No in-tree production caller
     * currently uses this ordinary temporary facade; the frame-transient path is separate.</p>
     *
     * @param name logical target name
     * @param width requested width in pixels, clamped to at least one
     * @param height requested height in pixels, clamped to at least one
     * @param depth whether to allocate a depth attachment
     * @param owner logical owner namespace
     * @return pool-owned temporary target; previous contents are unspecified
     * @throws IllegalStateException if a reused target remains ACTIVE in the memory ledger
     */
    public TextureTarget borrowFramebuffer(String name, int width, int height, boolean depth, String owner) {
        return framebufferPool.borrowTemporary(name, width, height, depth, owner);
    }

    /**
     * Borrows a temporary target in an explicit format. The ordinary borrow pool does not
     * fence each return; the caller must order all uses before returning the target.
     *
     * <p>Inherits the reuse and ownership limitations documented on
     * {@link FramebufferPool#borrowTemporary(FramebufferDescriptor)} and
     * {@link FramebufferPool#releaseTemporary(TextureTarget, String)}. No in-tree production
     * caller currently uses this facade.</p>
     *
     * @param name logical target name
     * @param width requested width in pixels, clamped to at least one
     * @param height requested height in pixels, clamped to at least one
     * @param depth whether to allocate a depth attachment
     * @param format RGBA8_UNORM or RGBA16_FLOAT; null selects RGBA8_UNORM
     * @param owner logical owner namespace
     * @return borrowed target, to be returned exactly once
     * @throws IllegalArgumentException for an unsupported color format
     * @throws IllegalStateException if a reused target remains ACTIVE in the memory ledger
     */
    public TextureTarget borrowFramebuffer(String name, int width, int height, boolean depth,
                                           GpuFormat format, String owner) {
        return framebufferPool.borrowTemporary(FramebufferDescriptor.temporary(
                name, width, height, depth, format, owner));
    }

    /**
     * Ends an ordinary temporary borrow after its last ordered use. Do not retain or record
     * further uses after returning it. The call delegates to
     * {@link FramebufferPool#releaseTemporary(TextureTarget, String)}: null is ignored, an
     * unknown non-null target is accepted under a fallback key rather than rejected, and the
     * memory-ledger borrow is not released.
     *
     * @param framebuffer borrowed target; null is ignored
     * @param owner diagnostic owner label, not checked against the original owner
     */
    public void releaseFramebuffer(TextureTarget framebuffer, String owner) {
        framebufferPool.releaseTemporary(framebuffer, owner);
    }

    /**
     * Acquires a single-sample, frame-scoped target. Repeated acquisition of a compatible
     * logical key within the frame returns the same target without clearing it. The pool
     * handles deferral and fence-gated reuse; callers do not release it manually.
     *
     * @param descriptor non-null FRAME descriptor with one sample
     * @return borrowed target for current-frame recording
     * @throws IllegalArgumentException if the descriptor is null, multisampled or not FRAME-scoped
     * @throws IllegalStateException if the logical key already has an incompatible live target
     */
    public TextureTarget frameTransient(TransientTargetDescriptor descriptor) {
        if (descriptor != null && descriptor.samples() > 1) {
            throw new IllegalArgumentException("Use frameTransientMsaa() for multisampled targets: "
                    + descriptor.logicalName());
        }
        return framebufferPool.acquireFrameTransient(descriptor);
    }

    /**
     * Acquires a single-sample RGBA16_FLOAT frame target for Combatant-owned offscreen passes.
     * This strict path does not consult the fallback latch or retry in SDR.
     *
     * @param name logical target name
     * @param width requested width in pixels, clamped to at least one
     * @param height requested height in pixels, clamped to at least one
     * @param depth whether to allocate depth
     * @param owner logical owner namespace
     * @return borrowed HDR target for current-frame recording
     */
    public TextureTarget frameTransientHdr(String name, int width, int height,
                                           boolean depth, String owner) {
        return frameTransient(new TransientTargetDescriptor(name, width, height, depth,
                GpuFormat.RGBA16_FLOAT, 1, TransientTargetDescriptor.Lifetime.FRAME, owner));
    }

    /**
     * Acquires a frame target using the same HDR fallback latch as
     * {@link #persistentHdrFramebuffer(String, int, int, boolean, String)}.
     * Any runtime or linkage failure during HDR acquisition disables both fallback-enabled
     * HDR paths until reload; the SDR retry may itself fail. Inspect the actual format
     * before selecting the render pipeline.
     *
     * @param name logical target name
     * @param width requested width in pixels, clamped to at least one
     * @param height requested height in pixels, clamped to at least one
     * @param depth whether to allocate depth
     * @param owner logical owner namespace
     * @return borrowed current-frame target in the acquired format
     */
    public TextureTarget frameTransientHdrOrSdr(String name, int width, int height,
                                                boolean depth, String owner) {
        if (hdrFramebufferSupported) {
            try {
                return frameTransientHdr(name, width, height, depth, owner);
            } catch (RuntimeException | LinkageError unsupported) {
                hdrFramebufferSupported = false;
                DebugLog.warnOnce("rhi.hdr.framebuffer.fallback",
                        "[RHI] RGBA16F framebuffer unavailable (%s); falling back to RGBA8",
                        unsupported.getMessage());
            }
        }
        return frameTransient(new TransientTargetDescriptor(name, width, height, depth,
                GpuFormat.RGBA8_UNORM, 1, TransientTargetDescriptor.Lifetime.FRAME, owner));
    }

    /**
     * Acquires a multisampled frame target. Reuse is managed by the MSAA pool and is
     * fence-gated across frames; no explicit return is required.
     *
     * @param descriptor non-null FRAME descriptor requesting more than one sample
     * @return borrowed MSAA target; inspect its actual sample count for pipeline compatibility
     * @throws IllegalArgumentException for null, invalid lifetime, sample request or unsupported format
     * @throws IllegalStateException if a live logical key has incompatible requirements
     */
    public MsaaFramebuffer frameTransientMsaa(TransientTargetDescriptor descriptor) {
        return msaaFramebufferPool.acquireFrameTransient(descriptor);
    }

    /**
     * Begins resource bookkeeping for a new frame: defers targets left live by an incomplete
     * presentation, reclaims completed targets, resets per-frame pool counters and invalidates
     * transient graph contents. Does not itself seal outstanding work.
     */
    public void beginFrame() {
        framebufferPool.beginFrame();
        msaaFramebufferPool.beginFrame();
        frameGraphResources.beginFrame();
    }

    /**
     * Advances the presentation counter and polls completed frame resources. The retirement,
     * glyph and table cleanup paths each receive a budget of 16 work items; these budgets are
     * not a global limit on reclaimed framebuffers or bytes. The presentation owner seals
     * pending resources separately, before this callback.
     */
    public void onFramePresented() {
        frameId++;
        framebufferPool.reclaimFrameTransients();
        msaaFramebufferPool.reclaimFrameTransients();
        // Budgeted cleanup: do not turn flipFrame into a blocking resource purge.
        retirementQueue.drain(16);
        glyphAtlasManager.drainRetirements(16);
        readOnlyTables.reclaim(16);
    }

    /**
     * @return borrowed single-sample pool; its lifetime is controlled by this manager
     */
    public FramebufferPool framebuffers() {
        return framebufferPool;
    }

    /**
     * @return borrowed multisample pool sharing the frame retirement lifecycle
     */
    public MsaaFramebufferPool<MsaaFramebuffer> msaaFramebuffers() {
        return msaaFramebufferPool;
    }

    /**
     * @return texture ownership registry and deferred disposal facade for this manager
     */
    public TexturePool textures() {
        return texturePool;
    }

    /**
     * @return borrowed graph allocation pool, including logical validity for this backend
     */
    public FrameGraphPhysicalResourcePool frameGraphResources() {
        return frameGraphResources;
    }

    /**
     * @return sampler acquisition facade; distinguish borrowed and owned handles in its API
     */
    public SamplerCache samplers() {
        return samplerCache;
    }

    /**
     * @return borrowed atlas registry coordinating page retirement for this backend
     */
    public GlyphAtlasManager glyphAtlases() {
        return glyphAtlasManager;
    }

    /**
     * @return borrowed native pipeline cache; callers must not close cached handles
     */
    public NativeMeshPipelineCache nativeMeshPipelines() {
        return nativeMeshPipelines;
    }

    /**
     * Compiles and publishes a replacement native pipeline generation. The caller must own
     * the render-thread publication boundary and prevent submissions using the previous
     * generation during replacement. Explicitly unsupported descriptors are recorded;
     * other compilation failures propagate without publishing staged handles.
     *
     * @param backend active advanced shader backend
     * @param descriptors non-null descriptors for the replacement generation
     * @return counts of unique compiled and explicitly unsupported descriptors
     */
    public NativeMeshPipelineCache.GenerationStats replaceNativePipelineGeneration(
            AdvancedShaderBackend backend, Collection<MeshPipelineDescriptor> descriptors) {
        return nativeMeshPipelines.replaceGeneration(backend, descriptors, retirementQueue);
    }

    /**
     * @return borrowed read-only table arena sealed by the shared frame fence
     */
    public ReadOnlyTableArena readOnlyTables() {
        return readOnlyTables;
    }

    /**
     * Reports whether the presentation path needs a fence to seal pending resource work.
     * Already sealed but incomplete retirements do not alone cause a positive result.
     *
     * @return true if a managed queue, frame pool, atlas or table arena has unsealed work
     */
    public boolean hasPendingFrameResources() {
        return retirementQueue.hasPendingRetirements()
                || framebufferPool.hasUnsealedFrameTargets() || msaaFramebufferPool.hasUnsealedFrameTargets()
                || glyphAtlasManager.hasPendingRetirements() || readOnlyTables.hasActivePages();
    }

    /**
     * Associates the pending prefix of each managed resource subsystem with the shared
     * submission fence. Each participating subsystem retains its own reference as needed;
     * the caller retains responsibility for releasing its original reference. Call after
     * recording the final ordered uses on the owning backend. Work added after sealing
     * requires a subsequent seal.
     *
     * @param fence live shared frame fence ordered after the resources' last recorded uses
     */
    public void sealFrameResources(Blaze3dFrameFence fence) {
        framebufferPool.sealFrameTargets(fence);
        msaaFramebufferPool.sealFrameTargets(fence);
        retirementQueue.seal(fence);
        glyphAtlasManager.sealRetirements(fence);
        readOnlyTables.seal(fence);
    }

    /**
     * @return number of presentation callbacks processed by this manager, initially zero
     */
    public long frameId() {
        return frameId;
    }

    /**
     * Invalidates graph allocations and both framebuffer pools. Superseded resources enter
     * the retirement lifecycle; outstanding ordinary borrows retire on return.
     */
    public void onResize() {
        frameGraphResources.invalidateAll();
        framebufferPool.invalidateSizeDependent();
        msaaFramebufferPool.invalidate();
    }

    /**
     * Retires native pipeline handles, enables HDR fallback-enabled acquisition attempts again,
     * invalidates graph and framebuffer allocations, and resets glyph upload counters. Atlas
     * pages are not cleared here; the owning atlas lifecycle controls their retirement.
     */
    public void onReload() {
        nativeMeshPipelines.retireAll(retirementQueue);
        hdrFramebufferSupported = true; // Device/resource reload may change format availability.
        frameGraphResources.invalidateAll();
        framebufferPool.invalidateSizeDependent();
        msaaFramebufferPool.invalidate();
        glyphAtlasManager.resetUploadStats();
    }

    /**
     * Invalidates graph and framebuffer resources without resetting the HDR fallback latch
     * or clearing the native pipeline cache.
     */
    public void onWorldUnload() {
        frameGraphResources.invalidateAll();
        framebufferPool.invalidateSizeDependent();
        msaaFramebufferPool.invalidate();
    }

    /**
     * Collects render-thread counters and estimated memory usage from the managed pools.
     * The snapshot traverses CPU bookkeeping, not GPU fences or driver memory statistics.
     *
     * @return point-in-time resource statistics with both lifetime and per-frame counters
     */
    public RenderResourceStatsSnapshot statsSnapshot() {
        return new RenderResourceStatsSnapshot(
                frameId,
                framebufferPool.persistentCount(),
                framebufferPool.temporaryCount() + msaaFramebufferPool.pooledCount(),
                framebufferPool.borrows(),
                framebufferPool.releases(),
                framebufferPool.creates() + msaaFramebufferPool.creates(),
                framebufferPool.resizes(),
                framebufferPool.invalidations(),
                texturePool.retirements(),
                texturePool.closes(),
                retirementQueue.queued(),
                retirementQueue.closed(),
                retirementQueue.backlog(),
                leakTracker.liveCount(),
                framebufferPool.activeFrameTransientCount() + msaaFramebufferPool.activeFrameTransientCount(),
                framebufferPool.transientAcquires() + msaaFramebufferPool.acquires(),
                framebufferPool.transientReuses() + msaaFramebufferPool.reuses(),
                framebufferPool.transientReleases() + msaaFramebufferPool.releases(),
                framebufferPool.peakFrameTransients() + msaaFramebufferPool.peakFrameLive(),
                framebufferPool.transientEvictions() + msaaFramebufferPool.evictions(),
                framebufferPool.idleTransientBytes() + msaaFramebufferPool.idleBytes(),
                readOnlyTables.memorySnapshot(),
                framebufferPool.memorySnapshot(),
                msaaFramebufferPool.memorySnapshot(),
                retirementQueue.pressureSnapshot()
        );
    }

    /**
     * Detaches managed graph, pipeline and framebuffer resources, drains retirement without
     * polling fences, closes read-only tables and clears the atlas and diagnostic registry.
     * The backend must already be quiescent; this method does not wait for GPU completion.
     * Do not use the manager afterwards. Named cleanup stages are fault-isolated by
     * {@link combatant.client.render.engine.rhi.RhiDrawSupport#runAllIsolated(String,
     * combatant.client.render.engine.rhi.RhiDrawSupport.TeardownStep...)} so a failure in one stage
     * is logged and later stages still run; glyph atlas teardown aggregates its own resource and
     * fence cleanup failures instead of masking the first error.
     */
    @Override
    public void close() {
        combatant.client.render.engine.rhi.RhiDrawSupport.runAllIsolated("resource-manager",
                combatant.client.render.engine.rhi.RhiDrawSupport.step("frameGraphResources", frameGraphResources::close),
                combatant.client.render.engine.rhi.RhiDrawSupport.step("nativeMeshPipelines", () -> nativeMeshPipelines.retireAll(retirementQueue)),
                combatant.client.render.engine.rhi.RhiDrawSupport.step("framebufferPool", framebufferPool::close),
                combatant.client.render.engine.rhi.RhiDrawSupport.step("msaaFramebufferPool", msaaFramebufferPool::close),
                combatant.client.render.engine.rhi.RhiDrawSupport.step("retirementQueue", retirementQueue::drainAll),
                combatant.client.render.engine.rhi.RhiDrawSupport.step("readOnlyTables", readOnlyTables::close),
                combatant.client.render.engine.rhi.RhiDrawSupport.step("glyphAtlasManager", glyphAtlasManager::clear),
                combatant.client.render.engine.rhi.RhiDrawSupport.step("leakTracker", leakTracker::clear)
        );
    }
}
