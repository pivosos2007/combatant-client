/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.shockwave;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.pipeline.postprocess.ScreenEffectPipelines;
import combatant.client.render.engine.postprocess.EffectResolutionPolicy;
import combatant.client.render.engine.postprocess.PostProcessExecutionContext;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.postprocess.PostProcessRenderResult;
import combatant.client.render.engine.postprocess.WorldPostProcessRegion;
import combatant.client.render.engine.rhi.FullscreenDrawCommand;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import combatant.client.render.engine.rhi.scissor.DrawScissor;
import combatant.client.render.engine.uniform.ShaderUniformBindings;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import java.util.List;

public record RiftBatch(List<Rift> rifts, Settings settings) {
    private static final Matrix4f INVERSE_VIEW_PROJECTION = new Matrix4f();
    private static final Matrix4f VIEW_PROJECTION = new Matrix4f();
    public static final int MAX_RIFTS = 16;
    private static final int HALF = MAX_RIFTS / 2;
    private static final EffectResolutionPolicy GLOW_RESOLUTION = new EffectResolutionPolicy(
            EffectResolutionPolicy.Scale.QUARTER, EffectResolutionPolicy.Reconstruction.DEPTH_AWARE_BILINEAR);
    private static final int VECTORS_PER_HALF = HALF * RiftGeometry.MAX_BRANCHES * RiftGeometry.VECTORS_PER_BRANCH;
    private static final ShaderUniformBindings.Block FRAME = ShaderUniformBindings.block("JumpRifts");
    private static final ShaderUniformBindings.Block PATHS_A = ShaderUniformBindings.block("RiftPathsA");
    private static final ShaderUniformBindings.Block PATHS_B = ShaderUniformBindings.block("RiftPathsB");
    private static final ShaderUniformBindings.Writer HEADER = FRAME.writer();
    private static final ShaderUniformBindings.Writer A = PATHS_A.writer();
    private static final ShaderUniformBindings.Writer B = PATHS_B.writer();
    private static final float[] PATH = new float[32];

    static {
        if (PATHS_A.member("u_PathsA").count() != VECTORS_PER_HALF
                || PATHS_B.member("u_PathsB").count() != VECTORS_PER_HALF
                || FRAME.member("u_Rifts").count() != MAX_RIFTS * 6) {
            throw new IllegalStateException("Jump Rift shader/CPU capacity mismatch");
        }
    }

    public RiftBatch {
        rifts = List.copyOf(rifts.subList(0, Math.min(MAX_RIFTS, rifts.size())));
    }

    public record Settings(int branches, float chaos, float width, float glow, float height,
                           float whiteCore, boolean sparks, float refraction, boolean depthTest) {}
    public record Rift(Vec3 center, float radius, float progress, float envelope, float seed,
                       float age, int color0, int color1, int color2, int color3) {}

