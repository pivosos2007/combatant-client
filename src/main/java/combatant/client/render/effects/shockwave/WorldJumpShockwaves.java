/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.shockwave;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.core.RenderFrameContext;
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
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

@PostProcessRegister
public final class WorldJumpShockwaves implements PostProcessRegionedPass {
    private final Matrix4f inverseViewProjection = new Matrix4f();
    private final Matrix4f viewProjection = new Matrix4f();
    private static final int MAX_SHOCKWAVES = 12;
    private static final String OWNER = "WorldJumpShockwaves";
    private static final String TEMP_A = "combatant-jump-shockwave-a";
    private static final String TEMP_B = "combatant-jump-shockwave-b";

    private final ShockwaveTargetCache tempTargets = new ShockwaveTargetCache(OWNER, TEMP_A, TEMP_B);
    private ArrayList<Request> pending = new ArrayList<>();
    private ArrayList<Request> active = new ArrayList<>();
    private final ArrayList<Request> valid = new ArrayList<>();
    private DistortionRippleBatch rippleBatch;
    private RiftBatch riftBatch;
    private long pendingFrameId = Long.MIN_VALUE;

    public static void submit(Vec3 center,
                              float radius,
                              float thickness,
                              int argb,
                              float strength,
                              boolean depthTest) {
        PostProcessManager.get(WorldJumpShockwaves.class).enqueue(center, radius, thickness, argb, strength, depthTest);
    }

    public static void submitRipples(List<DistortionRippleBatch.Ripple> ripples,
                                     DistortionRippleBatch.Settings settings) {
        PostProcessManager.get(WorldJumpShockwaves.class).enqueueRipples(ripples, settings);
    }

    private synchronized void enqueueRipples(List<DistortionRippleBatch.Ripple> ripples,
                                              DistortionRippleBatch.Settings settings) {
        pendingFrameId = currentFrameId();
        pending.clear();
        riftBatch = null;
        rippleBatch = ripples.isEmpty() ? null : new DistortionRippleBatch(ripples, settings);
    }

    public static void submitRifts(List<RiftBatch.Rift> rifts, RiftBatch.Settings settings) {
        PostProcessManager.get(WorldJumpShockwaves.class).enqueueRifts(rifts, settings);
    }

    private synchronized void enqueueRifts(List<RiftBatch.Rift> rifts, RiftBatch.Settings settings) {
        pendingFrameId = currentFrameId();
        pending.clear();
        rippleBatch = null;
        riftBatch = rifts.isEmpty() ? null : new RiftBatch(rifts, settings);
    }

    public static void clear() {
        PostProcessManager.get(WorldJumpShockwaves.class).clearPending();
    }

    private synchronized void enqueue(Vec3 center,
                                      float radius,
                                      float thickness,
                                      int argb,
                                      float strength,
                                      boolean depthTest) {
        if (center == null || radius <= 0.001f || thickness <= 0.0001f || strength <= 0.0001f) return;

        float extent = radius + thickness;
        double minX = center.x - extent;
        double minZ = center.z - extent;
        double maxX = center.x + extent;
        double maxZ = center.z + extent;
        if (!Renderer3D.Culling.isInFrustum(minX, center.y - 0.08, minZ,
                maxX, center.y + 0.08, maxZ)) return;

        long frameId = currentFrameId();
        if (pendingFrameId != frameId) {
            pending.clear();
            rippleBatch = null;
            pendingFrameId = frameId;
        }
        rippleBatch = null;
        riftBatch = null;
        if (pending.size() >= MAX_SHOCKWAVES) return;
        pending.add(new Request(
                center,
                Math.max(0.001f, radius),
                Math.max(0.0001f, thickness),
                argb,
                Math.max(0.0f, strength),
                depthTest
        ));
    }

    @Override
    public synchronized boolean isActive() {
        return (!pending.isEmpty() || rippleBatch != null || riftBatch != null) && pendingFrameId == currentFrameId();
    }

    @Override
    public int getPriority() {
        return 1;
    }

    @Override
    public Phase getPhase() {
        return Phase.PRE_HAND;
    }

