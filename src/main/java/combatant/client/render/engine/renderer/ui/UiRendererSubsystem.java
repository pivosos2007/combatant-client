/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.command.UiSemanticCommandBuffer;
import combatant.client.render.engine.command.UiStatsSnapshot;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderFrameContext;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.context.UiFlushReason;
import combatant.client.render.engine.rhi.CombatantRhi;
import java.util.ArrayList;

/** Coordinates UI recording, compilation, and execution. */
public final class UiRendererSubsystem {
    private static final int MAX_RETAINED_BATCHERS = Math.max(0,
            Integer.getInteger("combatant.render.deferredBatcherPool", 16));
    private final UiBatchStats batchStats = new UiBatchStats();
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

    public void initialize() {
        directTextureBatch = new UiDirectTextureBatch();
        directTextureBatch.prewarm();
        batcher.prewarmMeshPools();
        ItemBatchRenderer.init();
    }

    public boolean isInitialized() { return directTextureBatch != null; }
    public UiDirectTextureBatch directTextureBatch() { return directTextureBatch; }

    public void beginLayer() {
        beginFrame(CombatantRenderSystem.ensureFrameContext());
        batcher.begin();
    }

    public void endLayer() {
        if (batcher.hasPendingWork() || hasPendingCommands()) {
            batchStats.noteFlushReason(UiFlushReason.RENDER_END);
        }
        batcher.flush(true);
        if (!UiDeferredScheduler.shouldDefer()) flush(
                CombatantRenderSystem.ensureFrameContext(),
                CombatantRenderSystem.rhi());
    }

    public boolean beginAutoBatch() {
        if (batcher.isActive()) return false;
        batcher.begin();
        return true;
    }

    public void endAutoBatch(boolean auto) {
        if (!auto) return;
        batchStats.noteFlushReason(UiFlushReason.AUTO_BATCH);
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

    public UiSemanticCommandBuffer semanticCommands() {
        return semanticCommands;
    }

    public void beginFrame(RenderFrameContext context) {
        semanticCommands.beginFrame(context);
    }

    public void record(UiCommandKind kind) {
        semanticCommands.record(kind);
    }

    public boolean hasPendingCommands() {
        return semanticCommands.size() > 0 || compiler.hasPendingWork();
    }

    public void submitOrdered(OrderedUiBatcher batcher, boolean finish) {
        if (batcher == null) return;
        compiler.enqueueOrdered(batcher, finish);
    }

    public void submitImmediate(String label, int orderedBatchCount, UiBatchPlan.Work work) {
        compiler.enqueue(label, orderedBatchCount, work);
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
        discardRecording();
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
