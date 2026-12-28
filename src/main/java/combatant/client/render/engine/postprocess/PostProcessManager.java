/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderParticipant;
import combatant.client.runtime.OwnerScope;
import combatant.client.render.engine.pipeline.postprocess.CopyPipelines;
import combatant.client.render.engine.postprocess.graph.PostProcessGraph;
import combatant.client.render.engine.renderer.FullScreenRenderer;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.FullscreenDrawCommand;
import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import combatant.client.runtime.RuntimeGate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;

public enum PostProcessManager {
    ;
    private static final Predicate<PostProcessPass> PRE_HAND_SELECTOR = pass ->
            !combatant.client.render.engine.world.EarlyShockwavePass.renderedThisFrame()
                    || !combatant.client.render.engine.world.EarlyShockwavePass.isShockwave(pass);
    private static final Predicate<PostProcessPass> ALL_PASSES_SELECTOR = pass -> true;
    private static final PostProcessGraph GRAPH = new PostProcessGraph();
    private static final Matrix4f IDENTITY_PROJECTION = new Matrix4f();
    private static final ThreadLocal<ProjectionSave> PROJECTION_SAVE = ThreadLocal.withInitial(ProjectionSave::new);
    private static final PostProcessGraph.GraphCopy GRAPH_COPY = new PostProcessGraph.GraphCopy() {
        @Override
        public void copy(GpuTextureView src, GpuTextureView dst) {
            PostProcessManager.copy(src, dst);
        }

        @Override
        public void copyRegion(GpuTextureView src, GpuTextureView dst, NativeDrawScissor region) {
            PostProcessManager.copyRegion(src, dst, region);
        }
    };
    private static GpuSampler sampler;

    private static volatile Map<Class<? extends PostProcessPass>, PostProcessPass> standalonePasses;

    public static synchronized void initialize() {
        if (standalonePasses != null) return;
        var discovered = PostProcessAutoLoader.load();
        discovered.values().forEach(PostProcessManager::register);
        standalonePasses = Map.copyOf(discovered);
    }

    public static <T extends PostProcessPass> T get(Class<T> type) {
        var passes = standalonePasses;
        if (passes == null) {
            initialize();
            passes = standalonePasses;
        }
        PostProcessPass pass = passes.get(type);
        if (pass == null) throw new IllegalArgumentException("Unregistered post-process pass: " + type.getName());
        return type.cast(pass);
    }

    public interface Owner extends RenderParticipant {
        List<PostProcessPass> postProcessPasses();
    }

    public static void registerOwner(OwnerScope owner, Owner participant) {
        owner.requireOpen();
        for (PostProcessPass pass : participant.postProcessPasses()) {
            java.util.Objects.requireNonNull(pass);
            if (!GRAPH.add(pass)) {
                throw new IllegalStateException("Duplicate owned post-process pass: " + pass.getClass().getName());
            }
            owner.own(() -> {
                if (GRAPH.remove(pass)) CombatantRenderSystem.releasePostProcessResources(pass);
            });
        }
    }

    public static void register(PostProcessPass pass) {
        GRAPH.add(pass);
    }

    /** Compiles lazy compute pipelines of all registered post-process owners. */
    public static void prewarmAll(CombatantRhi rhi) {
        GRAPH.prewarm(rhi);
    }

    public static void renderAll(PostProcessPass.Phase phase, float tickDelta) {
        renderSelected(phase, tickDelta, phase == PostProcessPass.Phase.PRE_HAND ? PRE_HAND_SELECTOR : ALL_PASSES_SELECTOR);
    }

    /**
     * Runs an isolated subset of a phase. Preview scenes use this to reuse a feature's
     * real compositor without pulling unrelated world post effects into the preview framebuffer.
     */
    public static void renderSelected(PostProcessPass.Phase phase,
                                      float tickDelta,
                                      Predicate<? super PostProcessPass> selector) {
        renderSelectedOn(phase, tickDelta, selector, null);
    }

