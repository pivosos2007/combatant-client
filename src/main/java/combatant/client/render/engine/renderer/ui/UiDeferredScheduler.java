/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.renderer.ui.context.UiLayer;
import combatant.client.render.engine.renderer.ui.context.UiFlushReason;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.RenderSystem;
import combatant.client.mixininterface.IGpuDevice;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderFrameContext;
import combatant.client.render.engine.core.RenderPhase;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.renderer.ui.runtime.debug.UiRuntimeValidation;
import combatant.client.render.helpers.ScissorFunction;
import combatant.client.render.helpers.ClipFunction;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.joml.Matrix4f;
import java.util.EnumMap;

/** Schedules deferred 2D rendering. */
public final class UiDeferredScheduler {
    private static final ObjectArrayList<Deferred2DSubmit> RECORDING = new ObjectArrayList<>(256);
    private static final EnumMap<UiLayer, ObjectArrayList<Deferred2DSubmit>> READY_BY_LAYER =
            new EnumMap<>(UiLayer.class);
    private static final ObjectArrayList<Deferred2DSubmit> DRAINING = new ObjectArrayList<>(256);
    private static final ObjectArrayList<ItemBatch> ITEM_PREPARATION_BATCHES = new ObjectArrayList<>(64);
    // A layer is replayed in full by the first marker encountered during GuiRenderer.draw().
    // Later markers for the same layer would be empty, so emit at most one per extract frame.
    private static final boolean[] RECORDED_HUD_WORK = new boolean[UiLayer.values().length];
    private static final boolean[] MARKED_HUD_WORK = new boolean[RECORDED_HUD_WORK.length];

    private static Lifecycle lifecycle = Lifecycle.IDLE;
    private static boolean deferredItemsPrepared;
    private static boolean hudExtractedThisFrame;
    private static UiLayer forcedLayer;

    // Deferred ordered replay installs the submit scissor directly on the GPU device. It no
    // longer belongs to ScissorFunction at replay time, so offscreen passes must suspend it
    // explicitly when rendering into targets with different dimensions.
    private static int[] activeReplayScissor;
    private static boolean replayScissorSuspended;

    private enum Lifecycle {
        IDLE,
        RECORDING,
        READY,
        DRAINING
    }

    static {
        for (UiLayer layer : UiLayer.values()) {
            int capacity = (layer == UiLayer.AFTER_VANILLA_GUI
                    || layer == UiLayer.SCREEN_ABSOLUTE_TOP) ? 64 : 32;
            if (layer == UiLayer.BEFORE_VANILLA_GUI) capacity = 256;
            READY_BY_LAYER.put(layer, new ObjectArrayList<>(capacity));
        }
    }

    private UiDeferredScheduler() {
    }

    public static void beginExtractFrame() {
        if (lifecycle == Lifecycle.DRAINING) {
            invalidTransition("beginExtractFrame", "cannot begin extraction while deferred UI is draining");
            return;
        }
        if (lifecycle == Lifecycle.RECORDING) {
            // A failed extract can unwind before GameRenderer's TAIL hook calls endExtractFrame.
            // Starting the next frame recovers that dangling recording instead of trapping UI
            // rendering behind a stale lifecycle state.
            UiRuntimeValidation.warnOnce("ui.deferred.recovered-extraction",
                    "Recovered deferred UI extraction that did not reach endExtractFrame");
        }
        // Extraction is a frame boundary: recover from any UI clip/scissor left active
        // by a previous frame's failed HUD element before recording new work.
        ClipFunction.resetForNewFrame();
        ScissorFunction.resetForNewFrame();
        GlobalScissorState.resetForNewFrame();
        activeReplayScissor = null;
        replayScissorSuspended = false;
        UiBlurResources.beginDeferredFrame();
        releaseSubmits(RECORDING);
        RECORDING.clear();
        deferredItemsPrepared = false;
        hudExtractedThisFrame = false;
        java.util.Arrays.fill(RECORDED_HUD_WORK, false);
        java.util.Arrays.fill(MARKED_HUD_WORK, false);
        lifecycle = Lifecycle.RECORDING;
    }

