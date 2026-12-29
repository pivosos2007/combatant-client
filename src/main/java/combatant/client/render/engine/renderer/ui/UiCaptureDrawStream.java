/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.textures.GpuSampler;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.rhi.RhiGraphicsCommand;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Owns one capture-aware submission stream on the render thread. A barrier submits both
 * primary and replay ranges before the caller reads a mutable target. Commands cannot cross
 * barriers, and native admission must not submit or reorder an already recorded draw.
 */
final class UiCaptureDrawStream implements AutoCloseable {
    private static final int MAX_POOLED_STREAMS = 8;
    private static final ThreadLocal<ArrayDeque<UiCaptureDrawStream>> POOL =
            ThreadLocal.withInitial(ArrayDeque::new);

    private final ArrayList<RhiDrawCommand> ordinary;
    private ArrayList<RhiGraphicsCommand> primary;
    private ArrayList<RhiGraphicsCommand> replays;
    private ArrayList<RhiGraphicsCommand> stagedPrimary;
    private ArrayList<RhiGraphicsCommand> stagedReplays;
    private boolean poolable;
    private boolean closed;
    private final UiClipDecision.Probe clipDecision = new UiClipDecision.Probe();

    static UiCaptureDrawStream open(int expectedBatches) {
        ArrayDeque<UiCaptureDrawStream> pool = POOL.get();
        UiCaptureDrawStream stream = pool.pollFirst();
        if (stream == null) {
            stream = new UiCaptureDrawStream(expectedBatches);
            stream.poolable = true;
            return stream;
        }
        stream.reset(expectedBatches);
        return stream;
    }

    UiCaptureDrawStream(int expectedBatches) {
        ordinary = new ArrayList<>(expectedBatches);
    }

    private void reset(int expectedBatches) {
        closed = false;
        ordinary.clear();
        ordinary.ensureCapacity(expectedBatches);
        clear(primary);
        clear(replays);
        clear(stagedPrimary);
        clear(stagedReplays);
    }

    private static void clear(List<?> list) {
        if (list != null) list.clear();
    }

    List<RhiDrawCommand> ordinary() { return ordinary; }

    /** Flushes all earlier primary/replay readers before acquiring an ordered destination copy. */
    @Nullable GpuTextureView captureTarget(@Nullable GpuTextureView source, boolean invalidatesSurfaceBlur) {
        flush();
        return UiSceneResources.captureTarget(this, UiSceneResources.CaptureSlot.PRIMARY, source,
                invalidatesSurfaceBlur);
    }

    /** A second snapshot may coexist with the primary one until its readers are submitted. */
    @Nullable GpuTextureView captureAuxiliaryTarget(@Nullable GpuTextureView source) {
        flush();
        return UiSceneResources.captureTarget(this, UiSceneResources.CaptureSlot.AUXILIARY, source, false);
    }

    /** Flush before rendering whose writes are not fully represented by this stream. */
    void externalBarrier() {
        flush();
        UiSceneResources.invalidateCaptures();
    }

    private UiClipDecision.Probe decision(UiClipSnapshot clip, UiScissorSnapshot recorded,
                                          GlobalScissorState.Snapshot scissor) {
        return UiClipDecision.choose(clipDecision, clip, recorded, scissor,
                UiDrawTransport.compatibleViewport());
    }

    private static void emptySkip() {
        CombatantRenderSystem.ui().frameCost().recordEmptyClipSkip();
    }

    boolean appendBatch(DrawBatch batch, GpuTextureView color, GpuTextureView underlay) {
        var scissor = GlobalScissorState.snapshot();
        var decision = decision(batch.clipSnapshot, batch.scissorSnapshot, scissor);
        if (decision.empty()) {
            emptySkip();
            return true;
        }
        if (batch.hasTablePaint()) {
            prepareStaging();
            UiTablePaint.appendRequired(CombatantRenderSystem.rhi(), batch, color, underlay,
                    scissor, stagedPrimary, stagedReplays, null, null, decision);
            commitRetained();
            return true;
        }
        if (batch.type.usesClimate() || !decision.exactAnalytic()) return false;
        if (!UiPassCompiler.matchesScissor(batch.scissorSnapshot, scissor)) return false;
        prepareStaging();
        if (!UiDrawTransport.appendBatch(CombatantRenderSystem.rhi(), batch, color, underlay,
                scissor, stagedPrimary, stagedReplays)) return false;
        commitRetained();
        return true;
    }