    @Override
    public PostProcessRenderResult renderRegioned(PostProcessExecutionContext execution, boolean allowLocalRegion) {
        if (execution == null || execution.context() == null || execution.source() == null || execution.destination() == null) {
            clearPending();
            return PostProcessRenderResult.NONE;
        }

        RiftBatch rifts = drainRifts();
        if (rifts != null) {
            return rifts.renderRegioned(execution, allowLocalRegion);
        }
        DistortionRippleBatch batch = drainRipples();
        if (batch != null) {
            return batch.renderRegioned(execution, allowLocalRegion);
        }
        List<Request> requests = drain();
        if (requests.isEmpty()) return PostProcessRenderResult.NONE;
        try {
            GpuTextureView depth = execution.context().mainDepth();
            boolean depthUsable = depthSampleable(depth, execution.context().width(), execution.context().height());
            if (!depthUsable) {
                depth = execution.context().preTranslucentDepth();
                depthUsable = depthSampleable(depth, execution.context().width(), execution.context().height());
            }

            valid.clear();
            for (Request request : requests) {
                if (!request.depthTest() || depthUsable) valid.add(request);
            }
            if (valid.isEmpty()) return PostProcessRenderResult.NONE;

            var matrices = execution.context().worldMatrices();
            Vec3 camera = matrices != null ? matrices.cameraPosition() : null;
            if (camera == null || !matrices.copyInverseViewProjection(CombatantWorldMatrices.Projection.RENDER, inverseViewProjection)) {
                return PostProcessRenderResult.NONE;
            }
            int width = execution.context().width();
            int height = execution.context().height();
            DrawScissor region = null;
            if (allowLocalRegion && valid.size() == 1
                    && matrices.copyViewProjection(CombatantWorldMatrices.Projection.RENDER, viewProjection)) {
                Request request = valid.getFirst();
                double extent = (double) request.radius() + request.thickness() + 0.5;
                double cx = request.center().x, cy = request.center().y, cz = request.center().z;
                region = WorldPostProcessRegion.project(viewProjection, camera,
                        cx - extent, cy - 0.05, cz - extent,
                        cx + extent, cy + 0.05, cz + extent, width, height, 2.0);
                if (region != null && region.empty()) return PostProcessRenderResult.NONE;
                if (WorldPostProcessRegion.coversTarget(region, width, height)) region = null;
            }

            TextureTarget tempA = null;
            TextureTarget tempB = null;
            if (valid.size() > 1) {
                GpuFormat format = execution.source().texture().getFormat();
                tempA = CombatantRenderSystem.resources().frameTransient(
                        tempTargets.descriptor(false, width, height, format));
                if (valid.size() > 2) {
                    tempB = CombatantRenderSystem.resources().frameTransient(
                            tempTargets.descriptor(true, width, height, format));
                }
                if (tempA == null || tempA.getColorTextureView() == null) return PostProcessRenderResult.NONE;
                if (valid.size() > 2 && (tempB == null || tempB.getColorTextureView() == null)) {
                    return PostProcessRenderResult.NONE;
                }
            }

            GpuSampler linear = PostProcessManager.getSampler();
            GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            GpuTextureView source = execution.source();
            boolean zeroToOneDepth = execution.rhi().capabilities().zeroToOneDepth();

            for (int i = 0; i < valid.size(); i++) {
                Request request = valid.get(i);
                boolean last = i == valid.size() - 1;
                GpuTextureView destination;
                if (last) {
                    destination = execution.destination();
                } else if ((i & 1) == 0) {
                    destination = tempA.getColorTextureView();
                } else {
                    destination = tempB != null ? tempB.getColorTextureView() : tempA.getColorTextureView();
                }

                boolean useDepth = request.depthTest() && depthUsable;
                JumpShockwaveUniforms.update(
                        inverseViewProjection,
                        request.center().x - camera.x,
                        request.center().y - camera.y,
                        request.center().z - camera.z,
                        request.radius(),
                        request.thickness(),
                        request.strength(),
                        request.argb(),
                        useDepth,
                        zeroToOneDepth
                );

                execution.rhi().drawFullscreen(
                        FullscreenDrawCommand.builder("Combatant jump shockwave")
                                .colorAttachment(destination)
                                .pipeline(destination.texture().getFormat() == GpuFormat.RGBA16_FLOAT
                                        ? ScreenEffectPipelines.POSTPROCESS_JUMP_SHOCKWAVE_HDR
                                        : ScreenEffectPipelines.POSTPROCESS_JUMP_SHOCKWAVE)
                                .uniform("JumpShockwave", JumpShockwaveUniforms.get())
                                .sampler("u_Texture", source, linear)
                                .sampler("u_Depth", useDepth ? depth : source, nearest)
                                .scissor(region)
                                .build()
                );
                source = destination;
            }
            return region != null ? PostProcessRenderResult.region(region) : PostProcessRenderResult.FULL;
        } finally {
            valid.clear();
            requests.clear();
        }
    }

    private synchronized RiftBatch drainRifts() {
        RiftBatch batch = pendingFrameId == currentFrameId() ? riftBatch : null;
        riftBatch = null;
        return batch;
    }

    private synchronized DistortionRippleBatch drainRipples() {
        DistortionRippleBatch batch = pendingFrameId == currentFrameId() ? rippleBatch : null;
        rippleBatch = null;
        return batch;
    }

    private synchronized List<Request> drain() {
        long frameId = currentFrameId();
        if (pendingFrameId != frameId || pending.isEmpty()) {
            pending.clear();
            rippleBatch = null;
            pendingFrameId = frameId;
            active.clear();
            return active;
        }
        active.clear();
        ArrayList<Request> consumed = active;
        active = pending;
        pending = consumed;
        return active;
    }

    private synchronized void clearPending() {
        pending.clear();
        active.clear();
        rippleBatch = null;
        riftBatch = null;
        pendingFrameId = Long.MIN_VALUE;
    }

    static boolean depthSampleable(GpuTextureView depth, int width, int height) {
        return depth != null && depth.getWidth(0) == width && depth.getHeight(0) == height;
    }

    private static long currentFrameId() {
        RenderFrameContext context = CombatantRenderSystem.currentContext();
        return context != null ? context.frameId() : CombatantRenderSystem.resources().frameId();
    }

    private record Request(Vec3 center,
                           float radius,
                           float thickness,
                           int argb,
                           float strength,
                           boolean depthTest) {
    }
}
