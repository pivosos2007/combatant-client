/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.mask;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.core.RenderFrameContext;
import combatant.client.render.engine.pipeline.postprocess.ScreenEffectPipelines;
import combatant.client.render.engine.pipeline.world.WorldRenderPipelines;
import combatant.client.render.engine.postprocess.PostProcessExecutionContext;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.postprocess.PostProcessRegionedPass;
import combatant.client.render.engine.postprocess.PostProcessRegister;
import combatant.client.render.engine.postprocess.PostProcessRenderResult;
import combatant.client.render.engine.postprocess.WorldPostProcessRegion;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.rhi.FullscreenDrawCommand;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.uniform.impl.WorldMaskedPostUniforms;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.jetbrains.annotations.Nullable;

/**
 * World-space masks for local post effects. Requests are culled before rasterization and can
 * optionally use the current scene depth for occlusion.
 */
@PostProcessRegister
public final class WorldPostProcessMasks implements PostProcessRegionedPass {
    private static final String MASK_TARGET_NAME = "combatant-world-post-mask";
    private static final String REFLECTION_TARGET_NAME = "combatant-world-reflection-mask";
    private static final String MASK_TARGET_OWNER = "WorldPostProcessMasks";
    /** The mask shader outputs premultiplied RGBA; transparent black is the only valid clear. */
    private static final int NEUTRAL_CLEAR_ARGB = 0x00000000;
    private static final float MIN_ALPHA = 0.003f;
    private static final int SPHERE_LONGITUDE_SEGMENTS = 20;
    private static final int SPHERE_LATITUDE_SEGMENTS = 10;

    private final Matrix4f maskView = new Matrix4f();
    private final Matrix4f maskProjection = new Matrix4f();
    private final Matrix4f regionViewProjection = new Matrix4f();
    private final Matrix4f previousProjectionScratch = new Matrix4f();
    private final WorldMaskBillboard billboardScratch = new WorldMaskBillboard();
    private final MaskBatchScratch maskBatches = new MaskBatchScratch();
    private ArrayList<DistortionQuad> pending = new ArrayList<>();
    private ArrayList<DistortionSphere> pendingSpheres = new ArrayList<>();
    private ArrayList<DistortionQuad> activeQuads = new ArrayList<>();
    private ArrayList<DistortionSphere> activeSpheres = new ArrayList<>();
    private long pendingFrameId = Long.MIN_VALUE;
    private static final boolean[] DEPTH_PASSES = {true, false};
    private static final int MAX_POOLED_MASK_BATCHES = 128;

    public static void distortionBillboard(Identifier texture,
                                           Vec3 center,
                                           float halfSize,
                                           float rollRadians,
                                           float strength,
                                           float swirl,
                                           float opacity) {
        distortionBillboard(texture, center, halfSize, rollRadians, strength, swirl, opacity, true);
    }

    public static void distortionBillboard(Identifier texture,
                                           Vec3 center,
                                           float halfSize,
                                           float rollRadians,
                                           float strength,
                                           float swirl,
                                           float opacity,
                                           boolean depthTest) {
        if (center == null) return;
        distortionBillboard(texture, center.x, center.y, center.z, halfSize, rollRadians,
                strength, swirl, opacity, depthTest);
    }

    public static void distortionBillboard(Identifier texture,
                                           double cx, double cy, double cz,
                                           float halfSize,
                                           float rollRadians,
                                           float strength,
                                           float swirl,
                                           float opacity) {
        distortionBillboard(texture, cx, cy, cz, halfSize, rollRadians,
                strength, swirl, opacity, true);
    }

    public static void distortionBillboard(Identifier texture,
                                           double cx, double cy, double cz,
                                           float halfSize,
                                           float rollRadians,
                                           float strength,
                                           float swirl,
                                           float opacity,
                                           boolean depthTest) {
        if (texture == null || halfSize <= 0.0f || opacity <= MIN_ALPHA) return;
        PostProcessManager.get(WorldPostProcessMasks.class).enqueueBillboard(
                texture, cx, cy, cz, halfSize, rollRadians, strength, swirl, opacity, depthTest);
    }

    public static void distortionQuad(Identifier texture,
                                      Vec3 p0,
                                      Vec3 p1,
                                      Vec3 p2,
                                      Vec3 p3,
                                      float strength,
                                      float swirl,
                                      float opacity) {
        distortionQuad(texture, p0, p1, p2, p3, strength, swirl, opacity, true);
    }