    /** Caller owns the capture barrier and flushes this reader before scratch reuse. */
    void appendSceneMaterial(DrawBatch batch, GpuTextureView color, GpuTextureView replay,
                             GpuTextureView scene, GpuSampler sampler) {
        var scissor = GlobalScissorState.snapshot();
        var decision = decision(batch.clipSnapshot, batch.scissorSnapshot, scissor);
        if (decision.empty()) {
            emptySkip();
            return;
        }
        prepareStaging();
        UiTablePaint.appendRequired(CombatantRenderSystem.rhi(), batch, color, replay,
                scissor, stagedPrimary, stagedReplays, scene, sampler, decision);
        commitRetained();
    }

    /** Climate inputs have already been prepared at the caller's capture barrier. */
    boolean appendClimate(DrawBatch batch, GpuTextureView color, GpuTextureView underlay,
                          GpuTextureView field, GpuTextureView backdrop, GpuSampler sampler) {
        var scissor = GlobalScissorState.snapshot();
        var decision = decision(batch.clipSnapshot, batch.scissorSnapshot, scissor);
        if (decision.empty()) {
            emptySkip();
            return true;
        }
        if (!decision.exactAnalytic() || !UiPassCompiler.matchesScissor(batch.scissorSnapshot, scissor)) return false;
        prepareStaging();
        if (!UiDrawTransport.appendClimate(CombatantRenderSystem.rhi(), batch, color, underlay,
                field, backdrop, sampler, scissor, stagedPrimary, stagedReplays)) return false;
        commitRetained();
        return true;
    }

    boolean appendPreparedGlass(DrawBatch batch, GpuTextureView output, GpuTextureView overlay,
                                UiDrawTransport.GlassInputs glass) {
        var scissor = GlobalScissorState.snapshot();
        var decision = decision(batch.clipSnapshot, batch.scissorSnapshot, scissor);
        if (decision.empty()) {
            emptySkip();
            return true;
        }
        if (batch.effectChain.active() || !decision.exactAnalytic()
                || !UiPassCompiler.matchesScissor(batch.scissorSnapshot, scissor)) return false;
        prepareStaging();
        if (!UiDrawTransport.appendPreparedGlass(CombatantRenderSystem.rhi(), batch, output,
                overlay, glass, scissor, stagedPrimary)) return false;
        commitRetained();
        return true;
    }

    boolean appendPreparedBlur(DrawBatch batch, GpuTextureView output,
                               GpuTextureView blurred, GpuSampler sampler) {
        var scissor = GlobalScissorState.snapshot();
        var decision = decision(batch.clipSnapshot, batch.scissorSnapshot, scissor);
        if (decision.empty()) {
            emptySkip();
            return true;
        }
        if (batch.effectChain.active() || !decision.exactAnalytic()
                || !UiPassCompiler.matchesScissor(batch.scissorSnapshot, scissor)) return false;
        prepareStaging();
        if (!UiDrawTransport.appendPreparedBlur(CombatantRenderSystem.rhi(), batch, output,
                blurred, sampler, scissor, stagedPrimary, stagedReplays)) return false;
        commitRetained();
        return true;
    }

    boolean appendSceneMaterial(DrawBatch batch, GpuTextureView output,
                                GpuTextureView scene, GpuSampler sampler) {
        var scissor = GlobalScissorState.snapshot();
        var decision = decision(batch.clipSnapshot, batch.scissorSnapshot, scissor);
        if (decision.empty()) {
            emptySkip();
            return true;
        }
        if (batch.effectChain.active() || !decision.exactAnalytic()
                || !UiPassCompiler.matchesScissor(batch.scissorSnapshot, scissor)) return false;
        prepareStaging();
        if (!UiDrawTransport.appendSceneMaterial(CombatantRenderSystem.rhi(), batch, output,
                scene, sampler, scissor, stagedPrimary, stagedReplays)) return false;
        commitRetained();
        return true;
    }