    PostProcessRenderResult renderRegioned(PostProcessExecutionContext execution, boolean allowLocalRegion) {
        var matrices = execution.context().worldMatrices();
        Vec3 camera = matrices != null ? matrices.cameraPosition() : null;
        if (rifts.isEmpty() || camera == null) return PostProcessRenderResult.NONE;
        int width = execution.context().width(), height = execution.context().height();
        if (width <= 0 || height <= 0) return PostProcessRenderResult.NONE;
        GpuTextureView depth = execution.context().mainDepth();
        if (!WorldJumpShockwaves.depthSampleable(depth, width, height)) depth = execution.context().preTranslucentDepth();
        if (settings.depthTest && !WorldJumpShockwaves.depthSampleable(depth, width, height)) {
            return PostProcessRenderResult.NONE;
        }
        if (!settings.depthTest) depth = execution.source();
        int branches = Math.max(1, Math.min(RiftGeometry.MAX_BRANCHES, settings.branches));
        boolean zeroToOne = execution.rhi().capabilities().zeroToOneDepth();
        if (!matrices.copyInverseViewProjection(CombatantWorldMatrices.Projection.RENDER, INVERSE_VIEW_PROJECTION)) {
            return PostProcessRenderResult.NONE;
        }
        DrawScissor region = null;
        if (allowLocalRegion && matrices.copyViewProjection(CombatantWorldMatrices.Projection.RENDER, VIEW_PROJECTION)) {
            boolean bounded = true;
            DrawScissor union = null;
            for (Rift rift : rifts) {
                double extent = RiftGeometry.extent(rift.radius(), settings.chaos(), settings.width());
                double horizontal = Math.max(0.0, extent) * 2.0
                        + Math.max(0.0, rift.radius()) * 0.5 + 0.5;
                double envelope = Math.max(0.0, rift.envelope());
                double heightExtent = Math.max(0.0, settings.height()) * envelope + 0.5;
                if (!Double.isFinite(extent) || !Double.isFinite(horizontal) || !Double.isFinite(heightExtent)) {
                    bounded = false;
                    break;
                }
                double cx = rift.center().x, cy = rift.center().y, cz = rift.center().z;
                DrawScissor piece = WorldPostProcessRegion.project(
                        VIEW_PROJECTION, camera,
                        cx - horizontal, cy - 0.5, cz - horizontal,
                        cx + horizontal, cy + heightExtent, cz + horizontal,
                        width, height, 2.0);
                if (piece == null) {
                    bounded = false;
                    break;
                }
                union = union == null ? piece : WorldPostProcessRegion.union(union, piece);
                if (union == null) {
                    bounded = false;
                    break;
                }
            }
            if (bounded && union != null) {
                if (union.empty()) return PostProcessRenderResult.NONE;
                if (!WorldPostProcessRegion.coversTarget(union, width, height)) region = union;
            }
        }
        HEADER.mat4("u_InvViewProj", 0, INVERSE_VIEW_PROJECTION)
                .vec4("u_Frame", rifts.size(), branches, settings.width, settings.whiteCore)
                .vec4("u_DepthTransform", zeroToOne ? 1 : 2, zeroToOne ? 0 : -1, settings.depthTest ? 1 : 0, settings.refraction);
        for (int i = 0; i < rifts.size(); i++) {
            Rift rift = rifts.get(i);
            int start = i * 6;
            HEADER.vec4("u_Rifts", start,
                            (float) (rift.center.x - camera.x),
                            (float) (rift.center.y - camera.y),
                            (float) (rift.center.z - camera.z), rift.radius)
                    .vec4("u_Rifts", start + 1, rift.progress, rift.envelope, rift.age,
                            RiftGeometry.extent(rift.radius, settings.chaos, settings.width));
            color(start + 2, rift.color0); color(start + 3, rift.color1);
            color(start + 4, rift.color2); color(start + 5, rift.color3);
            for (int b = 0; b < branches; b++) {
                RiftGeometry.sample(rift.radius, settings.chaos, rift.seed, b, branches,
                        rift.progress, rift.age, PATH);
                int offset = ((i % HALF) * RiftGeometry.MAX_BRANCHES + b) * RiftGeometry.VECTORS_PER_BRANCH;
                for (int k = 0; k < RiftGeometry.VECTORS_PER_BRANCH; k++) {
                    int p = k * 4;
                    if (i < HALF) A.vec4("u_PathsA", offset + k, PATH[p], PATH[p + 1], PATH[p + 2], PATH[p + 3]);
                    else B.vec4("u_PathsB", offset + k, PATH[p], PATH[p + 1], PATH[p + 2], PATH[p + 3]);
                }
            }
        }
        GpuBufferSlice a = A.upload(1), b = B.upload(1);
        GpuTextureView glow = null;
        DrawScissor glowRegion = null;
        if (settings.glow > 0 && settings.height > 0) {
            var target = CombatantRenderSystem.resources().frameTransient(new TransientTargetDescriptor(
                    "combatant-jump-rift-glow", GLOW_RESOLUTION.reducedExtent(width),
                    GLOW_RESOLUTION.reducedExtent(height),
                    false, execution.destination().texture().getFormat(), TransientTargetDescriptor.Lifetime.FRAME, "WorldJumpShockwaves"));
            if (target != null) glow = target.getColorTextureView();
            if (glow != null && region != null) {
                glowRegion = WorldPostProcessRegion.scaleTo(region, width, height, GLOW_RESOLUTION, 1);
                if (glowRegion == null || glowRegion.empty()) {
                    region = null;
                    glowRegion = null;
                }
            }
        }
        if (glow != null) {
            HEADER.vec4("u_Material", settings.glow, settings.height, settings.sparks ? 1 : 0, 1);
            draw(execution, glow, depth, execution.source(), HEADER.upload(2), a, b, glowRegion);
        }
        HEADER.vec4("u_Material", settings.glow, settings.height, settings.sparks ? 1 : 0, glow == null ? 0 : 2);
        draw(execution, execution.destination(), depth, glow == null ? execution.source() : glow,
                HEADER.upload(2), a, b, region);
        return region != null ? PostProcessRenderResult.region(region) : PostProcessRenderResult.FULL;
    }

    private static void draw(PostProcessExecutionContext execution, GpuTextureView target, GpuTextureView depth,
                             GpuTextureView glow, GpuBufferSlice header, GpuBufferSlice a, GpuBufferSlice b,
                             DrawScissor scissor) {
        execution.rhi().drawFullscreen(FullscreenDrawCommand.builder("Combatant jump rift")
                .colorAttachment(target)
                .pipeline(target.texture().getFormat() == GpuFormat.RGBA16_FLOAT
                        ? ScreenEffectPipelines.POSTPROCESS_JUMP_RIFT_HDR : ScreenEffectPipelines.POSTPROCESS_JUMP_RIFT)
                .uniform("JumpRifts", header).uniform("RiftPathsA", a).uniform("RiftPathsB", b)
                .sampler("u_Texture", execution.source(), PostProcessManager.getSampler())
                .sampler("u_Depth", depth, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST))
                .sampler("u_RiftGlow", glow, PostProcessManager.getSampler())
                .scissor(scissor).build());
    }

    private static void color(int index, int argb) {
        HEADER.vec4("u_Rifts", index, ((argb >>> 16) & 255) / 255.0f, ((argb >>> 8) & 255) / 255.0f,
                (argb & 255) / 255.0f, ((argb >>> 24) & 255) / 255.0f);
    }
}
