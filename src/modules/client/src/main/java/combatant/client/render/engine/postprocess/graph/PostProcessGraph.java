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
import combatant.client.render.engine.rhi.CombatantRhi;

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
    private final ArrayList<PostProcessPass> activeScratch = new ArrayList<>();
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
        List<PostProcessPass> activePasses = ownsScratch ? activeScratch : new ArrayList<>();
        if (ownsScratch) {
            collectingActive = true;
            activePasses.clear();
        }
        try {
            for (PostProcessPass pass : passes) {
                if (pass.getPhase() == phase && selector.test(pass) && pass.isActive()) activePasses.add(pass);
            }
            if (activePasses.isEmpty()) {
                resources.releaseUnusedHdr();
                return false;
            }

            {
                RenderTarget target = targetOverride != null ? targetOverride
                        : net.minecraft.client.Minecraft.getInstance().gameRenderer.mainRenderTarget();
                var colorFormat = target.getColorTexture().getFormat();
                boolean preferStorageTargets = false;
                for (int i = 0, count = activePasses.size(); i < count; i++) {
                    PostProcessPass pass = activePasses.get(i);
                    if (pass.prefersStorageOutput(rhi) && pass.supportsStorageFormat(colorFormat)) {
                        preferStorageTargets = true;
                        break;
                    }
                }
                if (!resources.prepare(phase, tickDelta, rhi, preferStorageTargets, targetOverride)) return false;

                GpuTextureView mainColor = resources.mainColor();
                GpuTextureView source = resources.currentSource();
                if (mainColor == null || source == null) return false;

                // Resolving the full scene is mandatory before any sampler2D/compute post pass.
                // The reverse direction (1x -> Nx) is a fullscreen draw, not a framebuffer blit.
                if (resources.multisampledMain()) {
                    if (!resources.resolveMultisampledSource(rhi)) return false;
                } else {
                    copy.copy(mainColor, source);
                }
                resources.resetPingPong();

                boolean anyApplied = false;
                for (int i = 0, count = activePasses.size(); i < count; i++) {
                    PostProcessPass pass = activePasses.get(i);
                    boolean applied = pass.render(new PostProcessExecutionContext(
                            resources.context(),
                            rhi,
                            resources.currentSource(),
                            resources.currentDestination(),
                            pass.supportsStorageFormat(colorFormat) ? resources.currentSourceStorage() : null,
                            pass.supportsStorageFormat(colorFormat) ? resources.currentDestinationStorage() : null
                    ));
                    if (applied) {
                        anyApplied = true;
                        resources.advancePingPong();
                    }
                }

                if (!anyApplied) return false;
                GpuTextureView finalColor = resources.finalColor();
                if (finalColor != null) copy.copy(finalColor, mainColor);
                return true;
            }
        } finally {
            if (ownsScratch) {
                activeScratch.clear();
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

    @Override
    public void close() {
        resources.close();
    }

    @FunctionalInterface
    public interface GraphCopy {
        void copy(GpuTextureView src, GpuTextureView dst);
    }
}
