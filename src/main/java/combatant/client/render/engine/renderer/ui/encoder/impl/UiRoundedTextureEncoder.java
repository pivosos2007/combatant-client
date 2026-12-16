/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.renderer.ui.DrawBatch;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.ui.material.UiTexturePlacement;
import combatant.client.render.helpers.ClipFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;

import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.clampRoundedRadius;
import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.computeLinearGradientColors;

public final class UiRoundedTextureEncoder {
    private final UiDrawContext context;
    private final int[] gradientTmp = new int[4];

    public UiRoundedTextureEncoder(UiDrawContext context) {
        this.context = context;
    }

    private double drawOpacity() {
        return context.opacity();
    }

    public void roundedTexRect(double x, double y, double w, double h,
                               float radius, float softness,
                               double texX1, double texY1, double texX2, double texY2,
                               int argb, GpuTextureView samplerView, GpuSampler sampler) {
        emit(x, y, w, h, radius, softness, texX1, texY1, texX2, texY2,
                argb, argb, argb, argb, false, false, samplerView, sampler);
    }

    public void roundedTexMaskRect(double x, double y, double w, double h,
                                   float radius, float softness,
                                   double texX1, double texY1, double texX2, double texY2,
                                   int argb, GpuTextureView samplerView, GpuSampler sampler) {
        emit(x, y, w, h, radius, softness, texX1, texY1, texX2, texY2,
                argb, argb, argb, argb, true, false, samplerView, sampler);
    }

    public void roundedTexMaskRectGradient(double x, double y, double w, double h,
                                           float radius, float softness,
                                           double texX1, double texY1, double texX2, double texY2,
                                           int startArgb, int endArgb, float angleDeg,
                                           GpuTextureView samplerView, GpuSampler sampler) {
        if (samplerView == null || sampler == null) return;
        computeLinearGradientColors((float) w, (float) h, startArgb, endArgb, angleDeg, 0.0f, gradientTmp);
        emit(x, y, w, h, radius, softness, texX1, texY1, texX2, texY2,
                gradientTmp[0], gradientTmp[1], gradientTmp[2], gradientTmp[3], true, false, samplerView, sampler);
    }

    /**
     * Emits sampled content inside the caller's already admitted analytic geometry clip.
     * The fitted rect defines UV and mask-tint coordinates, not rounded geometry. The caller
     * owns the active clip and the texture borrow for the ordered recording.
     */
    public void coveredTexRect(UiTexturePlacement.Resolved placement, int tint, boolean mask,
                               boolean gradient, int startArgb, int endArgb, float angleDeg,
                               GpuTextureView samplerView, GpuSampler sampler) {
        if (!ClipFunction.isShapeClipActive() || !context.batches().isActive()) {
            throw new IllegalStateException("Covered texture requires an analytic clip and active ordered recording");
        }
        var b = placement.bounds();
        var uv = placement.uv();
        int tl = tint, tr = tint, br = tint, bl = tint;
        if (mask && gradient) {
            computeLinearGradientColors(b.width(), b.height(), startArgb, endArgb, angleDeg, 0f, gradientTmp);
            tl = gradientTmp[0]; tr = gradientTmp[1]; br = gradientTmp[2]; bl = gradientTmp[3];
        }
        emit(b.x(), b.y(), b.width(), b.height(), 0f, 0f, uv.u0(), uv.v0(), uv.u1(), uv.v1(),
                tl, tr, br, bl, mask, true, samplerView, sampler);
    }