    public static boolean renderSelectedOn(PostProcessPass.Phase phase, float tickDelta,
                                            Predicate<? super PostProcessPass> selector,
                                            com.mojang.blaze3d.pipeline.RenderTarget targetOverride) {
        if (!RuntimeGate.canRunRender() || selector == null) return false;
        if (!GRAPH.hasActivePass(phase, selector)) {
            GRAPH.releaseUnusedHdr();
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gameRenderer == null
                || (targetOverride == null && mc.gameRenderer.mainRenderTarget() == null)) return false;

        FullScreenRenderer.ensureInit();
        ensureSampler();

        var mv = RenderSystem.getModelViewStack();
        ProjectionSave projectionSave = PROJECTION_SAVE.get();
        Matrix4f previousProjection = projectionSave.push();
        MeshRenderer.copyProjection(previousProjection);
        GpuBufferSlice previousProjectionBuffer = RenderSystem.getProjectionMatrixBuffer();
        ProjectionType previousProjectionType = RenderSystem.getProjectionType();
        boolean previousRendering3D = RenderState.rendering3D;
        mv.pushMatrix();
        mv.identity();
        MeshRenderer.setProjection(IDENTITY_PROJECTION);
        RenderState.rendering3D = false;

        try {
            return GRAPH.execute(
                    phase,
                    tickDelta,
                    CombatantRenderSystem.rhi(),
                    GRAPH_COPY,
                    selector, targetOverride
            );
        } finally {
            MeshRenderer.setProjection(previousProjection);
            projectionSave.pop();
            if (previousProjectionBuffer != null && previousProjectionType != null) {
                RenderSystem.setProjectionMatrix(previousProjectionBuffer, previousProjectionType);
            }
            RenderState.rendering3D = previousRendering3D;
            mv.popMatrix();
        }
    }

    static final class ProjectionSave {
        private final ArrayList<Matrix4f> slots = new ArrayList<>();
        private int depth;

        Matrix4f push() {
            if (depth == slots.size()) slots.add(new Matrix4f());
            return slots.get(depth++);
        }

        Matrix4f top() {
            if (depth <= 0) throw new IllegalStateException("No saved projection");
            return slots.get(depth - 1);
        }

        void pop() {
            if (depth > 0) depth--;
        }
    }

    private static void ensureSampler() {
        if (sampler != null) return;
        sampler = RenderSystem.getDevice().createSampler(
                AddressMode.CLAMP_TO_EDGE,
                AddressMode.CLAMP_TO_EDGE,
                FilterMode.LINEAR,
                FilterMode.LINEAR,
                1,
                OptionalDouble.empty()
        );
    }

    public static GpuSampler getSampler() {
        ensureSampler();
        return sampler;
    }

    public static void copy(GpuTextureView src, GpuTextureView dst) {
        if (src == null || dst == null || src == dst) return;
        if (CombatantRenderSystem.rhi().textureBlitter().copyFast(src, dst)) {
            return;
        }
        drawCopy(src, dst, null);
    }

    public static void copyRegion(GpuTextureView src, GpuTextureView dst, NativeDrawScissor region) {
        if (src == null || dst == null || src == dst || region == null || region.empty()) return;
        drawCopy(src, dst, region);
    }

    private static void drawCopy(GpuTextureView src, GpuTextureView dst, NativeDrawScissor region) {
        ensureSampler();
        CombatantRenderSystem.rhi().drawFullscreen(
                FullscreenDrawCommand.builder("Combatant PostProcess Copy")
                        .colorAttachment(dst)
                        .pipeline(dst.texture().getFormat() == com.mojang.renderpearl.api.GpuFormat.RGBA16_FLOAT
                                ? CopyPipelines.POSTPROCESS_COPY_HDR
                                : CopyPipelines.POSTPROCESS_COPY)
                        .sampler("u_Texture", src, sampler)
                        .scissor(region)
                        .build()
        );
        CombatantRenderSystem.rhi().stats().textureShaderCopy();
    }

    public static void releaseBackendResources(combatant.client.render.engine.rhi.CombatantRhi owner) {
        GRAPH.releaseBackendResources(owner);
        invalidateBackendObjects();
    }

    /** Backend-generation boundary for Blaze3D objects that are not owned by the graph itself. */
    public static void invalidateBackendObjects() {
        GpuSampler previous = sampler;
        sampler = null;
        if (previous != null) {
            try {
                previous.close();
            } catch (Throwable ignored) {
                // The owning backend may already be tearing down. Never keep the stale handle.
            }
        }
    }

    public static void shutdownForRuntime() {
        GRAPH.close();
        invalidateBackendObjects();
    }
}
