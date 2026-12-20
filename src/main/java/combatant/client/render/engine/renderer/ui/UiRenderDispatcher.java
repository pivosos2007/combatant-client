/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.renderer.ui.context.UiFlushReason;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.command.UiStatsSnapshot;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.text.GlyphFont;
import combatant.client.render.engine.text.backend.TextPlacementMode;
import combatant.client.render.engine.uniform.MeshBuilder;

/** Routes UI work through the rendering subsystem. */
public final class UiRenderDispatcher {

    private UiRenderDispatcher() {
    }

    public static UiStatsSnapshot statsSnapshot() {
        return CombatantRenderSystem.ui().statsSnapshot();
    }

    public static UiFrameCostStats.Snapshot frameCostSnapshot() {
        return CombatantRenderSystem.ui().frameCostSnapshot();
    }

    public static void beginLayer() {
        CombatantRenderSystem.ui().beginFrame(CombatantRenderSystem.ensureFrameContext());
    }

    public static void record(UiCommandKind kind) {
        CombatantRenderSystem.ui().record(kind);
    }

    public static boolean hasPendingCommands() {
        return CombatantRenderSystem.ui().hasPendingCommands();
    }

    public static void flushLayer() {
        if (UiDeferredScheduler.shouldDefer()) return;
        CombatantRenderSystem.ui().flush(CombatantRenderSystem.ensureFrameContext(), CombatantRenderSystem.rhi());
    }

    static void submitOrderedBatcher(OrderedUiBatcher batcher, boolean finish) {
        CombatantRenderSystem.ui().submitOrdered(batcher, finish);
    }

    public static void submitImmediate(String label, int orderedBatchCount, UiBatchPlan.Work work) {
        CombatantRenderSystem.ui().submitImmediate(label, orderedBatchCount, work);
    }

    public static boolean enqueueTextMesh(
            String label,
            GlyphFont font,
            MeshBuilder sourceMesh,
            RenderPipeline pipeline,
            TextPlacementMode placement) {
        return CombatantRenderSystem.ui().batcher().appendTextMesh(
                label, font, sourceMesh, pipeline, placement);
    }

    public static boolean beginAutoBatch() {
        if (CombatantRenderSystem.ui().batcher().isActive()) return false;
        CombatantRenderSystem.ui().batcher().begin();
        return true;
    }

    public static void endAutoBatch(boolean auto) {
        if (!auto) return;
        CombatantRenderSystem.ui().batchStats().noteFlushReason(UiFlushReason.AUTO_BATCH);
        CombatantRenderSystem.ui().frameCost().recordNonemptyFlush();
        CombatantRenderSystem.ui().batcher().flush(true);
        flushLayer();
    }

    public static void flushBatch() {
        flushBatch(UiFlushReason.EXPLICIT);
    }

    public static void flushBatch(UiFlushReason reason) {
        if (CombatantRenderSystem.ui().isRecordingIsolated()) return;
        OrderedUiBatcher batcher = CombatantRenderSystem.ui().batcher();
        boolean pending = batcher.hasPendingWork() || CombatantRenderSystem.ui().hasPendingCommands();
        if (pending) {
            CombatantRenderSystem.ui().batchStats().noteFlushReason(reason);
            CombatantRenderSystem.ui().frameCost().recordNonemptyFlush();
        }
        if (batcher.isActive()) batcher.flush(false);
        flushLayer();
    }

    public static boolean isFlushingBatch() {
        return CombatantRenderSystem.ui().batcher().isFlushing();
    }
}
