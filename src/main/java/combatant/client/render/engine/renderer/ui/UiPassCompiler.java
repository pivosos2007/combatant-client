/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.command.UiSemanticCommandBuffer;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.renderer.ui.effect.UiSurfaceEffectLowering;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.rhi.RhiGraphicsCommand;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import combatant.client.render.engine.text.TextRenderSystem;
import combatant.client.render.engine.uniform.impl.MsdfTextUniforms;
import combatant.client.render.engine.uniform.impl.UIBatchUniforms;
import combatant.client.render.engine.uniform.impl.UiGlassFrameUniforms;
import combatant.client.util.logging.DebugLog;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

/** Compiles queued UI work into render passes. */
public final class UiPassCompiler {
    private static final int REASON_MIXED_ITEMS = 1;
    private static final int REASON_BLUR = 1 << 1;
    private static final int REASON_PREPARED_GLASS = 1 << 2;
    private static final int REASON_CLIMATE = 1 << 3;
    private static final int REASON_SHADER_SCENE = 1 << 4;
    private static final int REASON_UNKNOWN = 1 << 5;
    private static final String[] CAPTURE_AWARE_REASONS = buildCaptureAwareReasons();
    private static final String[] CAPTURE_AWARE_LABELS = buildCaptureAwareLabels(CAPTURE_AWARE_REASONS);
    private static final String[] CAPTURE_AWARE_LOG_KEYS = buildCaptureAwareLogKeys(CAPTURE_AWARE_REASONS);

    private static String[] buildCaptureAwareReasons() {
        String[] reasons = new String[64];
        StringBuilder builder = new StringBuilder();
        for (int mask = 0; mask < reasons.length; mask++) {
            builder.setLength(0);
            if ((mask & REASON_MIXED_ITEMS) != 0) appendReason(builder, "mixed_items");
            if ((mask & REASON_BLUR) != 0) appendReason(builder, "blur_capture");
            if ((mask & REASON_PREPARED_GLASS) != 0) appendReason(builder, "prepared_glass");
            if ((mask & REASON_CLIMATE) != 0) appendReason(builder, "climate_refraction_capture");
            if ((mask & REASON_SHADER_SCENE) != 0) appendReason(builder, "shader_material_scene_capture");
            if ((mask & REASON_UNKNOWN) != 0) appendReason(builder, "unknown_entry");
            reasons[mask] = builder.isEmpty() ? "unsupported_order" : builder.toString();
        }
        return reasons;
    }

    private static String[] buildCaptureAwareLabels(String[] reasons) {
        String[] labels = new String[reasons.length];
        for (int mask = 0; mask < reasons.length; mask++) {
            labels[mask] = "Ui.CaptureAwareSequence[" + reasons[mask] + "]";
        }
        return labels;
    }

    private static String[] buildCaptureAwareLogKeys(String[] reasons) {
        String[] keys = new String[reasons.length];
        for (int mask = 0; mask < reasons.length; mask++) {
            keys[mask] = "ui.compiler.capture_aware." + reasons[mask];
        }
        return keys;
    }

    /** Package-visible for reason-table parity tests. */
    static String captureAwareReasonForMask(int mask) {
        return CAPTURE_AWARE_REASONS[mask & 63];
    }

    /** Package-visible for reason-table parity tests. */
    static String captureAwareLabelForMask(int mask) {
        return CAPTURE_AWARE_LABELS[mask & 63];
    }

    private ArrayList<Object> pending = new ArrayList<>(8);
    private ArrayList<Object> draining = new ArrayList<>(8);
    private final ArrayList<UiBatchPlan.Pass> passScratch = new ArrayList<>(8);
    private final ArrayList<UiBatchPlan.Pass> coalescedScratch = new ArrayList<>(8);
    private final ArrayList<RhiDrawCommand> drawScratch = new ArrayList<>(8);
    private final ArrayList<RhiGraphicsCommand> primaryScratch = new ArrayList<>(64);
    private final ArrayList<RhiGraphicsCommand> replayScratch = new ArrayList<>(16);
    private boolean compiling;
    private final UiTransientTargetPlan transientPlan = new UiTransientTargetPlan();
    private final UiClipDecision.Probe clipDecision = new UiClipDecision.Probe();

    private record OrderedSubmission(OrderedUiBatcher batcher, boolean finish) {
    }

    public void enqueue(String label, int orderedBatchCount, UiBatchPlan.Work work) {
        if (work == null) return;
        pending.add(new UiBatchPlan.Pass(label, orderedBatchCount, work));
    }