    /** Discards unsubmitted UI before destroying or replacing its backend. */
    public static void discardPending() {
        if (lifecycle == Lifecycle.DRAINING) {
            throw new IllegalStateException("Cannot discard while deferred UI is draining");
        }
        Throwable failure = releaseRange(RECORDING, 0, RECORDING.size(), null);
        RECORDING.clear();
        for (ObjectArrayList<Deferred2DSubmit> ready : READY_BY_LAYER.values()) {
            failure = releaseRange(ready, 0, ready.size(), failure);
            ready.clear();
        }
        failure = releaseRange(DRAINING, 0, DRAINING.size(), failure);
        DRAINING.clear();
        ITEM_PREPARATION_BATCHES.clear();
        deferredItemsPrepared = false;
        hudExtractedThisFrame = false;
        java.util.Arrays.fill(RECORDED_HUD_WORK, false);
        java.util.Arrays.fill(MARKED_HUD_WORK, false);
        lifecycle = Lifecycle.IDLE;
        UiBlurResources.onFrameDiscarded();
        rethrowReleaseFailure(failure);
    }

    public static void endExtractFrame() {
        if (lifecycle != Lifecycle.RECORDING) {
            invalidTransition("endExtractFrame", "no deferred UI extraction is active");
            return;
        }
        for (ObjectArrayList<Deferred2DSubmit> ready : READY_BY_LAYER.values()) {
            releaseSubmits(ready);
            ready.clear();
        }
        for (int i = 0, size = RECORDING.size(); i < size; i++) {
            Deferred2DSubmit submit = RECORDING.get(i);
            if (submit == null) continue;
            readyList(submit.layer()).add(submit);
            RECORDING.set(i, null);
        }
        RECORDING.clear();
        lifecycle = Lifecycle.READY;
    }

    /**
     * Mirror vanilla GuiRenderer's lifecycle: item models/atlas slots are prepared before draw
     * replay starts. In particular this keeps GuiItemAtlas's offscreen pass out of HUD marker
     * replay, rounded clips and liquid-glass batches on every backend.
     */
    public static void prepareDeferredUiItems() {
        if (deferredItemsPrepared) return;
        if (lifecycle != Lifecycle.READY) {
            invalidTransition("prepareDeferredUiItems", "items can only be prepared after extraction is finalized");
            return;
        }

        ITEM_PREPARATION_BATCHES.clear();
        for (ObjectArrayList<Deferred2DSubmit> ready : READY_BY_LAYER.values()) {
            for (int i = 0, size = ready.size(); i < size; i++) {
                Deferred2DSubmit submit = ready.get(i);
                if (submit instanceof DeferredOrderedSubmit ordered && ordered.batcher() != null) {
                    ordered.batcher().collectItemBatches(ITEM_PREPARATION_BATCHES);
                }
            }
        }

        try {
            ItemBatchRenderer.prepareUiItems(ITEM_PREPARATION_BATCHES);
            deferredItemsPrepared = true;
        } finally {
            ITEM_PREPARATION_BATCHES.clear();
        }
    }

