/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.command.UiSemanticCommandBuffer;
import combatant.client.render.engine.command.UiStatsSnapshot;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderFrameContext;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.context.UiFlushReason;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.ui.effect.UiCompositeSpec;
import net.minecraft.client.Minecraft;
import java.util.ArrayList;
import java.util.Objects;
import java.util.function.Consumer;

/** Coordinates UI recording, compilation, and execution. */
public final class UiRendererSubsystem {
    private static final int MAX_RETAINED_BATCHERS = Math.max(0,
            Integer.getInteger("combatant.render.deferredBatcherPool", 16));
    private final UiBatchStats batchStats = new UiBatchStats();
    private final UiFrameCostStats frameCost = new UiFrameCostStats();
    private double colorOpacity = 1.0;
    private final ArrayList<OrderedUiBatcher> availableBatchers = new ArrayList<>(8);
    private OrderedUiBatcher batcher = new OrderedUiBatcher(this);
    private int backdropContributionDepth;
    private final UiDrawContext drawContext =
            new UiDrawContext(this);

    public UiDrawContext drawContext() {
        return drawContext;
    }

    private UiDirectTextureBatch directTextureBatch;

    public UiRendererSubsystem() {
        combatant.client.render.engine.rhi.resource.ReadOnlyTableArena.setUploadObserver(frameCost::recordTableUpload);
    }

    public UiFrameCostStats frameCost() { return frameCost; }

    public UiFrameCostStats.Snapshot frameCostSnapshot() { return frameCost.snapshot(); }

    public void initialize() {
        directTextureBatch = new UiDirectTextureBatch();
        directTextureBatch.prewarm();
        batcher.prewarmMeshPools();
        ItemBatchRenderer.init();
    }

    public boolean isInitialized() { return directTextureBatch != null; }
    public UiDirectTextureBatch directTextureBatch() {
        requireRootRecording();
        return directTextureBatch;
    }

    public void beginLayer() {
        requireRootRecording();
        beginFrame(CombatantRenderSystem.ensureFrameContext());
        batcher.begin();
    }

    public void endLayer() {
        requireRootRecording();
        if (batcher.hasPendingWork() || hasPendingCommands()) {
            batchStats.noteFlushReason(UiFlushReason.RENDER_END);
            frameCost.recordNonemptyFlush();
        }
        batcher.flush(true);
        if (!UiDeferredScheduler.shouldDefer()) flush(
                CombatantRenderSystem.ensureFrameContext(),
                CombatantRenderSystem.rhi());
    }

    public boolean beginAutoBatch() {
        requireRootRecording();
        if (batcher.isActive()) return false;
        batcher.begin();
        return true;
    }

    public void endAutoBatch(boolean auto) {
        requireRootRecording();
        if (!auto) return;
        batchStats.noteFlushReason(UiFlushReason.AUTO_BATCH);
        frameCost.recordNonemptyFlush();
        batcher.flush(true);
        if (!UiDeferredScheduler.shouldDefer()) flush(
                CombatantRenderSystem.ensureFrameContext(),
                CombatantRenderSystem.rhi());
    }

    public void colorOpacity(double opacity) {
        colorOpacity = Double.isFinite(opacity) ? Math.clamp(opacity, 0.0, 1.0) : 0.0;
    }

    public double colorOpacity() {
        return colorOpacity;
    }

    public UiBatchStats batchStats() {
        return batchStats;
    }

    public OrderedUiBatcher batcher() {
        requireRootRecording();
        return batcher;
    }

    void detachRecordingQueue(OrderedUiBatcher submitted, boolean continueRecording) {
        if (submitted != batcher) throw new IllegalStateException("Queue is not the recording queue");
        int last = availableBatchers.size() - 1;
        batcher = last >= 0 ? availableBatchers.remove(last) : new OrderedUiBatcher(this);
        batcher.prepareAsReplacement(continueRecording);
    }

    void recycle(OrderedUiBatcher submitted) {
        if (submitted == batcher) throw new IllegalStateException("Cannot recycle the recording queue");
        compiler.cancelOrdered(submitted);
        submitted.releaseAfterDeferred();
        if (availableBatchers.size() < MAX_RETAINED_BATCHERS) availableBatchers.add(submitted);
        else submitted.closeRetainedBuffers();
    }