    public void enqueueOrdered(OrderedUiBatcher batcher, boolean finish) {
        if (batcher == null) return;
        pending.add(new OrderedSubmission(batcher, finish));
    }

    public boolean hasPendingWork() {
        return !pending.isEmpty();
    }

    void cancelOrdered(OrderedUiBatcher batcher) {
        if (!pending.isEmpty()) pending.removeIf(work -> work instanceof OrderedSubmission ordered && ordered.batcher() == batcher);
    }

    void discardPending() {
        pending.clear();
    }

    public UiBatchPlan compile(UiSemanticCommandBuffer semanticCommands) {
        if (compiling) throw new IllegalStateException("Recursive UI plan compilation");
        compiling = true;
        transientPlan.resetMetrics();
        ArrayList<Object> queued = pending;
        pending = draining;
        draining = queued;
        try {
            for (int i = 0; i < queued.size(); i++) {
                Object work = queued.get(i);
                if (work instanceof UiBatchPlan.Pass pass) {
                    passScratch.add(pass);
                } else if (work instanceof OrderedSubmission ordered) {
                    passScratch.add(compileOrdered(ordered));
                }
            }
            UiBatchPlan plan = buildPlan(coalesceDirectPasses(passScratch), semanticCommands);
            if (semanticCommands != null) {
                semanticCommands.stats().addTransientPlanningStats(
                        transientPlan.requests(), transientPlan.hits(), transientPlan.descriptorsCreated());
            }
            return plan;
        } catch (RuntimeException | Error failure) {
            for (int i = 0; i < passScratch.size(); i++) {
                closeDraws(passScratch.get(i).drawCommands());
            }
            throw failure;
        } finally {
            queued.clear();
            passScratch.clear();
            coalescedScratch.clear();
            drawScratch.clear();
            primaryScratch.clear();
            replayScratch.clear();
            compiling = false;
        }
    }

    private static UiBatchPlan buildPlan(List<UiBatchPlan.Pass> executablePasses,
                                         UiSemanticCommandBuffer semanticCommands) {
        int shapes = 0;
        int paths = 0;
        int textures = 0;
        int items = 0;
        int effects = 0;
        int commandCount = 0;

        if (semanticCommands != null) {
            commandCount = semanticCommands.size();
            shapes = semanticCommands.count(UiCommandKind.SHAPE);
            paths = semanticCommands.count(UiCommandKind.PATH);
            textures = semanticCommands.count(UiCommandKind.TEXTURE);
            items = semanticCommands.count(UiCommandKind.ITEM);
            effects = semanticCommands.count(UiCommandKind.EFFECT_REGION);
        }

        int orderedBatches = 0;
        int captureAwarePasses = 0;
        for (UiBatchPlan.Pass pass : executablePasses) {
            orderedBatches += pass.orderedBatchCount();
            if (pass.label().startsWith("Ui.CaptureAwareSequence")) {
                captureAwarePasses++;
            }
        }

        if (semanticCommands != null) {
            semanticCommands.stats().addCompiledPasses(executablePasses.size());
            semanticCommands.stats().addCompiledOrderedBatches(orderedBatches);
            semanticCommands.stats().addCompiledCaptureAwarePasses(captureAwarePasses);
        }

        return new UiBatchPlan(
                executablePasses,
                commandCount,
                shapes,
                paths,
                textures,
                items,
                effects,
                orderedBatches,
                0,
                0
        );
    }