    public static void distortionQuad(Identifier texture,
                                      Vec3 p0,
                                      Vec3 p1,
                                      Vec3 p2,
                                      Vec3 p3,
                                      float strength,
                                      float swirl,
                                      float opacity,
                                      boolean depthTest) {
        if (p0 == null || p1 == null || p2 == null || p3 == null) return;
        PostProcessManager.get(WorldPostProcessMasks.class).enqueueCorners(
                texture,
                p0.x, p0.y, p0.z,
                p1.x, p1.y, p1.z,
                p2.x, p2.y, p2.z,
                p3.x, p3.y, p3.z,
                strength, swirl, 0.0f, opacity, depthTest);
    }

    /** Corners run along the strip: p0/p1 on one side, p3/p2 on the other. */
    public static void glassStrip(Identifier texture, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3,
                                  float strength, float swirl, float reflection, float opacity,
                                  boolean depthTest) {
        if (p0 == null || p1 == null || p2 == null || p3 == null) return;
        PostProcessManager.get(WorldPostProcessMasks.class).enqueueCorners(
                texture,
                p0.x, p0.y, p0.z,
                p1.x, p1.y, p1.z,
                p2.x, p2.y, p2.z,
                p3.x, p3.y, p3.z,
                strength, swirl, reflection, opacity, depthTest);
    }

    public static void distortionVolumeSphere(Vec3 center,
                                              float radius,
                                              float phaseRadians,
                                              float strength,
                                              float swirl,
                                              float opacity,
                                              float cavityWeight,
                                              float rimWeight,
                                              float warp) {
        distortionVolumeSphere(center, radius, phaseRadians, strength, swirl, opacity,
                cavityWeight, rimWeight, warp, true);
    }

    public static void distortionVolumeSphere(Vec3 center,
                                              float radius,
                                              float phaseRadians,
                                              float strength,
                                              float swirl,
                                              float opacity,
                                              float cavityWeight,
                                              float rimWeight,
                                              float warp,
                                              boolean depthTest) {
        PostProcessManager.get(WorldPostProcessMasks.class).enqueueSphere(center, radius, phaseRadians, strength, swirl, opacity,
                cavityWeight, rimWeight, warp, depthTest);
    }

    private synchronized void enqueueBillboard(Identifier texture,
                                               double cx, double cy, double cz,
                                               float halfSize,
                                               float rollRadians,
                                               float strength,
                                               float swirl,
                                               float opacity,
                                               boolean depthTest) {
        if (texture == null || halfSize <= 0.0f || opacity <= MIN_ALPHA) return;
        billboardScratch.compute(RenderState.cameraRotation, cx, cy, cz, halfSize, rollRadians);
        enqueueCorners(texture,
                billboardScratch.p0x(), billboardScratch.p0y(), billboardScratch.p0z(),
                billboardScratch.p1x(), billboardScratch.p1y(), billboardScratch.p1z(),
                billboardScratch.p2x(), billboardScratch.p2y(), billboardScratch.p2z(),
                billboardScratch.p3x(), billboardScratch.p3y(), billboardScratch.p3z(),
                strength, swirl, 0.0f, opacity, depthTest);
    }

    private synchronized void enqueueCorners(Identifier texture,
                                             double p0x, double p0y, double p0z,
                                             double p1x, double p1y, double p1z,
                                             double p2x, double p2y, double p2z,
                                             double p3x, double p3y, double p3z,
                                             float strength,
                                             float swirl,
                                             float reflection,
                                             float opacity,
                                             boolean depthTest) {
        if (texture == null) return;
        float a = Math.clamp(opacity, 0.0f, 1.0f);
        if (a <= MIN_ALPHA) return;

        if (!quadVisible(p0x, p0y, p0z, p1x, p1y, p1z, p2x, p2y, p2z, p3x, p3y, p3z)) return;

        long frameId = currentFrameId();
        if (pendingFrameId != frameId) {
            pending.clear();
            pendingSpheres.clear();
            pendingFrameId = frameId;
        }
        pending.add(new DistortionQuad(
                texture,
                p0x, p0y, p0z,
                p1x, p1y, p1z,
                p2x, p2y, p2z,
                p3x, p3y, p3z,
                Math.clamp(strength, 0.0f, 1.0f),
                Math.clamp(swirl, -1.0f, 1.0f),
                Math.clamp(reflection, 0.0f, 1.0f),
                a,
                depthTest
        ));
    }

