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
import combatant.client.render.engine.pipeline.postprocess.CopyPipelines;
import combatant.client.render.engine.postprocess.graph.PostProcessGraph;
import combatant.client.render.engine.profiler.RenderCostProfiler;
import combatant.client.render.engine.renderer.FullScreenRenderer;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.rhi.FullscreenDrawCommand;
import combatant.client.runtime.RuntimeGate;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;

public enum PostProcessManager {
    ;
    private static final PostProcessGraph GRAPH = new PostProcessGraph();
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

    public static void registerOwner(Object owner) {
        List<PostProcessPass> owned = new ArrayList<>();
        if (owner instanceof PostProcessPass pass) owned.add(pass);
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (!field.isAnnotationPresent(PostProcessRegister.class)) continue;
                if (Modifier.isStatic(field.getModifiers()) || !PostProcessPass.class.isAssignableFrom(field.getType())) {
                    throw new IllegalStateException("Invalid owned post-process field: " + field);
                }
                try {
                    field.setAccessible(true);
                    PostProcessPass pass = (PostProcessPass) field.get(owner);
                    if (pass == null) throw new IllegalStateException("Null owned post-process field: " + field);
                    owned.add(pass);
                } catch (IllegalAccessException error) {
                    throw new IllegalStateException("Cannot access owned post-process field: " + field, error);
                }
            }
        }
        owned.forEach(PostProcessManager::register);
    }

    public static void register(PostProcessPass pass) {
        GRAPH.add(pass);
    }

    public static void renderAll(PostProcessPass.Phase phase, float tickDelta) {
        renderSelected(phase, tickDelta, pass -> phase != PostProcessPass.Phase.PRE_HAND
                || !combatant.client.render.engine.world.EarlyShockwavePass.renderedThisFrame()
                || !combatant.client.render.engine.world.EarlyShockwavePass.isShockwave(pass));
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
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gameRenderer == null
                || (targetOverride == null && mc.gameRenderer.mainRenderTarget() == null)) return false;

        FullScreenRenderer.ensureInit();
        ensureSampler();

        var mv = RenderSystem.getModelViewStack();
        Matrix4f previousProjection = MeshRenderer.projection();
        GpuBufferSlice previousProjectionBuffer = RenderSystem.getProjectionMatrixBuffer();
        ProjectionType previousProjectionType = RenderSystem.getProjectionType();
        boolean previousRendering3D = RenderState.rendering3D;
        mv.pushMatrix();
        mv.identity();
        MeshRenderer.setProjection(new Matrix4f().identity());
        RenderState.rendering3D = false;

        try {
            return GRAPH.execute(
                    phase,
                    tickDelta,
                    CombatantRenderSystem.rhi(),
                    PostProcessManager::copy,
                    selector, targetOverride
            );
        } finally {
            MeshRenderer.setProjection(previousProjection);
            if (previousProjectionBuffer != null && previousProjectionType != null) {
                RenderSystem.setProjectionMatrix(previousProjectionBuffer, previousProjectionType);
            }
            RenderState.rendering3D = previousRendering3D;
            mv.popMatrix();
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
        try (RenderCostProfiler.Scope ignored = RenderCostProfiler.postPass("copy")) {
            if (src == null || dst == null || src == dst) return;
            if (CombatantRenderSystem.rhi().textureBlitter().copyFast(src, dst)) {
                return;
            }

            ensureSampler();
            CombatantRenderSystem.rhi().drawFullscreen(
                    FullscreenDrawCommand.builder("Combatant PostProcess Copy")
                            .colorAttachment(dst)
                            .pipeline(dst.texture().getFormat() == com.mojang.renderpearl.api.GpuFormat.RGBA16_FLOAT
                                    ? CopyPipelines.POSTPROCESS_COPY_HDR
                                    : CopyPipelines.POSTPROCESS_COPY)
                            .sampler("u_Texture", src, sampler)
                            .build()
            );
            CombatantRenderSystem.rhi().stats().textureShaderCopy();
        }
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