    private UiBatchPlan.Pass compileOrdered(OrderedSubmission submission) {
        OrderedUiBatcher batcher = submission.batcher();
        boolean finish = submission.finish();
        int orderedBatchCount = batcher.pendingBatchCount();

        // Compilation and execution share one frame; direct and callback paths may both
        // submit partially before failing. Transfer before either can access the pinned view.
        if (!batcher.prepareSubmissionBorrows()) {
            DebugLog.warnOnce("ui.asset.lease.replay-backend",
                    "[UI] Discarding ordered texture submission outside its backend or recording phase");
            batcher.releaseAfterDeferred();
            return new UiBatchPlan.Pass("Ui.DiscardedOrderedSequence", 0, (frame, rhi) -> {});
        }

        OrderedKind kind = classifyOrdered(batcher);
        if (kind == OrderedKind.ITEMS) {
            return new UiBatchPlan.Pass(
                    "Ui.ItemSequence",
                    orderedBatchCount,
                    (frame, rhi) -> batcher.executeCompiledItems(finish)
            );
        }

        if (kind == OrderedKind.MIXED_ITEMS) {
            return new UiBatchPlan.Pass(
                    "Ui.MixedItemSequence",
                    orderedBatchCount,
                    (frame, rhi) -> batcher.executeCompiledMixedItems(finish)
            );
        }

        if (kind != OrderedKind.DIRECT) {
            int mask = captureAwareMask(batcher);
            return captureAwarePass(batcher, finish, orderedBatchCount,
                    CAPTURE_AWARE_REASONS[mask], CAPTURE_AWARE_LABELS[mask], CAPTURE_AWARE_LOG_KEYS[mask]);
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return captureAwarePass(batcher, finish, orderedBatchCount, "missing_minecraft");
        RenderTarget framebuffer = mc.gameRenderer.mainRenderTarget();
        if (framebuffer == null) return captureAwarePass(batcher, finish, orderedBatchCount, "missing_framebuffer");
        GpuTextureView mainColorView = framebuffer.getColorTextureView();
        if (mainColorView == null) return captureAwarePass(batcher, finish, orderedBatchCount, "missing_color");
        GpuTextureView uiUnderlayView = batcher.resolveUiUnderlayView(mc);
        GpuTextureView secondaryReplayView = batcher.hudBackdropContribution
                ? batcher.resolveHudBackdropView(mc)
                : uiUnderlayView;

        return compileDirect(batcher, finish, orderedBatchCount, mc,
                new UiDirectTarget(mainColorView, secondaryReplayView,
                        mc.getWindow().getWidth(), mc.getWindow().getHeight(), false));
    }

    /** Lowers one detached source recording synchronously; it never enters the root pass queue. */
    void executeIsolatedDirect(OrderedUiBatcher batcher, UiSurfaceCompositor.Destination destination,
                               combatant.client.render.engine.core.RenderFrameContext frame,
                               combatant.client.render.engine.rhi.CombatantRhi rhi) {
        if (compiling) throw new IllegalStateException("Recursive UI direct lowering");
        if (batcher.order.isEmpty()) return;
        if (classifyOrdered(batcher) != OrderedKind.DIRECT || batcher.hudBackdropContribution)
            throw new IllegalArgumentException("Isolated source requires source-independent UI draws");
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null)
            throw new IllegalStateException("No UI viewport");
        UiDirectTarget target = UiDirectTarget.isolated(destination);
        if (!batcher.prepareSubmissionBorrows())
            throw new IllegalStateException("Isolated source texture pins are not frame-owned");

        compiling = true;
        try {
            UiBatchPlan.Pass pass = compileDirect(batcher, true, batcher.pendingBatchCount(), mc, target);
            boolean submitted = false;
            try {
                if (!pass.drawCommands().isEmpty()) {
                    UiPassExecutor.invalidateCapturedWrites(pass.drawCommands());
                    submitted = true;
                    rhi.drawMeshes(pass.drawCommands());
                }
                pass.executeWork(frame, rhi);
            } finally {
                if (!submitted) closeDraws(pass.drawCommands());
            }
        } finally {
            compiling = false;
        }
    }

