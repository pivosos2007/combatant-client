/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.orbit;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.core.RenderFrameContext;
import combatant.client.render.engine.depth.EntityDepthLayer;
import combatant.client.render.engine.pipeline.postprocess.ScreenEffectPipelines;
import combatant.client.render.engine.postprocess.PostProcessExecutionContext;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.postprocess.PostProcessRegionedPass;
import combatant.client.render.engine.postprocess.PostProcessRenderResult;
import combatant.client.render.engine.postprocess.PostProcessRegister;
import combatant.client.render.engine.postprocess.WorldPostProcessRegion;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.rhi.FullscreenDrawCommand;
import combatant.client.render.engine.rhi.scissor.DrawScissor;
import combatant.client.render.engine.uniform.impl.JumpShockwaveUniforms;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Dedicated black-hole composite for TargetESP Orbit. */
@PostProcessRegister
public final class WorldOrbitGravity implements PostProcessRegionedPass {
    private final Matrix4f inverseViewProjection = new Matrix4f();
    private final Matrix4f viewProjection = new Matrix4f();
    private Request pending;
    private long pendingFrameId = Long.MIN_VALUE;

    public static void submit(Vec3 center,
                              float horizonRadius,
                              float lensRadius,
                              float strength,
                              float phase,
                              int tintArgb,
                              boolean depthTest) {
        PostProcessManager.get(WorldOrbitGravity.class).enqueue(center, horizonRadius, lensRadius, strength, phase, tintArgb, depthTest);
    }

    public static void clear() {
        PostProcessManager.get(WorldOrbitGravity.class).clearPending();
    }

    private synchronized void enqueue(Vec3 center,
                                      float horizonRadius,
                                      float lensRadius,
                                      float strength,
                                      float phase,
                                      int tintArgb,
                                      boolean depthTest) {
        if (center == null || horizonRadius <= 0.001f || lensRadius <= horizonRadius || strength <= 0.0001f) return;
        double extent = lensRadius;
        double minX = center.x - extent;
        double minY = center.y - extent;
        double minZ = center.z - extent;
        double maxX = center.x + extent;
        double maxY = center.y + extent;
        double maxZ = center.z + extent;
        if (!Renderer3D.Culling.isInFrustum(minX, minY, minZ, maxX, maxY, maxZ)
                || !Renderer3D.Culling.isSectionVisible(minX, minY, minZ, maxX, maxY, maxZ)) return;

        long frameId = currentFrameId();
        pendingFrameId = frameId;
        pending = new Request(
                center,
                horizonRadius,
                lensRadius,
                Math.clamp(strength, 0.0f, 1.5f),
                phase,
                tintArgb,
                depthTest
        );
    }

    @Override
    public synchronized boolean isActive() {
        return pending != null && pendingFrameId == currentFrameId();
    }

    @Override
    public int getPriority() {
        return 4;
    }

    @Override
    public Phase getPhase() {
        return Phase.PRE_HAND;
    }

    @Override
    public PostProcessRenderResult renderRegioned(PostProcessExecutionContext execution, boolean allowLocalRegion) {
        Request request = drain();
        if (request == null || execution == null || execution.context() == null
                || execution.source() == null || execution.destination() == null) return PostProcessRenderResult.NONE;
        int width = execution.context().width();
        int height = execution.context().height();
        if (width <= 0 || height <= 0) return PostProcessRenderResult.NONE;

        GpuTextureView depth = request.depthTest()
                ? execution.context().preTranslucentDepth()
                : EntityDepthLayer.depthView();
        if (request.depthTest() && !depthSampleable(depth, width, height)) {
            depth = execution.context().mainDepth();
        }
        if (!depthSampleable(depth, width, height)) return PostProcessRenderResult.NONE;

        var matrices = execution.context().worldMatrices();
        Vec3 camera = matrices != null ? matrices.cameraPosition() : null;
        if (camera == null || !matrices.copyInverseViewProjection(CombatantWorldMatrices.Projection.RENDER, inverseViewProjection)) {
            return PostProcessRenderResult.NONE;
        }
        DrawScissor region = null;
        if (allowLocalRegion && matrices.copyViewProjection(CombatantWorldMatrices.Projection.RENDER, viewProjection)) {
            double extent = request.lensRadius() * 1.02 + 0.05;
            double cx = request.center().x, cy = request.center().y, cz = request.center().z;
            region = WorldPostProcessRegion.project(viewProjection, camera,
                    cx - extent, cy - extent, cz - extent,
                    cx + extent, cy + extent, cz + extent, width, height, 2.0);
            if (region != null && region.empty()) return PostProcessRenderResult.NONE;
            if (WorldPostProcessRegion.coversTarget(region, width, height)) region = null;
        }
        boolean zeroToOneDepth = execution.rhi().capabilities().zeroToOneDepth();

        int tint = request.tintArgb();
        int phaseByte = Math.clamp(Math.round(Mth.frac(request.phase()) * 255.0f), 0, 255);
        int packed = (phaseByte << 24) | (tint & 0x00FFFFFF);
        JumpShockwaveUniforms.update(
                inverseViewProjection,
                request.center().x - camera.x,
                request.center().y - camera.y,
                request.center().z - camera.z,
                request.lensRadius(),
                request.horizonRadius(),
                request.strength(),
                packed,
                true,
                zeroToOneDepth
        );

        GpuSampler linear = PostProcessManager.getSampler();
        GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        execution.rhi().drawFullscreen(
                FullscreenDrawCommand.builder("Combatant orbit gravity")
                        .colorAttachment(execution.destination())
                        .pipeline(ScreenEffectPipelines.POSTPROCESS_ORBIT_GRAVITY)
                        .uniform("JumpShockwave", JumpShockwaveUniforms.get())
                        .sampler("u_Texture", execution.source(), linear)
                        .sampler("u_Depth", depth, nearest)
                        .scissor(region)
                        .build()
        );
        return region != null ? PostProcessRenderResult.region(region) : PostProcessRenderResult.FULL;
    }

    private synchronized Request drain() {
        long frameId = currentFrameId();
        if (pendingFrameId != frameId || pending == null) {
            pending = null;
            pendingFrameId = frameId;
            return null;
        }
        Request out = pending;
        pending = null;
        return out;
    }

    private synchronized void clearPending() {
        pending = null;
        pendingFrameId = Long.MIN_VALUE;
    }

    private static long currentFrameId() {
        RenderFrameContext context = CombatantRenderSystem.currentContext();
        return context != null ? context.frameId() : CombatantRenderSystem.resources().frameId();
    }

    private record Request(Vec3 center,
                           float horizonRadius,
                           float lensRadius,
                           float strength,
                           float phase,
                           int tintArgb,
                           boolean depthTest) {
    }

    private static boolean depthSampleable(GpuTextureView depth, int width, int height) {
        return depth != null && depth.getWidth(0) == width && depth.getHeight(0) == height;
    }
}