    public static void drain(UiLayer layer) {
        if (lifecycle != Lifecycle.READY) {
            invalidTransition("drain", "deferred UI can only drain after endExtractFrame");
            return;
        }
        ObjectArrayList<Deferred2DSubmit> ready = readyList(layer);
        if (ready.isEmpty()) return;

        GpuBufferSlice previousProjection = RenderSystem.getProjectionMatrixBuffer();
        ProjectionType previousProjectionType = RenderSystem.getProjectionType();
        Matrix4f previousMeshProjection = MeshRenderer.projection();
        ViewportContext previousViewport = ViewportContext.current();
        boolean previousRendering3D = RenderState.rendering3D;
        var modelView = RenderSystem.getModelViewStack();
        boolean pushedModelView = false;

        DRAINING.clear();
        DRAINING.addAll(ready);
        ready.clear();

        lifecycle = Lifecycle.DRAINING;
        try {
            UiBlurResources.beginUiUnderlayLayer(net.minecraft.client.Minecraft.getInstance(), layer);
            modelView.pushMatrix();
            pushedModelView = true;
            modelView.identity();


            {
                for (int i = 0, size = DRAINING.size(); i < size; ) {
                    Deferred2DSubmit command = DRAINING.get(i);
                    if (command == null) {
                        i++;
                        continue;
                    }

                    if (command instanceof DeferredOrderedSubmit firstOrdered) {
                        int end = i + 1;
                        while (end < size) {
                            Deferred2DSubmit next = DRAINING.get(end);
                            if (!(next instanceof DeferredOrderedSubmit nextOrdered)
                                    || !sameReplayState(firstOrdered, nextOrdered)) {
                                break;
                            }
                            end++;
                        }
                        submitOrderedGroup(i, end, firstOrdered);
                        i = end;
                        continue;
                    }

                    applyViewport(command.viewport());
                    int[] scissor = command.framebufferScissor();
                    boolean scissored = false;
                    try {
                        if (scissor != null && scissor.length == 4) {
                            ((IGpuDevice) RenderSystem.getDevice())
                                    .combatant$pushScissor(scissor[0], scissor[1], scissor[2], scissor[3]);
                            scissored = true;
                        }
                        command.submit();
                    } finally {
                        if (scissored) {
                            ((IGpuDevice) RenderSystem.getDevice()).combatant$popScissor();
                        }
                        DRAINING.set(i, null);
                        command.release();
                    }
                    i++;
                }
            }
        } finally {
            lifecycle = Lifecycle.READY;
            try {
                if (pushedModelView) modelView.popMatrix();
                MeshRenderer.setProjection(previousMeshProjection);
                if (previousViewport != null) ViewportContext.applyCaptured(previousViewport);
                RenderState.rendering3D = previousRendering3D;
                if (previousProjection != null && previousProjectionType != null) {
                    RenderSystem.setProjectionMatrix(previousProjection, previousProjectionType);
                }
            } finally {
                try {
                    releaseSubmits(DRAINING);
                } finally {
                    DRAINING.clear();
                }
            }
        }
    }

    private static void submitOrderedGroup(int start,
                                           int end,
                                           DeferredOrderedSubmit first) {
        applyViewport(first.viewport());
        int[] scissor = first.framebufferScissor();
        boolean scissored = false;
        try {
            if (scissor != null && scissor.length == 4) {
                ((IGpuDevice) RenderSystem.getDevice())
                        .combatant$pushScissor(scissor[0], scissor[1], scissor[2], scissor[3]);
                scissored = true;
                activeReplayScissor = scissor.clone();
                replayScissorSuspended = false;
            }

            // Enqueue every compatible facade submission before compiling. UiPassCompiler can
            // then join their direct RHI streams and the backend can continue one render pass
            // across UI-runtime/HUD tree boundaries without changing draw order.
            UiBlurPlan plan = UiBlurResources.REPLAY_BLUR_PLAN;
            plan.clear();
            // The compiler executes after enqueueing the entire group. A global plan
            // cannot represent several captured-scene generations in that group.
            for (int i = start; i < end; i++) {
                OrderedUiBatcher candidate = ((DeferredOrderedSubmit) DRAINING.get(i)).batcher();
                if (candidate == null) continue;
                if (candidate.hudBackdropContribution) {
                    plan.clear();
                    break;
                }
                candidate.collectCapturedBlurDemand(plan);
            }
            for (int i = start; i < end; i++) {
                DeferredOrderedSubmit ordered = (DeferredOrderedSubmit) DRAINING.get(i);
                if (ordered != null && ordered.batcher() != null) {
                    ordered.batcher().flush(true);
                }
            }
            UiRenderDispatcher.flushLayer();
        } finally {
            UiBlurResources.REPLAY_BLUR_PLAN.clear();
            if (scissored) {
                try {
                    // If an offscreen pass aborted, its masking scope must be closed before
                    // removing this replay-owned scissor. The outer UI clip remains intact.
                    if (replayScissorSuspended) GlobalScissorState.resume();
                } finally {
                    ((IGpuDevice) RenderSystem.getDevice()).combatant$popScissor();
                    activeReplayScissor = null;
                    replayScissorSuspended = false;
                }
            }
            rethrowReleaseFailure(releaseRange(DRAINING, start, end, null));
        }
    }