    private UiBatchPlan.Pass compileDirect(OrderedUiBatcher batcher, boolean finish,
                                          int orderedBatchCount, Minecraft mc, UiDirectTarget target) {
        GpuTextureView mainColorView = target.primary();
        GpuTextureView secondaryReplayView = target.replay();
        float screenW = target.width();
        float screenH = target.height();
        ArrayList<RhiDrawCommand> draws = drawScratch;
        draws.clear();
        primaryScratch.clear();
        replayScratch.clear();
        primaryScratch.ensureCapacity(orderedBatchCount);
        GpuBufferSlice uiBatch = null;
        int logicalDraws = 0;
        int vertices = 0;
        int indices = 0;

        // Capture-aware execution resets this before replay. Direct compiler lowering has the same
        // lifetime semantics even though these batches do not consume blur resources.
        batcher.resetSharedBlur();
        GlobalScissorState.Snapshot appliedScissor = GlobalScissorState.snapshot();
        ViewportContext viewport = UiNativeClip.compatibleViewport();

        try {
            for (Object entry : batcher.order) {
                if (entry instanceof TextBatch textBatch) {
                    UiClipDecision.View decision = UiClipDecision.choose(clipDecision, textBatch.clipSnapshot,
                            textBatch.scissorSnapshot, appliedScissor, viewport);
                    if (decision.empty()) {
                        CombatantRenderSystem.ui().frameCost().recordEmptyClipSkip();
                        continue;
                    }
                    if (textBatch.isEmpty()) continue;
                    if (target.isolated()) target.requireText(textBatch, appliedScissor);
                    vertices += textBatch.mesh.getVertexCount();
                    indices += textBatch.mesh.getIndicesCount();
                    logicalDraws++;
                    if (decision.exactAnalytic() && matchesScissor(textBatch.scissorSnapshot, appliedScissor)
                            && UiNativeClip.appendText(CombatantRenderSystem.rhi(), textBatch, mainColorView,
                                    secondaryReplayView, appliedScissor, primaryScratch, replayScratch)) continue;
                    int mirrorStart = draws.size();
                    TextRenderSystem.appendGlyphMeshCommand(
                            draws,
                            textBatch.label,
                            textBatch.font,
                            textBatch.mesh,
                            textBatch.pipeline,
                            textBatch.placement,
                            decision.exactAnalytic() ? decision.clip() : UiClipSnapshot.NONE,
                            mainColorView
                    );
                    if (target.isolated()) target.requireOrdinary(draws, mirrorStart);
                    if (textBatch.effectChain.active()) UiSurfaceEffectLowering.apply(draws, mirrorStart, textBatch.effectChain, screenW, screenH);
                    OrderedUiBatcher.mirrorNewDraws(draws, mirrorStart,
                            secondaryReplayView);
                    applyCommandScissor(draws, mirrorStart, decision, mainColorView.getHeight(0));
                    collectOrdinaryDraws();
                    continue;
                }

                DrawBatch batch = (DrawBatch) entry;
                UiClipDecision.View decision = UiClipDecision.choose(clipDecision, batch.clipSnapshot,
                        batch.scissorSnapshot, appliedScissor, viewport);
                if (decision.empty()) {
                    CombatantRenderSystem.ui().frameCost().recordEmptyClipSkip();
                    continue;
                }
                if (batch.rasterBounds.outside(decision, viewport)) {
                    CombatantRenderSystem.ui().frameCost().recordEmptyClipSkip();
                    continue;
                }
                if (batch.mesh.isBuilding()) batch.mesh.end();
                if (batch.mesh.getIndicesCount() <= 0) continue;
                if (target.isolated()) target.requireBatch(batch, pipelineFor(batch, decision), appliedScissor);

                logicalDraws++;
                vertices += batch.mesh.getVertexCount();
                indices += batch.mesh.getIndicesCount();

                if (batch.hasTablePaint()) {
                    UiNativeTablePaint.appendRequired(CombatantRenderSystem.rhi(), batch, mainColorView,
                            secondaryReplayView, appliedScissor, primaryScratch, replayScratch, null, null, decision);
                    continue;
                }
                if (decision.exactAnalytic() && matchesScissor(batch.scissorSnapshot, appliedScissor)
                        && UiNativeClip.appendBatch(CombatantRenderSystem.rhi(), batch, mainColorView,
                                secondaryReplayView, appliedScissor, primaryScratch, replayScratch)) continue;

                UiPbrTextureSets.Binding materialMicro = batch.type.usesMaterialTexture()
                        ? UiPbrTextureSets.resolve(batch.materialMode) : null;
                MeshRenderer builder = MeshRenderer.begin()
                        .attachments(mainColorView, null)
                        .pipeline(pipelineFor(batch, decision))
                        .mesh(batch.mesh);

                if (batch.type.needsUiBatch) {
                    if (uiBatch == null) {
                        UIBatchUniforms.update(screenW, screenH);
                        uiBatch = UIBatchUniforms.get();
                    }
                    builder.uniform("UIBatch", uiBatch);
                }
                if (batch.type == UiBatchDescriptors.MATERIAL_PRIMITIVE
                        || batch.type == UiBatchDescriptors.MATERIAL_TEXTURED_PRIMITIVE) {
                    builder.uniform(UiGlassFrameUniforms.BLOCK_NAME,
                            UiGlassFrameUniforms.update(mc, screenW, screenH));
                    if (batch.type.usesMaterialTexture()) {
                        if (materialMicro != null)
                            materialMicro.bind(builder);
                    }
                }
                if (decision.exactAnalytic()) {
                    builder.analyticClip(decision.clip());
                }
                if (batch.type.usesSampler) {
                    builder.sampler("u_Texture", batch.view, batch.sampler);
                }
                if (batch.type.usesMsdf()) {
                    MsdfTextUniforms.update(batch.msdfPxRange, batch.msdfAtlasWidth, batch.msdfAtlasHeight);
                    builder.uniform("MsdfText", MsdfTextUniforms.get());
                }

                int mirrorStart = draws.size();
                builder.endTo(draws);
                if (target.isolated()) target.requireOrdinary(draws, mirrorStart);
                if (batch.effectChain.active()) UiSurfaceEffectLowering.apply(draws, mirrorStart, batch.effectChain, screenW, screenH);
                OrderedUiBatcher.mirrorNewDraws(draws, mirrorStart,
                        secondaryReplayView);
                applyCommandScissor(draws, mirrorStart, decision, mainColorView.getHeight(0));
                collectOrdinaryDraws();
            }
            int replayStart = primaryScratch.size();
            for (int i = 0; i < replayScratch.size(); i++) primaryScratch.add(replayScratch.get(i));
            int compiledLogicalDraws = logicalDraws;
            int compiledVertices = vertices;
            int compiledIndices = indices;
            return new UiBatchPlan.Pass(
                    "Ui.RhiDrawSequence", orderedBatchCount, primaryScratch, List.of(),
                    UiBatchPlan.TargetAcquisition.EAGER, replayStart,
                    (frame, rhi) -> completeDirect(batcher, finish, orderedBatchCount,
                            compiledLogicalDraws, compiledVertices, compiledIndices)
            );
        } catch (Throwable failure) {
            closeDraws(draws);
            closeDraws(primaryScratch);
            closeDraws(replayScratch);
            throw failure;
        } finally {
            draws.clear();
            primaryScratch.clear();
            replayScratch.clear();
        }
    }