    private void emit(double x, double y, double w, double h, float radius, float softness,
                      double u0, double v0, double u1, double v1,
                      int tl, int tr, int br, int bl, boolean mask, boolean independentCoverage,
                      GpuTextureView view, GpuSampler sampler) {
        if (view == null || sampler == null) return;
        context.record(UiCommandKind.TEXTURE);
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.TEXTURED_SHAPE, view, sampler);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();
        mesh.ensureQuadCapacity();
        float clampedRadius = clampRoundedRadius(radius, w, h);
        float maskFlag = mask ? 1f : 0f;
        float coverageFlag = independentCoverage ? 1f : 0f;
        int i1 = vertex(mesh, x, y, u0, v0, tl, x, y, w, h, clampedRadius, softness, maskFlag, coverageFlag);
        int i2 = vertex(mesh, x, y + h, u0, v1, bl, x, y, w, h, clampedRadius, softness, maskFlag, coverageFlag);
        int i3 = vertex(mesh, x + w, y + h, u1, v1, br, x, y, w, h, clampedRadius, softness, maskFlag, coverageFlag);
        int i4 = vertex(mesh, x + w, y, u1, v0, tr, x, y, w, h, clampedRadius, softness, maskFlag, coverageFlag);
        mesh.quad(i1, i2, i3, i4);
        context.endAutoBatch(auto);
    }

    private static int vertex(MeshBuilder mesh, double x, double y, double u, double v, int argb,
                              double bx, double by, double w, double h, float radius, float softness,
                              float maskFlag, float coverageFlag) {
        return mesh.vec2(x, y).raw2(u, v).local2(x, y)
                .color((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF, (argb >>> 24) & 0xFF)
                .vec4(bx, by, w, h).vec4(radius, softness, maskFlag, coverageFlag).next();
    }

    public void roundedTexRect(double x, double y, double w, double h,
                               float radius, float softness, int argb,
                               Identifier textureId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || textureId == null) return;
        AbstractTexture tex = mc.getTextureManager().getTexture(textureId);
        if (tex == null) return;
        GpuTextureView view = tex.getTextureView();
        GpuSampler sampler = tex.getSampler();
        if (view == null || sampler == null) return;
        roundedTexRect(x, y, w, h, radius, 0.0f, 0, 0, 1, 1, argb, view, sampler);
    }

    public void roundedTexRect(double x, double y, double w, double h,
                               float radius, int argb,
                               Identifier textureId) {
        roundedTexRect(x, y, w, h, radius, 0.0f, argb, textureId);
    }

    public void roundedTexMaskRect(double x, double y, double w, double h,
                                   float radius, float softness, int argb,
                                   Identifier textureId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || textureId == null) return;
        AbstractTexture tex = mc.getTextureManager().getTexture(textureId);
        if (tex == null) return;
        GpuTextureView view = tex.getTextureView();
        GpuSampler sampler = tex.getSampler();
        if (view == null || sampler == null) return;
        roundedTexMaskRect(x, y, w, h, radius, 0.0f, 0, 0, 1, 1, argb, view, sampler);
    }

    public void roundedTexMaskRect(double x, double y, double w, double h,
                                   float radius, int argb,
                                   Identifier textureId) {
        roundedTexMaskRect(x, y, w, h, radius, 0.0f, argb, textureId);
    }

    public void roundedTexMaskRectGradient(double x, double y, double w, double h,
                                           float radius, float softness,
                                           int startArgb, int endArgb, float angleDeg,
                                           Identifier textureId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || textureId == null) return;
        AbstractTexture tex = mc.getTextureManager().getTexture(textureId);
        if (tex == null) return;
        GpuTextureView view = tex.getTextureView();
        GpuSampler sampler = tex.getSampler();
        if (view == null || sampler == null) return;
        roundedTexMaskRectGradient(x, y, w, h, radius, softness, 0, 0, 1, 1,
                startArgb, endArgb, angleDeg, view, sampler);
    }

    public void roundedTexRect(double x, double y, double w, double h,
                               float radius, float softness,
                               double texX1, double texY1, double texX2, double texY2,
                               int argb, Identifier textureId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || textureId == null) return;
        AbstractTexture tex = mc.getTextureManager().getTexture(textureId);
        if (tex == null) return;
        GpuTextureView view = tex.getTextureView();
        GpuSampler sampler = tex.getSampler();
        if (view == null || sampler == null) return;
        roundedTexRect(x, y, w, h, radius, 0.0f, texX1, texY1, texX2, texY2, argb, view, sampler);
    }

    public void roundedTexMaskRect(double x, double y, double w, double h,
                                   float radius, float softness,
                                   double texX1, double texY1, double texX2, double texY2,
                                   int argb, Identifier textureId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || textureId == null) return;
        AbstractTexture tex = mc.getTextureManager().getTexture(textureId);
        if (tex == null) return;
        GpuTextureView view = tex.getTextureView();
        GpuSampler sampler = tex.getSampler();
        if (view == null || sampler == null) return;
        roundedTexMaskRect(x, y, w, h, radius, 0.0f, texX1, texY1, texX2, texY2, argb, view, sampler);
    }
}