    private synchronized void enqueueSphere(Vec3 center,
                                            float radius,
                                            float phaseRadians,
                                            float strength,
                                            float swirl,
                                            float opacity,
                                            float cavityWeight,
                                            float rimWeight,
                                            float warp,
                                            boolean depthTest) {
        if (center == null || radius <= 0.0f) return;
        float a = Math.clamp(opacity, 0.0f, 1.0f);
        if (a <= MIN_ALPHA) return;

        if (!sphereVisible(center.x, center.y, center.z, radius)) return;

        long frameId = currentFrameId();
        if (pendingFrameId != frameId) {
            pending.clear();
            pendingSpheres.clear();
            pendingFrameId = frameId;
        }
        pendingSpheres.add(new DistortionSphere(
                center, radius, phaseRadians,
                Math.clamp(strength, 0.0f, 1.0f),
                Math.clamp(swirl, -1.0f, 1.0f),
                a,
                Math.clamp(cavityWeight, 0.0f, 1.0f),
                Math.clamp(rimWeight, 0.0f, 1.0f),
                Math.clamp(warp, 0.0f, 1.0f),
                depthTest
        ));
    }

    @Override
    public synchronized boolean isActive() {
        return (!pending.isEmpty() || !pendingSpheres.isEmpty()) && pendingFrameId == currentFrameId();
    }

    @Override
    public int getPriority() {
        return 2;
    }

    @Override
    public Phase getPhase() {
        return Phase.PRE_HAND;
    }

    @Override
    public synchronized PostProcessRenderResult renderRegioned(PostProcessExecutionContext execution,
                                                               boolean allowLocalRegion) {
        if (execution == null || execution.context() == null || execution.source() == null || execution.destination() == null) {
            drainRequests();
            releaseActiveRequests();
            return PostProcessRenderResult.NONE;
        }

        MaskRequests requests = drainRequests();
        try {
            if (requests.isEmpty()) return PostProcessRenderResult.NONE;
            var matrices = execution.context().worldMatrices();
            Vec3 camera = matrices != null ? matrices.cameraPosition() : null;
            if (camera == null) return PostProcessRenderResult.NONE;
            matrices.copyPosition(maskView);
            matrices.copyProjection(CombatantWorldMatrices.Projection.RENDER, maskProjection);

            GpuTextureView depth = execution.context().preTranslucentDepth();
            boolean depthUsable = usableDepth(depth, execution.context().width(), execution.context().height());
            if (requests.hasDepthRequests() && !depthUsable && !requests.hasNoDepthRequests()) return PostProcessRenderResult.NONE;

            int width = execution.context().width();
            int height = execution.context().height();
            float timeSeconds = (System.nanoTime() & 0x7FFFFFFFFFFFFFFFL) * 1.0e-9f;
            WorldMaskedPostUniforms.update(timeSeconds, width, height, 1.0f);
            GpuTextureView usableSceneDepth = depthUsable ? depth : null;
            GpuTextureView mask = requests.hasDistortion()
                    ? buildMask(requests, usableSceneDepth, width, height, false, camera) : null;
            GpuTextureView reflection = requests.hasReflection()
                    ? buildMask(requests, usableSceneDepth, width, height, true, camera) : null;
            if (mask == null && reflection == null) return PostProcessRenderResult.NONE;

            NativeDrawScissor region = null;
            if (allowLocalRegion
                    && matrices.copyViewProjection(CombatantWorldMatrices.Projection.RENDER, regionViewProjection)) {
                region = regionForRequests(regionViewProjection, camera, requests, width, height, 2.0);
            }

            // Reflection masks have zero blue, so they are a neutral distortion input when used alone.
            var command = FullscreenDrawCommand.builder("Combatant world masked distortion")
                    .colorAttachment(execution.destination())
                    .pipeline(reflection == null ? ScreenEffectPipelines.POSTPROCESS_WORLD_MASK_DISTORTION
                            : ScreenEffectPipelines.POSTPROCESS_WORLD_MASK_GLASS)
                    .uniform("WorldMaskedPost", WorldMaskedPostUniforms.get())
                    .sampler("u_Texture", execution.source(), PostProcessManager.getSampler())
                    .sampler("u_Mask", mask != null ? mask : reflection, PostProcessManager.getSampler());
            if (reflection != null) command.sampler("u_ReflectionMask", reflection, PostProcessManager.getSampler());
            command.scissor(region);
            execution.rhi().drawFullscreen(command.build());
            return region != null ? PostProcessRenderResult.region(region) : PostProcessRenderResult.FULL;
        } finally {
            releaseActiveRequests();
        }
    }