    /**
     * Adjacent direct submissions share one RHI stream. This lets the backend keep the render pass
     * open across facade flush boundaries; completion callbacks still run in their original order.
     */
    private List<UiBatchPlan.Pass> coalesceDirectPasses(ArrayList<UiBatchPlan.Pass> input) {
        if (input.size() < 2) return input;
        ArrayList<UiBatchPlan.Pass> output = coalescedScratch;
        output.ensureCapacity(input.size());
        for (int cursor = 0; cursor < input.size(); ) {
            UiBatchPlan.Pass first = input.get(cursor);
            if (!first.canCoalesceDirect()) {
                output.add(first);
                cursor++;
                continue;
            }

            int end = cursor + 1;
            while (end < input.size()
                    && input.get(end).canCoalesceDirect()) {
                end++;
            }
            if (end == cursor + 1) {
                output.add(first);
                cursor = end;
                continue;
            }

            primaryScratch.clear();
            replayScratch.clear();
            int orderedBatches = 0;
            for (int i = cursor; i < end; i++) {
                UiBatchPlan.Pass pass = input.get(i);
                appendPassDraws(pass, primaryScratch, replayScratch);
                orderedBatches += pass.orderedBatchCount();
            }
            int replayStart = primaryScratch.size();
            for (int i = 0; i < replayScratch.size(); i++) primaryScratch.add(replayScratch.get(i));
            List<UiBatchPlan.Pass> callbacks = List.copyOf(input.subList(cursor, end));
            output.add(new UiBatchPlan.Pass(
                    "Ui.RhiDrawSequence[x" + callbacks.size() + "]",
                    orderedBatches,
                    primaryScratch,
                    mergedTransientTargets(callbacks),
                    UiBatchPlan.TargetAcquisition.EAGER, replayStart,
                    (frame, rhi) -> {
                        for (UiBatchPlan.Pass pass : callbacks) pass.executeWork(frame, rhi);
                    }
            ));
            cursor = end;
        }
        return output;
    }

    private void collectOrdinaryDraws() {
        for (int i = 0; i < drawScratch.size(); i++) {
            RhiDrawCommand command = drawScratch.get(i);
            (command.uiUnderlayReplay ? replayScratch : primaryScratch).add(command);
        }
        drawScratch.clear();
    }

    static void appendPassDraws(UiBatchPlan.Pass pass, List<RhiGraphicsCommand> primary,
                                List<RhiGraphicsCommand> replays) {
        List<? extends RhiGraphicsCommand> draws = pass.drawCommands();
        for (int i = 0; i < pass.replayStart(); i++) primary.add(draws.get(i));
        for (int i = pass.replayStart(); i < draws.size(); i++) replays.add(draws.get(i));
    }

