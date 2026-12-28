/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess.graph;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.pipeline.RenderTarget;
import org.jetbrains.annotations.Nullable;
import combatant.client.render.engine.postprocess.PostProcessBackendResourceOwner;
import combatant.client.render.engine.postprocess.PostProcessExecutionContext;
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.postprocess.PostProcessRegionedPass;
import combatant.client.render.engine.postprocess.PostProcessRenderResult;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import combatant.client.render.engine.rhi.shader.RhiStorageImage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/** Ordered ping-pong executor for registered post-process passes. */
public final class PostProcessGraph implements AutoCloseable {
    private static final Comparator<PostProcessPass> PASS_COMPARATOR = Comparator
            .comparingInt(PostProcessPass::getPriority)
            .thenComparing(passEntry -> passEntry.getClass().getName());
    private static final Predicate<PostProcessPass> ALL_PASSES = pass -> true;
    private final CopyOnWriteArrayList<PostProcessPass> passes = new CopyOnWriteArrayList<>();
    private final PostProcessGraphResources resources = new PostProcessGraphResources();
    private final ExecutionScratch scratch = new ExecutionScratch();
    private boolean collectingActive;

    public synchronized boolean add(PostProcessPass pass) {
        if (pass == null) return false;
        for (PostProcessPass existing : passes) {
            if (existing == pass) return false;
        }
        int index = 0;
        while (index < passes.size() && PASS_COMPARATOR.compare(passes.get(index), pass) <= 0) {
            index++;
        }
        passes.add(index, pass);
        return true;
    }

    public synchronized boolean remove(PostProcessPass pass) {
        for (int i = 0; i < passes.size(); i++) {
            if (passes.get(i) == pass) {
                passes.remove(i);
                return true;
            }
        }
        return false;
    }

    public boolean hasActivePass(PostProcessPass.Phase phase, Predicate<? super PostProcessPass> selector) {
        if (selector == null) return false;
        for (PostProcessPass pass : passes) {
            if (pass.getPhase() == phase && selector.test(pass) && pass.isActive()) return true;
        }
        return false;
    }

    public void releaseUnusedHdr() {
        resources.releaseUnusedHdr();
    }

    public boolean execute(PostProcessPass.Phase phase,
                           float tickDelta,
                           CombatantRhi rhi,
                           GraphCopy copy) {
        return execute(phase, tickDelta, rhi, copy, ALL_PASSES, null);
    }

    public boolean execute(PostProcessPass.Phase phase,
                           float tickDelta,
                           CombatantRhi rhi,
                           GraphCopy copy,
                           Predicate<? super PostProcessPass> selector) {
        return execute(phase, tickDelta, rhi, copy, selector, null);
    }