    static @Nullable NativeDrawScissor regionForBounds(@Nullable Matrix4f viewProjection,
                                                       @Nullable Vec3 camera,
                                                       Iterable<AABB> bounds,
                                                       int width,
                                                       int height,
                                                       double paddingPixels) {
        if (viewProjection == null || camera == null || bounds == null) return null;
        NativeDrawScissor union = null;
        boolean any = false;
        for (AABB box : bounds) {
            any = true;
            NativeDrawScissor part = WorldPostProcessRegion.project(
                    viewProjection, camera, box, width, height, paddingPixels);
            if (part == null || part.empty()) return null;
            union = union == null ? part : WorldPostProcessRegion.union(union, part);
            if (union == null) return null;
        }
        if (!any || WorldPostProcessRegion.coversTarget(union, width, height)) return null;
        return union;
    }

    private static @Nullable NativeDrawScissor regionForRequests(@Nullable Matrix4f viewProjection,
                                                                 @Nullable Vec3 camera,
                                                                 MaskRequests requests,
                                                                 int width,
                                                                 int height,
                                                                 double paddingPixels) {
        if (viewProjection == null || camera == null || requests == null) return null;
        NativeDrawScissor union = null;
        boolean any = false;
        for (DistortionQuad quad : requests.quads()) {
            any = true;
            double minX = Math.min(Math.min(quad.p0x(), quad.p1x()), Math.min(quad.p2x(), quad.p3x())) - 0.035;
            double minY = Math.min(Math.min(quad.p0y(), quad.p1y()), Math.min(quad.p2y(), quad.p3y())) - 0.035;
            double minZ = Math.min(Math.min(quad.p0z(), quad.p1z()), Math.min(quad.p2z(), quad.p3z())) - 0.035;
            double maxX = Math.max(Math.max(quad.p0x(), quad.p1x()), Math.max(quad.p2x(), quad.p3x())) + 0.035;
            double maxY = Math.max(Math.max(quad.p0y(), quad.p1y()), Math.max(quad.p2y(), quad.p3y())) + 0.035;
            double maxZ = Math.max(Math.max(quad.p0z(), quad.p1z()), Math.max(quad.p2z(), quad.p3z())) + 0.035;
            NativeDrawScissor part = WorldPostProcessRegion.project(viewProjection, camera,
                    minX, minY, minZ, maxX, maxY, maxZ, width, height, paddingPixels);
            if (part == null || part.empty()) return null;
            union = union == null ? part : WorldPostProcessRegion.union(union, part);
            if (union == null) return null;
        }
        for (DistortionSphere sphere : requests.spheres()) {
            any = true;
            double extent = Math.max(0.05, sphere.radius()) + 0.035;
            Vec3 center = sphere.center();
            NativeDrawScissor part = WorldPostProcessRegion.project(viewProjection, camera,
                    center.x - extent, center.y - extent, center.z - extent,
                    center.x + extent, center.y + extent, center.z + extent,
                    width, height, paddingPixels);
            if (part == null || part.empty()) return null;
            union = union == null ? part : WorldPostProcessRegion.union(union, part);
            if (union == null) return null;
        }
        if (!any || WorldPostProcessRegion.coversTarget(union, width, height)) return null;
        return union;
    }

    private GpuTextureView buildMask(MaskRequests requests, GpuTextureView depth, int width, int height,
                                     boolean reflection, Vec3 camera) {
        String name = reflection ? REFLECTION_TARGET_NAME : MASK_TARGET_NAME;
        TextureTarget target = CombatantRenderSystem.resources().frameTransient(
                TransientTargetDescriptor.frame(name, width, height, false, MASK_TARGET_OWNER));
        if (target == null || target.getColorTextureView() == null) return null;
        GpuTextureView mask = target.getColorTextureView();
        return renderMask(requests, mask, depth, reflection, camera) ? mask : null;
    }

    private boolean renderMask(MaskRequests requests, GpuTextureView mask, GpuTextureView depth, boolean reflection, Vec3 camera) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return false;