    static boolean matchesScissor(UiScissorSnapshot recorded, GlobalScissorState.Snapshot applied) {
        if (recorded == null || !recorded.active()) return applied == null;
        return applied != null && recorded.x() == applied.x() && recorded.y() == applied.y()
                && recorded.width() == applied.width() && recorded.height() == applied.height();
    }

    private enum OrderedKind {
        ITEMS, MIXED_ITEMS, DIRECT, CAPTURE_AWARE
    }

    /**
     * Classify each ordered stream once. The previous item, mixed-item and direct checks each
     * traversed the same sequence; most ordinary UI submissions reached all three traversals.
     */
    private static OrderedKind classifyOrdered(OrderedUiBatcher batcher) {
        if (batcher == null || batcher.order.isEmpty()) {
            return OrderedKind.CAPTURE_AWARE;
        }
        // The legacy item-only route did not require an active batcher. Preserve that case,
        // while keeping the active guard for mixed-item and direct GPU submissions.
        if (!batcher.active) {
            return batcher.isPureItemBatchOrder() ? OrderedKind.ITEMS : OrderedKind.CAPTURE_AWARE;
        }
        boolean hasItems = false;
        boolean hasDraws = false;
        for (Object entry : batcher.order) {
            if (entry instanceof ItemBatch) {
                hasItems = true;
            } else if (entry instanceof TextBatch) {
                hasDraws = true;
            } else if (entry instanceof DrawBatch batch) {
                if (batch.type.usesBlur()
                        || batch.type.usesPreparedGlass() || batch.type.requiresMaterialScene()
                        || batch.type.usesClimate() || batch.requiresShaderScene()) {
                    return OrderedKind.CAPTURE_AWARE;
                }
                hasDraws = true;
            } else {
                return OrderedKind.CAPTURE_AWARE;
            }
        }
        if (hasItems) return hasDraws ? OrderedKind.MIXED_ITEMS : OrderedKind.ITEMS;
        return hasDraws ? OrderedKind.DIRECT : OrderedKind.CAPTURE_AWARE;
    }

    private UiBatchPlan.Pass captureAwarePass(OrderedUiBatcher batcher,
                                              boolean finish,
                                              int orderedBatchCount,
                                              String reason) {
        String normalizedReason = reason != null && !reason.isBlank() ? reason : "unknown";
        return captureAwarePass(batcher, finish, orderedBatchCount, normalizedReason,
                "Ui.CaptureAwareSequence[" + normalizedReason + "]",
                "ui.compiler.capture_aware." + normalizedReason);
    }

    private UiBatchPlan.Pass captureAwarePass(OrderedUiBatcher batcher,
                                              boolean finish,
                                              int orderedBatchCount,
                                              String normalizedReason,
                                              String label,
                                              String logKey) {
        DebugLog.renderThreadOnChange(
                logKey,
                normalizedReason + "|" + orderedBatchCount,
                "UiPassCompiler capture-aware sequence: reason=%s orderedBatches=%d",
                normalizedReason,
                orderedBatchCount
        );
        return new UiBatchPlan.Pass(
                label,
                orderedBatchCount,
                List.of(),
                transientTargetsFor(batcher),
                UiBatchPlan.TargetAcquisition.ON_DEMAND,
                (frame, rhi) -> batcher.executeCaptureAware(finish)
        );
    }

    static List<TransientTargetDescriptor> mergedTransientTargets(List<UiBatchPlan.Pass> passes) {
        if (passes == null || passes.isEmpty()) return List.of();
        ArrayList<TransientTargetDescriptor> merged = null;
        for (UiBatchPlan.Pass pass : passes) {
            if (pass == null) continue;
            List<TransientTargetDescriptor> targets = pass.transientTargets();
            if (targets == null || targets.isEmpty()) continue;
            if (merged == null) merged = new ArrayList<>(4);
            for (int index = 0; index < targets.size(); index++) {
                TransientTargetDescriptor descriptor = targets.get(index);
                if (!containsLogicalTarget(merged, descriptor)) merged.add(descriptor);
            }
        }
        return merged == null ? List.of() : List.copyOf(merged);
    }

    private static boolean containsLogicalTarget(List<TransientTargetDescriptor> targets,
                                                 TransientTargetDescriptor candidate) {
        for (int index = 0; index < targets.size(); index++) {
            TransientTargetDescriptor existing = targets.get(index);
            if (existing.owner().equals(candidate.owner())
                    && existing.logicalName().equals(candidate.logicalName())) {
                return true;
            }
        }
        return false;
    }

