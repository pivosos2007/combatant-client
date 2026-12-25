/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.shockwave;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.pipeline.postprocess.ScreenEffectPipelines;
import combatant.client.render.engine.postprocess.PostProcessExecutionContext;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.postprocess.PostProcessRenderResult;
import combatant.client.render.engine.postprocess.WorldPostProcessRegion;
import combatant.client.render.engine.rhi.FullscreenDrawCommand;
import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import combatant.client.render.engine.uniform.ShaderUniformBindings;
import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public record DistortionRippleBatch(List<Ripple> ripples, Settings settings) {
    private static final Matrix4f INVERSE_VIEW_PROJECTION = new Matrix4f();
    private static final Matrix4f VIEW_PROJECTION = new Matrix4f();
    public static final int MAX_RIPPLES = 16;
    private static final int VECTORS_PER_RIPPLE = 7;
    private static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("DistortionRipples");
    private static final ShaderUniformBindings.Writer WRITER = BLOCK.writer();

    static {
        if (BLOCK.member("u_Ripples").count() != MAX_RIPPLES * VECTORS_PER_RIPPLE) {
            throw new IllegalStateException("DistortionRipples shader/CPU array capacity mismatch");
        }
    }

    public DistortionRippleBatch {
        ripples = List.copyOf(ripples.subList(0, Math.min(MAX_RIPPLES, ripples.size())));
    }

    public record Settings(float warp, float saturation, float tint, float glowHeight,
                           float glowWidth, float glowTint, float glowAlpha,
                           float chromatic, boolean depthTest) {}

    public record Ripple(Vec3 center, float radius, float width, float footprint,
                         float envelope, float strength, float seed,
                         int color0, int color1, int color2, int color3) {}

    PostProcessRenderResult renderRegioned(PostProcessExecutionContext execution, boolean allowLocalRegion) {
        if (ripples.isEmpty()) return PostProcessRenderResult.NONE;
        int width = execution.context().width();
        int height = execution.context().height();
        if (width <= 0 || height <= 0) return PostProcessRenderResult.NONE;
        GpuTextureView depth = execution.context().mainDepth();
        if (!WorldJumpShockwaves.depthSampleable(depth, width, height)) {
            depth = execution.context().preTranslucentDepth();
        }
        if (settings.depthTest && !WorldJumpShockwaves.depthSampleable(depth, width, height)) {
            return PostProcessRenderResult.NONE;
        }
        boolean reverseZ = execution.rhi().capabilities().zeroToOneDepth();
        var matrices = execution.context().worldMatrices();
        Vec3 camera = matrices != null ? matrices.cameraPosition() : null;
        if (camera == null || !matrices.copyInverseViewProjection(CombatantWorldMatrices.Projection.RENDER, INVERSE_VIEW_PROJECTION)) {
            return PostProcessRenderResult.NONE;
        }
        NativeDrawScissor region = null;
        if (allowLocalRegion && matrices.copyViewProjection(CombatantWorldMatrices.Projection.RENDER, VIEW_PROJECTION)) {
            boolean bounded = true;
            NativeDrawScissor union = null;
            for (Ripple ripple : ripples) {
                double footprint = ripple.footprint();
                double envelope = ripple.envelope();
                double glowWidth = settings.glowWidth();
                double glowHeight = settings.glowHeight();
                double halfWidth = Math.max(Math.max(ripple.width(), 1e-4) * 1.6, footprint * 0.10) * glowWidth;
                double heightExtent = footprint * glowHeight * envelope;
                double margin = Math.max(0.0, halfWidth) * 2.3 + footprint * 0.07;
                if (!Double.isFinite(footprint) || !Double.isFinite(envelope) || !Double.isFinite(glowWidth)
                        || !Double.isFinite(glowHeight) || !Double.isFinite(margin) || !Double.isFinite(heightExtent)) {
                    bounded = false;
                    break;
                }
                double horizontal = (double) ripple.radius() + Math.max((double) ripple.width(), margin) + 0.05;
                double safeMargin = Math.max(0.0, margin);
                double bottom = ripple.center().y - safeMargin - 0.05;
                double top = ripple.center().y + Math.max(0.0, heightExtent) + safeMargin + 0.05;
                if (!Double.isFinite(horizontal) || horizontal < 0.0
                        || !Double.isFinite(bottom) || !Double.isFinite(top)) {
                    bounded = false;
                    break;
                }
                AABB bounds = new AABB(
                        ripple.center().x - horizontal, bottom, ripple.center().z - horizontal,
                        ripple.center().x + horizontal, top, ripple.center().z + horizontal
                );
                NativeDrawScissor piece = WorldPostProcessRegion.project(
                        VIEW_PROJECTION, camera, bounds, width, height, 2.0);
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
        float time = (System.nanoTime() % 628_318_530_718L) * 1.0e-9f;
        WRITER.mat4("u_InvViewProj", 0, INVERSE_VIEW_PROJECTION)
                .vec4("u_Frame", ripples.size(), time, settings.warp, settings.chromatic)
                .vec4("u_Material", settings.saturation, settings.tint, settings.glowHeight, settings.glowWidth)
                .vec4("u_Glow", settings.glowTint, settings.glowAlpha, settings.depthTest ? 1.0f : 0.0f, 0.0f)
                .vec4("u_DepthTransform", reverseZ ? 1.0f : 2.0f, reverseZ ? 0.0f : -1.0f, 0.0f, 0.0f);
        int index = 0;
        for (Ripple ripple : ripples) {
            Vec3 center = ripple.center.subtract(camera);
            WRITER.vec4("u_Ripples", index++, (float) center.x, (float) center.y, (float) center.z, ripple.radius);
            WRITER.vec4("u_Ripples", index++, ripple.width, ripple.footprint, ripple.envelope, ripple.strength);
            WRITER.vec4("u_Ripples", index++, ripple.seed, 0.0f, 0.0f, 0.0f);
            putColor(index++, ripple.color0);
            putColor(index++, ripple.color1);
            putColor(index++, ripple.color2);
            putColor(index++, ripple.color3);
        }
        while (index < MAX_RIPPLES * VECTORS_PER_RIPPLE) {
            WRITER.vec4("u_Ripples", index++, 0.0f, 0.0f, 0.0f, 0.0f);
        }
        var uniform = WRITER.upload(1);
        execution.rhi().drawFullscreen(FullscreenDrawCommand.builder("Combatant distortion ripples")
                .colorAttachment(execution.destination())
                .pipeline(execution.destination().texture().getFormat() == GpuFormat.RGBA16_FLOAT
                        ? ScreenEffectPipelines.POSTPROCESS_DISTORTION_RIPPLE_HDR
                        : ScreenEffectPipelines.POSTPROCESS_DISTORTION_RIPPLE)
                .uniform("DistortionRipples", uniform)
                .sampler("u_Texture", execution.source(), PostProcessManager.getSampler())
                .sampler("u_Depth", settings.depthTest ? depth : execution.source(),
                        RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST))
                .scissor(region)
                .build());
        return region != null ? PostProcessRenderResult.region(region) : PostProcessRenderResult.FULL;
    }

    private static void putColor(int index, int argb) {
        WRITER.vec4("u_Ripples", index, ((argb >>> 16) & 255) / 255.0f, ((argb >>> 8) & 255) / 255.0f,
                (argb & 255) / 255.0f, ((argb >>> 24) & 255) / 255.0f);
    }
}