    public boolean isHudBackdropContributionRecording() {
        return backdropContributionDepth > 0;
    }

    public void withHudBackdropContribution(Runnable draw) {
        if (draw == null) return;
        backdropContributionDepth++;
        try {
            draw.run();
        } finally {
            backdropContributionDepth--;
        }
    }

    private final UiSemanticCommandBuffer semanticCommands = new UiSemanticCommandBuffer();
    private final UiPassCompiler compiler = new UiPassCompiler();
    private final UiPassExecutor executor = new UiPassExecutor();
    private boolean executing;
    private boolean recordingIsolated;

    private void requireRootRecording() {
        if (recordingIsolated)
            throw new IllegalStateException("Use the detached isolated source batcher, not root UI ingress");
    }

    public boolean isRecordingIsolated() { return recordingIsolated; }

    /** Whether a synchronous isolated group can execute against the live primary screen target now. */
    public boolean canSubmitScreenComposite() {
        if (UiDeferredScheduler.shouldDefer() || executing || batcher.isFlushing() || recordingIsolated
                || batcher.hudBackdropContribution) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null || mc.gameRenderer == null) return false;
        RenderTarget target = mc.gameRenderer.mainRenderTarget();
        if (target == null) return false;
        GpuTextureView view = target.getColorTextureView();
        var viewport = UiNativeClip.compatibleViewport();
        return view != null && viewport != null && UiNativeClip.compatibleTarget(view, viewport, null);
    }

    /**
     * Submits a detached document group against the live primary screen target. Replay/underlay
     * and color/emission pair ownership remain owner-supplied contracts; unavailable contexts
     * return false so the caller can choose an admitted fallback before any GPU work.
     */
    public boolean submitScreenComposite(UiCompositeGroup group) {
        Objects.requireNonNull(group, "group");
        if (group.spec().identity()) return true;
        if (!canSubmitScreenComposite()) return false;
        submitComposite(UiCompositeSubmission.group(this::resolveScreenDestinations, group));
        return true;
    }

    private UiCompositeSubmission.Destinations resolveScreenDestinations(RenderFrameContext context,
                                                                         CombatantRhi rhi) {
        RenderTarget target = context != null && context.framebuffer() != null
                ? context.framebuffer().mainFramebuffer() : null;
        if (target == null) {
            Minecraft mc = Minecraft.getInstance();
            target = mc != null && mc.gameRenderer != null ? mc.gameRenderer.mainRenderTarget() : null;
        }
        GpuTextureView view = target != null ? target.getColorTextureView() : null;
        if (view == null) throw new IllegalStateException("UI composition requires the live primary screen target");
        return new UiCompositeSubmission.Destinations(
                new UiSurfaceCompositor.Destination(view, UiCompositeSpec.AlphaEncoding.OPAQUE), null);
    }

    public UiSemanticCommandBuffer semanticCommands() {
        return semanticCommands;
    }

    public void beginFrame(RenderFrameContext context) {
        semanticCommands.beginFrame(context);
        if (context != null) frameCost.beginFrame(context.frameId());
    }

    public void record(UiCommandKind kind) {
        if (kind == null) return;
        semanticCommands.record(kind);
        frameCost.recordCommand();
    }

    public boolean hasPendingCommands() {
        return semanticCommands.size() > 0 || compiler.hasPendingWork();
    }

    public void submitOrdered(OrderedUiBatcher batcher, boolean finish) {
        requireRootRecording();
        if (batcher == null) return;
        compiler.enqueueOrdered(batcher, finish);
    }

    public void submitImmediate(String label, int orderedBatchCount, UiBatchPlan.Work work) {
        requireRootRecording();
        compiler.enqueue(label, orderedBatchCount, work);
    }

    /**
     * Submits an isolated composition group at the current UI recording boundary.
     * Deferred extraction uses the existing viewport/clip/scissor action barrier;
     * immediate and replay execution use a non-coalescible compiler callback.
     * Earlier batches finish before the group and subsequent draws cannot overtake it.
     * Identity groups do not split the batch or enqueue an action.
     *
     * @param submission detached composition and synchronous source lowering contract
     */
    public void submitComposite(UiCompositeSubmission submission) {
        Objects.requireNonNull(submission, "submission");
        if (submission.spec().identity()) return;
        if (executing || batcher.isFlushing()) {
            throw new IllegalStateException("Use a synchronous nested composite scope during UI execution");
        }
        if (UiDeferredScheduler.shouldDefer()) {
            UiDeferredScheduler.deferAction(() -> submitComposite(submission));
            return;
        }
        // Drain pending ordinary/native geometry before acquiring mutable destination pixels.
        if (batcher.isActive() && batcher.hasPendingWork()) {
            batchStats.noteFlushReason(UiFlushReason.EXPLICIT);
            frameCost.recordNonemptyFlush();
            batcher.flush(false);
        }
        submission.enqueue(compiler);
        // Execute before the caller's immediate or captured replay clip scope is restored.
        flush(CombatantRenderSystem.ensureFrameContext(), CombatantRenderSystem.rhi());
    }

    /** Synchronous source lowering within an executing composite pass, not another queue. */
    void drawIsolatedDirect(UiSurfaceCompositor.Destination destination,
                            Consumer<OrderedUiBatcher> recorder) {
        Objects.requireNonNull(recorder, "recorder");
        if (!executing || recordingIsolated)
            throw new IllegalStateException("Detached source requires an executing composite pass");
        UiSurfaceCompositor.requireActiveSource(destination);
        int last = availableBatchers.size() - 1;
        OrderedUiBatcher source = last >= 0 ? availableBatchers.remove(last) : new OrderedUiBatcher(this);
        Throwable failure = null;
        try {
            source.prepareAsReplacement(true);
            recordingIsolated = true;
            try {
                recorder.accept(source);
            } finally {
                recordingIsolated = false;
            }
            compiler.executeIsolatedDirect(source, destination,
                    CombatantRenderSystem.ensureFrameContext(), CombatantRenderSystem.rhi());
        } catch (RuntimeException | Error cause) {
            failure = cause;
            throw cause;
        } finally {
            try {
                recycle(source);
            } catch (RuntimeException | Error cleanup) {
                if (failure == null) throw cleanup;
                if (failure != cleanup) failure.addSuppressed(cleanup);
            } finally {
                batchStats.setActive(batcher.isActive());
            }
        }
    }

    public void flush(RenderFrameContext context, CombatantRhi rhi) {
        semanticCommands.beginFrame(context);
        if (executing) return;
        if (semanticCommands.size() == 0 && !compiler.hasPendingWork()) return;

        executing = true;
        try {
            while (semanticCommands.size() > 0 || compiler.hasPendingWork()) {
                UiBatchPlan compiled = compiler.compile(semanticCommands);

                // Clear before execution so re-entrant semantic recording belongs to the next plan.
                // The compiler likewise drains its work queue before returning this plan.
                semanticCommands.clear();

                UiBatchPlan executed = executor.execute(compiled, context, rhi);
                semanticCommands.stats().addExecutionStats(
                        executed.rhiDrawCommandCount(),
                        executed.backendDrawCallCount()
                );
            }
        } catch (RuntimeException | Error failure) {
            // A failed pass must not replay its old recording after the transferred pins retire.
            try {
                discardRecording();
            } catch (RuntimeException | Error cleanup) {
                if (cleanup != failure) failure.addSuppressed(cleanup);
            }
            throw failure;
        } finally {
            executing = false;
        }
    }

    /** Cancels CPU-side recordings at an abort or backend boundary; submitted pins remain fence-owned. */
    public void discardPending() {
        if (executing) throw new IllegalStateException("Cannot discard executing UI work");
        try {
            discardRecording();
        } finally {
            UiSurfaceCompositor.discardTransientState();
        }
    }

    private void discardRecording() {
        compiler.discardPending();
        semanticCommands.clear();
        try {
            batcher.releaseAfterDeferred();
        } finally {
            batchStats.setActive(false);
        }
    }

    public UiBatchPlan lastPlan() {
        return executor.lastPlan();
    }

    public UiStatsSnapshot statsSnapshot() {
        return semanticCommands.statsSnapshot();
    }
}