    /** Describes potential frame-live resources; the ordered effect sequence acquires them on demand. */
    private List<TransientTargetDescriptor> transientTargetsFor(OrderedUiBatcher batcher) {
        if (batcher == null || batcher.order.isEmpty()) return List.of();
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.getWindow() == null) return List.of();

        int screenWidth = minecraft.getWindow().getWidth();
        int screenHeight = minecraft.getWindow().getHeight();
        if (screenWidth <= 0 || screenHeight <= 0) return List.of();

        transientPlan.begin(screenWidth, screenHeight);
        boolean needsEffectsTarget = false;
        int spatialBackdropSlots = 0;
        boolean needsMaterialOutput = false;
        boolean needsCapturedScene = false;
        boolean needsCurrentTargetSnapshot = false;
        boolean needsAuxiliaryTargetSnapshot = false;
        boolean needsUiUnderlay = false;
        for (Object entry : batcher.order) {
            if (!(entry instanceof DrawBatch batch)) continue;
            var spatial = batch.backdropRequest.spatialBackdrop();
            if (batch.type.usesBlur() && spatial != null)
                spatialBackdropSlots = Math.max(spatialBackdropSlots, UiContentBlurPass.scratchCount(spatial));
            needsEffectsTarget |= batch.type.usesBlur() && spatial == null;
            // Captured-world reads also reserve scratch for the possible replay-alias copy.
            needsCurrentTargetSnapshot |= batch.type.usesClimate() || batch.requiresShaderScene();
            needsCapturedScene |= batch.requiresShaderCapturedScene();
            if (batch.type.requiresMaterialScene()) {
                needsMaterialOutput = true;
                needsCurrentTargetSnapshot |= batch.materialLightingSource
                        == combatant.client.render.engine.ui.material.UiMaterialLightingSpec.Source.CURRENT_TARGET;
                needsCapturedScene |= batch.materialLightingSource
                        == combatant.client.render.engine.ui.material.UiMaterialLightingSpec.Source.CAPTURED_SCENE;
            }
            needsCapturedScene |= batch.backdropRequest.requiresCapturedScene();
            needsCurrentTargetSnapshot |=
                    (batch.backdropRequest.sceneSource() == combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest.SceneSource.CURRENT_TARGET
                            || batch.backdropRequest.sceneSource() == combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest.SceneSource.STACKED_LENSES)
                            && batch.type.usesPreparedGlass();
            needsAuxiliaryTargetSnapshot |= batch.type.usesPreparedGlass()
                    && batch.backdropRequest.sceneSource() == combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest.SceneSource.STACKED_LENSES;
            boolean independentUnderlayBlur = batch.type.usesPreparedGlass()
                    && batch.backdropRequest.requiresIndependentUnderlayBlur();
            needsCurrentTargetSnapshot |= independentUnderlayBlur;
            needsUiUnderlay |= batch.backdropRequest.requiresUiUnderlayCapture();
            if ((batch.type.usesBlur() && spatial == null)
                    || (batch.type.usesPreparedGlass() && batch.backdropRequest.sceneBlur().enabled())) {
                UiEffectTargets.Domain sceneDomain = independentUnderlayBlur
                        ? UiEffectTargets.Domain.CURRENT_TARGET
                        : batch.backdropRequest.usesUiUnderlayAsScene()
                        ? UiEffectTargets.Domain.UI_UNDERLAY
                        : batch.backdropRequest.requiresCapturedScene()
                        ? UiEffectTargets.Domain.CAPTURED_WORLD
                        : batch.type.usesPreparedGlass()
                                && batch.backdropRequest.sceneSource() == combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest.SceneSource.CURRENT_TARGET
                        ? UiEffectTargets.Domain.CURRENT_TARGET
                        : UiEffectTargets.Domain.SURFACE;
                transientPlan.requireBlur(sceneDomain, batch.blurQuality);
            }
            if (batch.type.usesPreparedGlass()
                    && batch.backdropRequest.uiUnderlayMode() == combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest.UiUnderlayMode.BLUR) {
                transientPlan.requireBlur(UiEffectTargets.Domain.UI_UNDERLAY,
                        batch.backdropRequest.uiBlur().quality());
            }
        }
        if (needsMaterialOutput) transientPlan.require(UiEffectTargets.Attachment.MATERIAL_OUTPUT);
        if (needsEffectsTarget) transientPlan.require(UiEffectTargets.Attachment.EFFECTS);
        if (needsCapturedScene) transientPlan.require(UiEffectTargets.Attachment.CAPTURED_SCENE);
        if (needsCurrentTargetSnapshot) transientPlan.require(UiEffectTargets.Attachment.CURRENT_TARGET_SNAPSHOT);
        if (needsAuxiliaryTargetSnapshot) transientPlan.require(UiEffectTargets.Attachment.AUXILIARY_TARGET_SNAPSHOT);
        if (needsUiUnderlay) transientPlan.require(UiEffectTargets.Attachment.UI_UNDERLAY);
        var planned = transientPlan.finish();
        if (spatialBackdropSlots == 0) return planned;
        var withSpatial = new ArrayList<TransientTargetDescriptor>(planned.size() + spatialBackdropSlots);
        withSpatial.addAll(planned);
        for (int i = 0; i < spatialBackdropSlots; i++)
            withSpatial.add(UiSpatialBackdropPass.descriptor(screenWidth, screenHeight, i));
        return List.copyOf(withSpatial);
    }

    private static int captureAwareMask(OrderedUiBatcher batcher) {
        int mask = 0;
        for (int i = 0, size = batcher.order.size(); i < size; i++) {
            Object entry = batcher.order.get(i);
            if (entry instanceof ItemBatch) {
                mask |= REASON_MIXED_ITEMS;
            } else if (entry instanceof DrawBatch batch) {
                if (batch.type.usesBlur()) mask |= REASON_BLUR;
                if (batch.type.usesPreparedGlass()) mask |= REASON_PREPARED_GLASS;
                if (batch.type.usesClimate()) mask |= REASON_CLIMATE;
                if (batch.requiresShaderScene()) mask |= REASON_SHADER_SCENE;
            } else if (!(entry instanceof TextBatch)) {
                mask |= REASON_UNKNOWN;
            }
        }
        return mask;
    }

    private static void appendReason(StringBuilder target, String reason) {
        if (reason == null) return;
        if (!target.isEmpty()) target.append('+');
        target.append(reason);
    }

    private static void completeDirect(OrderedUiBatcher batcher,
                                       boolean finish,
                                       int orderedBatchCount,
                                       int logicalDraws,
                                       int vertices,
                                       int indices) {
        if (batcher == null || !batcher.active) return;

        batcher.stats().update(
                batcher.active,
                orderedBatchCount,
                logicalDraws,
                vertices,
                indices,
                batcher.poolTotal()
        );
        batcher.stats().addFrame(orderedBatchCount, logicalDraws, vertices, indices);

        if (batcher.hudBackdropContribution) {
            UiBlurResources.backdropContributionsSubmitted();
        }

        batcher.resetOrder();
        if (finish) {
            batcher.resetSharedBlur();
            batcher.active = false;
            batcher.stats().setActive(false);
        }
    }

    private static com.mojang.blaze3d.pipeline.RenderPipeline pipelineFor(DrawBatch batch,
                                                                                   UiClipDecision.View decision) {
        boolean analytic = decision.exactAnalytic();
        if (analytic && !batch.type.supportsAnalyticClip()) {
            throw new IllegalStateException("UI batch " + batch.type
                    + " has no ANALYTIC_CLIP pipeline for clip snapshot " + batch.clipSnapshot.id());
        }
        return batch.type.pipelineFor(analytic);
    }

    private static void applyCommandScissor(List<RhiDrawCommand> draws, int from,
                                            UiClipDecision.View decision, int targetHeight) {
        if (draws == null || decision == null || !decision.scissorOnly() || from >= draws.size()) return;
        if (!decision.hasScissor()) return;
        var scissor = UiNativeClip.nativeScissor(decision.scissorX(), decision.scissorY(),
                decision.scissorWidth(), decision.scissorHeight(), targetHeight);
        if (scissor == null || scissor.empty()) return;
        for (int i = from; i < draws.size(); i++) {
            RhiDrawCommand command = draws.get(i);
            if (command != null) draws.set(i, command.withScissor(scissor));
        }
    }

    private static void closeDraws(List<? extends RhiGraphicsCommand> draws) {
        for (int i = 0; i < draws.size(); i++) {
            RhiGraphicsCommand command = draws.get(i);
            if (command != null && command.mesh() != null) command.mesh().close();
        }
    }
}
