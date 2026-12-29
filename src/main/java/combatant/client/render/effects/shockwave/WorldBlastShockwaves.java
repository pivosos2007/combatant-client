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
public final class WorldBlastShockwaves implements PostProcessRegionedPass {
    private final Matrix4f inverseViewProjection = new Matrix4f();
    private final Matrix4f viewProjection = new Matrix4f();
    private static final int MAX_SHOCKWAVES = 12;
    private static final String OWNER = "WorldBlastShockwaves";
    private static final String TEMP_A = "combatant-blast-shockwave-a";
    private static final String TEMP_B = "combatant-blast-shockwave-b";

    private final ShockwaveTargetCache tempTargets = new ShockwaveTargetCache(OWNER, TEMP_A, TEMP_B);
    private ArrayList<Request> pending = new ArrayList<>();
    private ArrayList<Request> active = new ArrayList<>();
    private final ArrayList<Request> valid = new ArrayList<>();
    private long pendingFrameId = Long.MIN_VALUE;

    public static void submit(Vec3 center, float radius, float strength, boolean depthTest) {
        PostProcessManager.get(WorldBlastShockwaves.class).enqueue(center, radius, strength, depthTest);
    }

    public static void clear() {
        PostProcessManager.get(WorldBlastShockwaves.class).clearPending();
    }

    private synchronized void enqueue(Vec3 center, float radius, float strength, boolean depthTest) {
        if (center == null || radius <= 0.001f || strength <= 0.0001f) return;
        double minX = center.x - radius;
        double minY = center.y - 0.08;
        double minZ = center.z - radius;
        double maxX = center.x + radius;
        double maxY = center.y + radius;
        double maxZ = center.z + radius;
        if (!Renderer3D.Culling.isInFrustum(minX, minY, minZ, maxX, maxY, maxZ)
                || !Renderer3D.Culling.isSectionVisible(minX, minY, minZ, maxX, maxY, maxZ)) return;

        long frameId = currentFrameId();
        if (pendingFrameId != frameId) {
            pending.clear();
            pendingFrameId = frameId;
        }
        if (pending.size() >= MAX_SHOCKWAVES) return;
        pending.add(new Request(center, radius, strength, depthTest));
    }

    @Override
    public synchronized boolean isActive() {
        return !pending.isEmpty() && pendingFrameId == currentFrameId();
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
            drain().clear();
            return PostProcessRenderResult.NONE;
        }

        List<Request> requests = drain();
        if (requests.isEmpty()) return PostProcessRenderResult.NONE;
        try {
            GpuTextureView depth = execution.context().preTranslucentDepth();
            boolean depthUsable = depthSampleable(depth, execution.context().width(), execution.context().height());
            if (!depthUsable) {
                depth = execution.context().mainDepth();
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
                double extent = request.radius() * 1.02 + 0.05;
                double cx = request.center().x, cy = request.center().y, cz = request.center().z;
                region = WorldPostProcessRegion.project(viewProjection, camera,
                        cx - extent, cy - 0.05, cz - extent,
                        cx + extent, cy + extent, cz + extent, width, height, 2.0);
                if (region != null && region.empty()) return PostProcessRenderResult.NONE;
                if (WorldPostProcessRegion.coversTarget(region, width, height)) region = null;
            }
            boolean zeroToOneDepth = execution.rhi().capabilities().zeroToOneDepth();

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

                JumpShockwaveUniforms.update(
                        inverseViewProjection,
                        request.center().x - camera.x,
                        request.center().y - camera.y,
                        request.center().z - camera.z,
                        request.radius(),
                        0.0f,
                        request.strength(),
                        0xFFFFFFFF,
                        request.depthTest(),
                        zeroToOneDepth
                );
                execution.rhi().drawFullscreen(
                        FullscreenDrawCommand.builder("Combatant blast shockwave")
                                .colorAttachment(destination)
                                .pipeline(destination.texture().getFormat() == GpuFormat.RGBA16_FLOAT
                                        ? ScreenEffectPipelines.POSTPROCESS_BLAST_SHOCKWAVE_HDR
                                        : ScreenEffectPipelines.POSTPROCESS_BLAST_SHOCKWAVE)
                                .uniform("JumpShockwave", JumpShockwaveUniforms.get())
                                .sampler("u_Texture", source, linear)
                                .sampler("u_Depth", request.depthTest() ? depth : source, nearest)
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

    private static boolean depthSampleable(GpuTextureView view, int width, int height) {
        return view != null && view.getWidth(0) == width && view.getHeight(0) == height;
    }

    private synchronized List<Request> drain() {
        long frameId = currentFrameId();
        if (pendingFrameId != frameId || pending.isEmpty()) {
            pending.clear();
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
        pendingFrameId = Long.MIN_VALUE;
    }

    private static long currentFrameId() {
        RenderFrameContext context = CombatantRenderSystem.currentContext();
        return context != null ? context.frameId() : CombatantRenderSystem.resources().frameId();
    }

    private record Request(Vec3 center, float radius, float strength, boolean depthTest) {
    }
}