        boolean attachDepth = hasUsage(depth, GpuTexture.USAGE_RENDER_ATTACHMENT);
        boolean sampleDepth = !attachDepth
                && hasUsage(depth, GpuTexture.USAGE_TEXTURE_BINDING);
        if (depth != null && !attachDepth && !sampleDepth) depth = null;
        GpuSampler depthSampler = sampleDepth
                ? RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST)
                : null;

        MaskBatchScratch batchScratch = maskBatches;
        batchScratch.release();
        for (DistortionQuad request : requests.quads()) {
            if (request.depthTest() && depth == null) continue;
            if (reflection ? request.reflection() <= 0.0f : !request.hasDistortion()) continue;
            batchScratch.add(request.texture(), request.depthTest(), request);
        }
        boolean anySphere = false;
        if (!reflection) {
            for (DistortionSphere sphere : requests.spheres()) {
                if (!sphere.depthTest() || attachDepth || sampleDepth) {
                    anySphere = true;
                    break;
                }
            }
        }
        if (batchScratch.isEmpty() && !anySphere) {
            batchScratch.release();
            return false;
        }

        MeshRenderer.copyProjection(previousProjectionScratch);
        boolean previousRendering3D = RenderState.rendering3D;
        var mv = RenderSystem.getModelViewStack();
        boolean drew = false;
        boolean first = true;
        mv.pushMatrix();
        try {
            mv.identity();
            mv.mul(maskView);
            MeshRenderer.setProjection(maskProjection);
            RenderState.rendering3D = true;

            for (MaskBatch batch : batchScratch.batches()) {
                Identifier textureId = batch.texture;
                boolean depthTest = batch.depthTest;
                TextureHandle texture = mc.getTextureManager().getTexture(textureId);
                if (texture == null || texture.textureView() == null || texture.sampler() == null) continue;

                var pipeline = reflection
                        ? depthTest
                            ? sampleDepth ? WorldRenderPipelines.WORLD_POST_REFLECTION_MASK_SAMPLED_DEPTH
                                : WorldRenderPipelines.WORLD_POST_REFLECTION_MASK_DEPTH
                            : WorldRenderPipelines.WORLD_POST_REFLECTION_MASK
                        : depthTest
                        ? sampleDepth
                        ? WorldRenderPipelines.WORLD_POST_DISTORTION_MASK_SAMPLED_DEPTH
                        : WorldRenderPipelines.WORLD_POST_DISTORTION_MASK_DEPTH
                        : WorldRenderPipelines.WORLD_POST_DISTORTION_MASK;
                MeshBuilder mesh = new MeshBuilder(pipeline);
                try {
                    mesh.beginWorld(camera);
                    List<DistortionQuad> quads = batch.quads;
                    mesh.ensureCapacity(quads.size() * 4, quads.size() * 6);
                    for (DistortionQuad q : quads) addQuad(mesh, q, reflection);
                    mesh.end();
                    if (mesh.getIndicesCount() <= 0) continue;

                    MeshRenderer renderer = MeshRenderer.begin()
                            .attachments(mask, depthTest && attachDepth ? depth : null)
                            .clearColor(first ? NEUTRAL_CLEAR_ARGB : null)
                            .pipeline(pipeline)
                            .mesh(mesh)
                            .sampler("u_Texture", texture.textureView(), texture.sampler());
                    if (depthTest && sampleDepth) {
                        renderer.sampler("u_Depth", depth, depthSampler);
                    }
                    if (reflection) renderer.uniform("WorldMaskedPost", WorldMaskedPostUniforms.get());
                    renderer.end();
                    first = false;
                    drew = true;
                } finally {
                    mesh.close();
                }
            }

            if (reflection) return drew;
            for (boolean depthTest : DEPTH_PASSES) {
                if (depthTest && depth == null) continue;
                boolean hasSphere = false;
                for (DistortionSphere sphere : requests.spheres()) {
                    if (sphere.depthTest() == depthTest) {
                        hasSphere = true;
                        break;
                    }
                }
                if (!hasSphere) continue;

                var pipeline = depthTest
                        ? sampleDepth
                        ? WorldRenderPipelines.WORLD_SPHERE_DISTORTION_MASK_SAMPLED_DEPTH
                        : WorldRenderPipelines.WORLD_SPHERE_DISTORTION_MASK_DEPTH
                        : WorldRenderPipelines.WORLD_SPHERE_DISTORTION_MASK;
                MeshBuilder mesh = new MeshBuilder(pipeline);
                try {
                    mesh.beginWorld(camera);
                    int sphereQuads = 0;
                    for (DistortionSphere sphere : requests.spheres()) {
                        if (sphere.depthTest() == depthTest) sphereQuads++;
                    }
                    sphereQuads *= SPHERE_LONGITUDE_SEGMENTS * SPHERE_LATITUDE_SEGMENTS;
                    mesh.ensureCapacity(sphereQuads * 4, sphereQuads * 6);
                    for (DistortionSphere sphere : requests.spheres()) {
                        if (sphere.depthTest() == depthTest) addSphere(mesh, sphere, camera);
                    }
                    mesh.end();
                    if (mesh.getIndicesCount() <= 0) continue;

                    MeshRenderer renderer = MeshRenderer.begin()
                            .attachments(mask, depthTest && attachDepth ? depth : null)
                            .clearColor(first ? NEUTRAL_CLEAR_ARGB : null)
                            .pipeline(pipeline)
                            .mesh(mesh);
                    if (depthTest && sampleDepth) {
                        renderer.sampler("u_Depth", depth, depthSampler);
                    }
                    renderer.end();
                    first = false;
                    drew = true;
                } finally {
                    mesh.close();
                }
            }
        } finally {
            batchScratch.release();
            RenderState.rendering3D = previousRendering3D;
            MeshRenderer.setProjection(previousProjectionScratch);
            mv.popMatrix();
        }
        return drew;
    }

    private static void addQuad(MeshBuilder mesh, DistortionQuad q, boolean reflective) {
        int strength = Math.clamp(Math.round(q.strength() * 255.0f), 0, 255);
        int swirl = Math.clamp(Math.round((q.swirl() * 0.5f + 0.5f) * 255.0f), 0, 255);
        int reflection = reflective ? Math.clamp(Math.round(q.reflection() * 255.0f), 0, 255) : 128;
        int alpha = Math.clamp(Math.round(q.opacity() * 255.0f), 0, 255);

        mesh.ensureQuadCapacity();
        int i0 = mesh.vec3(q.p0x(), q.p0y(), q.p0z()).vec2(0.0, 1.0).color(strength, swirl, reflection, alpha).next();
        int i1 = mesh.vec3(q.p1x(), q.p1y(), q.p1z()).vec2(1.0, 1.0).color(strength, swirl, reflection, alpha).next();
        int i2 = mesh.vec3(q.p2x(), q.p2y(), q.p2z()).vec2(1.0, 0.0).color(strength, swirl, reflection, alpha).next();
        int i3 = mesh.vec3(q.p3x(), q.p3y(), q.p3z()).vec2(0.0, 0.0).color(strength, swirl, reflection, alpha).next();
        mesh.quad(i0, i1, i2, i3);
    }

    private static void addSphere(MeshBuilder mesh, DistortionSphere sphere, Vec3 cameraPos) {
        double tau = Math.PI * 2.0;
        double halfPi = Math.PI * 0.5;
        boolean cameraInside = cameraPos != null && cameraPos.distanceToSqr(sphere.center()) < sphere.radius() * sphere.radius();

        for (int lat = 0; lat < SPHERE_LATITUDE_SEGMENTS; lat++) {
            double v0 = lat / (double) SPHERE_LATITUDE_SEGMENTS;
            double v1 = (lat + 1) / (double) SPHERE_LATITUDE_SEGMENTS;
            double phi0 = -halfPi + Math.PI * v0;
            double phi1 = -halfPi + Math.PI * v1;

            for (int lon = 0; lon < SPHERE_LONGITUDE_SEGMENTS; lon++) {
                double u0 = lon / (double) SPHERE_LONGITUDE_SEGMENTS;
                double u1 = (lon + 1) / (double) SPHERE_LONGITUDE_SEGMENTS;
                double theta0 = tau * u0 + sphere.phaseRadians();
                double theta1 = tau * u1 + sphere.phaseRadians();

                mesh.ensureQuadCapacity();
                int i00 = sphereMaskVertex(mesh, sphere, phi0, theta0, u0, v0);
                int i10 = sphereMaskVertex(mesh, sphere, phi1, theta0, u0, v1);
                int i11 = sphereMaskVertex(mesh, sphere, phi1, theta1, u1, v1);
                int i01 = sphereMaskVertex(mesh, sphere, phi0, theta1, u1, v0);

                if (cameraInside) mesh.quad(i00, i01, i11, i10);
                else mesh.quad(i00, i10, i11, i01);
            }
        }
    }

    private static int sphereMaskVertex(MeshBuilder mesh,
                                        DistortionSphere sphere,
                                        double phi,
                                        double theta,
                                        double u,
                                        double v) {
        double cosPhi = Math.cos(phi);
        float nx = (float) (Math.cos(theta) * cosPhi);
        float ny = (float) Math.sin(phi);
        float nz = (float) (Math.sin(theta) * cosPhi);
        Vec3 center = sphere.center();
        double radius = sphere.radius();
        double px = center.x + nx * radius;
        double py = center.y + ny * radius;
        double pz = center.z + nz * radius;

        int cavity = Math.clamp(Math.round(sphere.cavityWeight() * 255.0f), 0, 255);
        int rim = Math.clamp(Math.round(sphere.rimWeight() * 255.0f), 0, 255);
        return mesh.vec3(px, py, pz)
                .vec2(u, v)
                .color(cavity, rim, 255, 255)
                .vec4(sphere.strength(), sphere.swirl(), sphere.phaseRadians(), sphere.warp())
                .vec4(nx, ny, nz, sphere.opacity())
                .next();
    }

    private synchronized MaskRequests drainRequests() {
        if (pending.isEmpty() && pendingSpheres.isEmpty()) return MaskRequests.EMPTY;
        long frameId = currentFrameId();
        if (pendingFrameId != frameId) {
            pending.clear();
            pendingSpheres.clear();
            pendingFrameId = frameId;
            return MaskRequests.EMPTY;
        }
        activeQuads.clear();
        activeSpheres.clear();
        ArrayList<DistortionQuad> recycledQuads = activeQuads;
        ArrayList<DistortionSphere> recycledSpheres = activeSpheres;
        // Swap the request lists so reentrant enqueues land in the freshly emptied pending lists.
        activeQuads = pending;
        activeSpheres = pendingSpheres;
        pending = recycledQuads;
        pendingSpheres = recycledSpheres;
        return new MaskRequests(activeQuads, activeSpheres);
    }

    private void releaseActiveRequests() {
        activeQuads.clear();
        activeSpheres.clear();
    }

    private static long currentFrameId() {
        RenderFrameContext context = CombatantRenderSystem.currentContext();
        return context != null ? context.frameId() : CombatantRenderSystem.resources().frameId();
    }

    private static boolean usableDepth(GpuTextureView depth, int width, int height) {
        return depth != null
                && depth.getWidth(0) == width
                && depth.getHeight(0) == height
                && (hasUsage(depth, GpuTexture.USAGE_RENDER_ATTACHMENT)
                || hasUsage(depth, GpuTexture.USAGE_TEXTURE_BINDING));
    }

    private static boolean hasUsage(GpuTextureView view, int usage) {
        return view != null && view.texture() != null && (view.texture().usage() & usage) != 0;
    }

    static boolean quadVisible(double p0x, double p0y, double p0z,
                               double p1x, double p1y, double p1z,
                               double p2x, double p2y, double p2z,
                               double p3x, double p3y, double p3z) {
        double minX = Math.min(Math.min(p0x, p1x), Math.min(p2x, p3x));
        double minY = Math.min(Math.min(p0y, p1y), Math.min(p2y, p3y));
        double minZ = Math.min(Math.min(p0z, p1z), Math.min(p2z, p3z));
        double maxX = Math.max(Math.max(p0x, p1x), Math.max(p2x, p3x));
        double maxY = Math.max(Math.max(p0y, p1y), Math.max(p2y, p3y));
        double maxZ = Math.max(Math.max(p0z, p1z), Math.max(p2z, p3z));
        return cullingVisible(minX - 0.035, minY - 0.035, minZ - 0.035,
                maxX + 0.035, maxY + 0.035, maxZ + 0.035);
    }

    static boolean sphereVisible(double centerX, double centerY, double centerZ, float radius) {
        double extent = Math.max(0.05, radius);
        return cullingVisible(
                (centerX - extent) - 0.035, (centerY - extent) - 0.035, (centerZ - extent) - 0.035,
                (centerX + extent) + 0.035, (centerY + extent) + 0.035, (centerZ + extent) + 0.035);
    }

    static boolean cullingVisible(double minX, double minY, double minZ,
                                  double maxX, double maxY, double maxZ) {
        return Renderer3D.Culling.isInFrustum(minX, minY, minZ, maxX, maxY, maxZ)
                && Renderer3D.Culling.isSectionVisible(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private static AABB quadBounds(DistortionQuad quad) {
        return bounds(quad.p0x(), quad.p0y(), quad.p0z(),
                quad.p1x(), quad.p1y(), quad.p1z(),
                quad.p2x(), quad.p2y(), quad.p2z(),
                quad.p3x(), quad.p3y(), quad.p3z());
    }

    private static AABB bounds(double p0x, double p0y, double p0z,
                               double p1x, double p1y, double p1z,
                               double p2x, double p2y, double p2z,
                               double p3x, double p3y, double p3z) {
        double minX = Math.min(Math.min(p0x, p1x), Math.min(p2x, p3x));
        double minY = Math.min(Math.min(p0y, p1y), Math.min(p2y, p3y));
        double minZ = Math.min(Math.min(p0z, p1z), Math.min(p2z, p3z));
        double maxX = Math.max(Math.max(p0x, p1x), Math.max(p2x, p3x));
        double maxY = Math.max(Math.max(p0y, p1y), Math.max(p2y, p3y));
        double maxZ = Math.max(Math.max(p0z, p1z), Math.max(p2z, p3z));
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    record DistortionQuad(
            Identifier texture,
            double p0x, double p0y, double p0z,
            double p1x, double p1y, double p1z,
            double p2x, double p2y, double p2z,
            double p3x, double p3y, double p3z,
            float strength,
            float swirl,
            float reflection,
            float opacity,
            boolean depthTest
    ) {
        boolean hasDistortion() {
            return strength > 0.0f || reflection <= 0.0f;
        }
    }

    record DistortionSphere(
            Vec3 center,
            float radius,
            float phaseRadians,
            float strength,
            float swirl,
            float opacity,
            float cavityWeight,
            float rimWeight,
            float warp,
            boolean depthTest
    ) {
    }

    static final class MaskBatch {
        Identifier texture;
        boolean depthTest;
        final ArrayList<DistortionQuad> quads = new ArrayList<>();
    }

    static final class MaskBatchScratch {
        private final ArrayList<MaskBatch> active = new ArrayList<>();
        private final ArrayList<MaskBatch> pool = new ArrayList<>();

        void add(Identifier texture, boolean depthTest, DistortionQuad request) {
            for (int i = 0; i < active.size(); i++) {
                MaskBatch batch = active.get(i);
                if (batch.depthTest == depthTest && (batch.texture == texture || batch.texture.equals(texture))) {
                    batch.quads.add(request);
                    return;
                }
            }
            MaskBatch batch = pool.isEmpty() ? new MaskBatch() : pool.remove(pool.size() - 1);
            batch.texture = texture;
            batch.depthTest = depthTest;
            batch.quads.clear();
            batch.quads.add(request);
            active.add(batch);
        }

        boolean isEmpty() {
            return active.isEmpty();
        }

        ArrayList<MaskBatch> batches() {
            return active;
        }

        void release() {
            for (int i = 0; i < active.size(); i++) {
                MaskBatch batch = active.get(i);
                batch.texture = null;
                batch.quads.clear();
                if (pool.size() < MAX_POOLED_MASK_BATCHES) pool.add(batch);
            }
            active.clear();
        }
    }

    record MaskRequests(List<DistortionQuad> quads, List<DistortionSphere> spheres) {
        private static final MaskRequests EMPTY = new MaskRequests(List.of(), List.of());

        boolean isEmpty() {
            return quads.isEmpty() && spheres.isEmpty();
        }

        boolean hasDistortion() {
            if (!spheres.isEmpty()) return true;
            for (int i = 0; i < quads.size(); i++) {
                if (quads.get(i).hasDistortion()) return true;
            }
            return false;
        }

        boolean hasReflection() {
            for (int i = 0; i < quads.size(); i++) {
                if (quads.get(i).reflection() > 0.0f) return true;
            }
            return false;
        }

        boolean hasDepthRequests() {
            for (int i = 0; i < quads.size(); i++) {
                if (quads.get(i).depthTest()) return true;
            }
            for (int i = 0; i < spheres.size(); i++) {
                if (spheres.get(i).depthTest()) return true;
            }
            return false;
        }

        boolean hasNoDepthRequests() {
            for (int i = 0; i < quads.size(); i++) {
                if (!quads.get(i).depthTest()) return true;
            }
            for (int i = 0; i < spheres.size(); i++) {
                if (!spheres.get(i).depthTest()) return true;
            }
            return false;
        }
    }

}