    public boolean execute(PostProcessPass.Phase phase, float tickDelta, CombatantRhi rhi,
                           GraphCopy copy, Predicate<? super PostProcessPass> selector,
                           @Nullable RenderTarget targetOverride) {
        boolean ownsScratch = !collectingActive;
        ExecutionScratch executionScratch = ownsScratch ? scratch : new ExecutionScratch();
        List<PostProcessPass> activePasses = executionScratch.activePasses;
        if (ownsScratch) collectingActive = true;
        try {
            collectActivePasses(passes, phase, selector, activePasses);
            if (activePasses.isEmpty()) {
                resources.releaseUnusedHdr();
                return false;
            }

            RenderTarget target = targetOverride != null ? targetOverride
                    : net.minecraft.client.Minecraft.getInstance().gameRenderer.mainRenderTarget();
            if (target == null || target.getColorTexture() == null || target.getColorTextureView() == null) {
                return false;
            }
            var colorFormat = target.getColorTexture().getFormat();
            int passCount = activePasses.size();
            boolean[] storageOutputs = executionScratch.storageOutputs(passCount);
            boolean preferStorageTargets = false;
            for (int i = 0; i < passCount; i++) {
                boolean storage = PostProcessTransferPolicy.usesStorageOutput(activePasses.get(i), rhi, colorFormat);
                storageOutputs[i] = storage;
                preferStorageTargets |= storage;
            }
            if (!resources.prepare(phase, tickDelta, rhi, preferStorageTargets, targetOverride)) return false;

            resources.resetPingPong();
            GpuTextureView mainColor = resources.mainColor();
            GpuTextureView source = resources.currentSource();
            if (mainColor == null || source == null) return false;

            // The scene target is sampled directly when legal; otherwise copy it into the ping target.
            if (!resources.usesDirectMainSource()) {
                copy.copy(mainColor, source);
            }

            boolean anyApplied = false;
            boolean resultInMain = false;
            for (int i = 0; i < passCount; i++) {
                PostProcessPass pass = activePasses.get(i);
                GpuTextureView passSource = resources.currentSource();
                GpuTextureView destination = resources.currentDestination();
                RhiStorageImage sourceStorage = storageOutputs[i] ? resources.currentSourceStorage() : null;
                RhiStorageImage destinationStorage = storageOutputs[i] ? resources.currentDestinationStorage() : null;
                boolean regionalPass = pass instanceof PostProcessRegionedPass;
                boolean redirectToMain = !regionalPass && PostProcessTransferPolicy.shouldRedirectDestination(
                        i, passCount, destinationStorage != null,
                        mainColor, passSource);
                if (redirectToMain) destination = mainColor;
                PostProcessExecutionContext execution = new PostProcessExecutionContext(
                        resources.context(),
                        rhi,
                        passSource,
                        destination,
                        sourceStorage,
                        destinationStorage
                );
                PostProcessRenderResult result;
                boolean localAllowed = i == passCount - 1;
                if (pass instanceof PostProcessRegionedPass regionedPass) {
                    result = regionedPass.renderRegioned(execution, localAllowed);
                } else {
                    result = pass.render(execution) ? PostProcessRenderResult.FULL : PostProcessRenderResult.NONE;
                }
                if (!result.applied()) continue;
                if (result.region() != null) {
                    if (result.region().empty()) continue;
                    if (!localAllowed) {
                        throw new IllegalStateException("Local post-process region requires a final pass: "
                                + pass.getClass().getName());
                    }
                    if (!combatant.client.render.engine.rhi.RhiColorReplay.sharesTexture(passSource, mainColor)) {
                        copy.copy(passSource, mainColor);
                    }
                    copy.copyRegion(destination, mainColor, result.region());
                    anyApplied = true;
                    resultInMain = true;
                    continue;
                }
                anyApplied = true;
                if (redirectToMain) {
                    resultInMain = true;
                } else {
                    resources.advancePingPong();
                }
            }

            if (!anyApplied) return false;
            GpuTextureView finalColor = resources.finalColor();
            if (PostProcessTransferPolicy.shouldCopyFinalColor(resultInMain, finalColor, mainColor)) {
                copy.copy(finalColor, mainColor);
            }
            return true;
        } finally {
            if (ownsScratch) {
                activePasses.clear();
                collectingActive = false;
            }
        }
    }

    public void releaseBackendResources(CombatantRhi owner) {
        resources.releaseBackendResources(owner);
        for (PostProcessPass pass : passes) {
            if (pass instanceof PostProcessBackendResourceOwner resourceOwner) {
                resourceOwner.releaseBackendResources(owner);
            }
        }
    }

    /** Compiles every registered pass's lazy compute pipeline without dispatching work. */
    public void prewarm(CombatantRhi rhi) {
        if (rhi == null) return;
        for (PostProcessPass pass : passes) {
            try {
                pass.prewarm(rhi);
            } catch (RuntimeException | LinkageError failure) {
                combatant.client.util.logging.DebugLog.warnOnce(
                        "prewarm-postprocess:" + pass.getClass().getName(),
                        "Post-process prewarm failed for %s", pass.getClass().getName(), failure);
            }
        }
    }

    @Override
    public void close() {
        resources.close();
        scratch.activePasses.clear();
        scratch.storageOutputs = new boolean[0];
    }

    static void collectActivePasses(Iterable<PostProcessPass> passes,
                                    PostProcessPass.Phase phase,
                                    Predicate<? super PostProcessPass> selector,
                                    List<PostProcessPass> out) {
        out.clear();
        for (PostProcessPass pass : passes) {
            if (pass.getPhase() == phase && selector.test(pass) && pass.isActive()) out.add(pass);
        }
    }

    static final class ExecutionScratch {
        final ArrayList<PostProcessPass> activePasses = new ArrayList<>();
        boolean[] storageOutputs = new boolean[8];

        boolean[] storageOutputs(int count) {
            if (storageOutputs.length < count) {
                storageOutputs = new boolean[Math.max(count, storageOutputs.length * 2)];
            }
            return storageOutputs;
        }
    }

    public interface GraphCopy {
        void copy(GpuTextureView src, GpuTextureView dst);

        void copyRegion(GpuTextureView src, GpuTextureView dst, NativeDrawScissor region);
    }
}