    boolean appendText(TextBatch batch, GpuTextureView color, GpuTextureView underlay) {
        var scissor = GlobalScissorState.snapshot();
        var decision = decision(batch.clipSnapshot, batch.scissorSnapshot, scissor);
        if (decision.empty()) {
            emptySkip();
            return true;
        }
        if (!decision.exactAnalytic() || !UiPassCompiler.matchesScissor(batch.scissorSnapshot, scissor)) return false;
        prepareStaging();
        if (!UiDrawTransport.appendText(CombatantRenderSystem.rhi(), batch, color, underlay,
                scissor, stagedPrimary, stagedReplays)) return false;
        commitRetained();
        return true;
    }

    private void prepareStaging() {
        if (stagedPrimary == null) {
            stagedPrimary = new ArrayList<>(1);
            stagedReplays = new ArrayList<>(1);
        }
        if (!stagedPrimary.isEmpty() || !stagedReplays.isEmpty()) {
            throw new IllegalStateException("Uncommitted native UI commands");
        }
    }

    private void commitRetained() {
        prepareNative();
        primary().addAll(stagedPrimary);
        stagedPrimary.clear();
        replays().addAll(stagedReplays);
        stagedReplays.clear();
    }

    void prepareNative() {
        if (primary == null) {
            primary = new ArrayList<>();
            replays = new ArrayList<>();
        }
        collectOrdinary();
    }

    private void collectOrdinary() {
        for (int i = 0; i < ordinary.size(); i++) {
            RhiDrawCommand command = ordinary.get(i);
            (command != null && command.uiUnderlayReplay ? replays : primary).add(command);
        }
        ordinary.clear();
    }

    List<RhiGraphicsCommand> primary() { return primary; }
    List<RhiGraphicsCommand> replays() { return replays; }

    void flush() {
        if (primary == null || (primary.isEmpty() && replays.isEmpty())) {
            OrderedUiBatcher.flushPendingDraws(ordinary);
            return;
        }
        flushMixed(CombatantRenderSystem.rhi());
    }

    void flushMixed(CombatantRhi rhi) {
        Objects.requireNonNull(rhi, "rhi");
        collectOrdinary();
        primary.addAll(replays);
        replays.clear();
        if (primary.isEmpty()) return;
        // Invalidate before submission: a failed draw may already have modified the backdrop.
        UiPassExecutor.invalidateCapturedWrites(primary);
        try {
            // As in UiPassExecutor, the backend owns the handles from submission entry.
            rhi.drawMeshes(primary);
        } finally {
            primary.clear();
        }
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        UiSceneResources.releaseCaptures(this);
        Throwable failure = release(ordinary, null);
        failure = release(primary, failure);
        failure = release(replays, failure);
        failure = release(stagedPrimary, failure);
        failure = release(stagedReplays, failure);
        if (poolable) {
            ArrayDeque<UiCaptureDrawStream> pool = POOL.get();
            if (pool.size() < MAX_POOLED_STREAMS) pool.addLast(this);
        }
        if (failure instanceof RuntimeException exception) throw exception;
        if (failure instanceof Error error) throw error;
    }

    private static Throwable release(List<? extends RhiGraphicsCommand> commands, Throwable failure) {
        if (commands == null) return failure;
        for (int i = 0; i < commands.size(); i++) {
            RhiGraphicsCommand command = commands.get(i);
            try {
                if (command != null && command.mesh() != null) command.mesh().close();
            } catch (RuntimeException | Error closeFailure) {
                if (failure == null) failure = closeFailure;
                else if (failure != closeFailure) failure.addSuppressed(closeFailure);
            }
        }
        commands.clear();
        return failure;
    }
}