    /** Temporarily removes the scheduler-owned framebuffer scissor for an offscreen pass. */
    static boolean suspendReplayScissorForOffscreenPass() {
        if (lifecycle != Lifecycle.DRAINING || activeReplayScissor == null || replayScissorSuspended) return false;
        if (!GlobalScissorState.suspend()) return false;
        replayScissorSuspended = true;
        return true;
    }

    /** Restores a scheduler-owned framebuffer scissor after an offscreen pass. */
    static void restoreReplayScissorAfterOffscreenPass(boolean suspended) {
        if (!suspended || activeReplayScissor == null || !replayScissorSuspended) return;
        GlobalScissorState.resume();
        replayScissorSuspended = false;
    }

    private static boolean sameReplayState(DeferredOrderedSubmit first,
                                           DeferredOrderedSubmit next) {
        if (first == null || next == null || first.layer() != next.layer()) return false;
        if (!first.scissorSnapshot().equals(next.scissorSnapshot())) return false;
        if (!first.clipSnapshot().equals(next.clipSnapshot())) return false;
        return sameViewport(first.viewport(), next.viewport());
    }

    private static boolean sameViewport(ViewportContext first, ViewportContext next) {
        if (first == next) return true;
        if (first == null || next == null) return false;
        return first.framebufferWidth() == next.framebufferWidth()
                && first.framebufferHeight() == next.framebufferHeight()
                && Float.floatToIntBits(first.scaleFactor()) == Float.floatToIntBits(next.scaleFactor())
                && Float.floatToIntBits(first.width()) == Float.floatToIntBits(next.width())
                && Float.floatToIntBits(first.height()) == Float.floatToIntBits(next.height())
                && Float.floatToIntBits(first.uiScale()) == Float.floatToIntBits(next.uiScale())
                && first.projectionMode() == next.projectionMode()
                && first.projectionMatrix().equals(next.projectionMatrix());
    }

    /**
     * Called after a HUD callback has finished recording and before it inserts a vanilla stratum
     * marker. Empty HUD callbacks must not force GuiRenderer into the split-draw compatibility path.
     * The first marker drains all deferred work assigned to the layer. Emitting another marker
     * for that same layer would only split vanilla draw ranges again without drawing anything.
     */
    public static boolean markNewHudWork(UiLayer layer) {
        if (lifecycle != Lifecycle.RECORDING || layer == null) return true;
        int index = layer.ordinal();
        if (!RECORDED_HUD_WORK[index] || MARKED_HUD_WORK[index]) {
            return false;
        }
        MARKED_HUD_WORK[index] = true;
        return true;
    }

    public static void markHudExtracted() {
        hudExtractedThisFrame = true;
    }

    public static boolean needsHudFallback(boolean vanillaHudExpected) {
        return vanillaHudExpected && !hudExtractedThisFrame;
    }

    public static boolean shouldDefer() {
        return lifecycle == Lifecycle.RECORDING;
    }

    /** Allow RHI render-pass hooks to scope replay clipping to UI only. */
    public static boolean isDraining() {
        return lifecycle == Lifecycle.DRAINING;
    }

    public static void withLayer(UiLayer layer, Runnable action) {
        if (action == null) return;
        UiLayer previous = forcedLayer;
        forcedLayer = layer;
        try {
            action.run();
        } finally {
            forcedLayer = previous;
        }
    }

    public static void deferAction(Runnable action) {
        if (action == null) return;
        if (!shouldDefer()) {
            action.run();
            return;
        }
        // A callback is an ordered barrier, including when it captures the current target.
        // Detach earlier geometry before capturing its state, but keep the caller's batch open.
        OrderedUiBatcher batcher = CombatantRenderSystem.ui().batcher();
        if (batcher.isActive() && batcher.hasPendingWork()) {
            UiRenderDispatcher.flushBatch(UiFlushReason.DEFERRED_ACTION);
        }
        enqueue(new DeferredActionSubmit(
                layerForCurrentPhase(false),
                snapshotViewport(),
                ScissorFunction.currentSnapshot(),
                ClipFunction.currentSnapshot(),
                action
        ));
    }

    static void enqueue(Deferred2DSubmit submit) {
        if (submit == null) return;
        if (lifecycle != Lifecycle.RECORDING) {
            invalidTransition("enqueue", "deferred UI submissions are only valid during extraction");
            submit.release();
            return;
        }
        RECORDING.add(submit);
        if (submit.layer() != null) RECORDED_HUD_WORK[submit.layer().ordinal()] = true;
    }

    public static UiLayer layerForCurrentPhase(boolean pureItemOverlaySubmit) {
        if (forcedLayer != null) return forcedLayer;
        RenderFrameContext frame = CombatantRenderSystem.currentContext();
        RenderPhase phase = frame != null ? frame.phase() : RenderPhase.NONE;
        return phase == RenderPhase.SCREEN_TOP || phase == RenderPhase.SCREEN
                ? UiLayer.AFTER_VANILLA_GUI
                : UiLayer.BEFORE_VANILLA_GUI;
    }

    public static ViewportContext snapshotViewport() {
        ViewportContext viewport = ViewportContext.current();
        if (viewport == null) viewport = ViewportContext.capture();
        return new ViewportContext(
                viewport.framebufferWidth(),
                viewport.framebufferHeight(),
                viewport.scaleFactor(),
                viewport.width(),
                viewport.height(),
                viewport.uiScale(),
                viewport.projectionMode(),
                new Matrix4f(viewport.projectionMatrix())
        );
    }

    private static ObjectArrayList<Deferred2DSubmit> readyList(UiLayer layer) {
        UiLayer normalized = layer != null
                ? layer
                : UiLayer.BEFORE_VANILLA_GUI;
        return READY_BY_LAYER.computeIfAbsent(normalized, ignored -> new ObjectArrayList<>(32));
    }

    private static void releaseSubmits(ObjectArrayList<Deferred2DSubmit> submits) {
        rethrowReleaseFailure(releaseRange(submits, 0, submits.size(), null));
    }

    private static Throwable releaseRange(ObjectArrayList<Deferred2DSubmit> submits,
                                          int start, int end, Throwable failure) {
        for (int i = start; i < end; i++) {
            Deferred2DSubmit submit = submits.get(i);
            if (submit == null) continue;
            submits.set(i, null);
            try {
                submit.release();
            } catch (RuntimeException | Error next) {
                if (failure == null) failure = next;
                else if (next instanceof Error && !(failure instanceof Error)) {
                    next.addSuppressed(failure);
                    failure = next;
                } else if (next != failure) failure.addSuppressed(next);
            }
        }
        return failure;
    }

    private static void rethrowReleaseFailure(Throwable failure) {
        if (failure instanceof Error error) throw error;
        if (failure instanceof RuntimeException exception) throw exception;
    }

    private static void invalidTransition(String operation, String reason) {
        if (UiRuntimeValidation.enabled()) {
            throw new IllegalStateException(
                    "Illegal deferred UI lifecycle transition: " + operation + " while " + lifecycle + " (" + reason + ")."
            );
        }
    }

    private static void applyViewport(ViewportContext viewport) {
        if (viewport == null) return;
        // applyCaptured already uploads the projection, updates MeshRenderer and installs the
        // viewport. Previously this path uploaded the same matrix twice for every replay group.
        ViewportContext.applyCaptured(viewport);
        RenderState.rendering3D = false;
    }
}
