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
        if (samplerView == null || sampler == null) return;

        context.record(UiCommandKind.TEXTURE);
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.TEXTURED_SHAPE, samplerView, sampler);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();

        mesh.ensureQuadCapacity();

        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        float clampedRadius = clampRoundedRadius(radius, w, h);
        int i1 = mesh.vec2(x, y).raw2(texX1, texY1).local2(x, y).color(r, g, b, a).vec4(x, y, w, h).vec4(clampedRadius, softness, 0f, 0f).next();
        int i2 = mesh.vec2(x, y + h).raw2(texX1, texY2).local2(x, y + h).color(r, g, b, a).vec4(x, y, w, h).vec4(clampedRadius, softness, 0f, 0f).next();
        int i3 = mesh.vec2(x + w, y + h).raw2(texX2, texY2).local2(x + w, y + h).color(r, g, b, a).vec4(x, y, w, h).vec4(clampedRadius, softness, 0f, 0f).next();
        int i4 = mesh.vec2(x + w, y).raw2(texX2, texY1).local2(x + w, y).color(r, g, b, a).vec4(x, y, w, h).vec4(clampedRadius, softness, 0f, 0f).next();
        mesh.quad(i1, i2, i3, i4);

        context.endAutoBatch(auto);
    }

    public void roundedTexMaskRect(double x, double y, double w, double h,
                                   float radius, float softness,
                                   double texX1, double texY1, double texX2, double texY2,
                                   int argb, GpuTextureView samplerView, GpuSampler sampler) {
        if (samplerView == null || sampler == null) return;

        context.record(UiCommandKind.TEXTURE);
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.TEXTURED_SHAPE, samplerView, sampler);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();

        mesh.ensureQuadCapacity();

        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        float clampedRadius = clampRoundedRadius(radius, w, h);
        int i1 = mesh.vec2(x, y).raw2(texX1, texY1).local2(x, y).color(r, g, b, a).vec4(x, y, w, h).vec4(clampedRadius, softness, 1f, 0f).next();
        int i2 = mesh.vec2(x, y + h).raw2(texX1, texY2).local2(x, y + h).color(r, g, b, a).vec4(x, y, w, h).vec4(clampedRadius, softness, 1f, 0f).next();
        int i3 = mesh.vec2(x + w, y + h).raw2(texX2, texY2).local2(x + w, y + h).color(r, g, b, a).vec4(x, y, w, h).vec4(clampedRadius, softness, 1f, 0f).next();
        int i4 = mesh.vec2(x + w, y).raw2(texX2, texY1).local2(x + w, y).color(r, g, b, a).vec4(x, y, w, h).vec4(clampedRadius, softness, 1f, 0f).next();
        mesh.quad(i1, i2, i3, i4);

        context.endAutoBatch(auto);
    }

    public void roundedTexMaskRectGradient(double x, double y, double w, double h,
                                           float radius, float softness,
                                           double texX1, double texY1, double texX2, double texY2,
                                           int startArgb, int endArgb, float angleDeg,
                                           GpuTextureView samplerView, GpuSampler sampler) {
        if (samplerView == null || sampler == null) return;

        context.record(UiCommandKind.TEXTURE);
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.TEXTURED_SHAPE, samplerView, sampler);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();
        mesh.ensureQuadCapacity();

        computeLinearGradientColors((float) w, (float) h, startArgb, endArgb, angleDeg, 0.0f, gradientTmp);
        int tl = gradientTmp[0];
        int tr = gradientTmp[1];
        int br = gradientTmp[2];
        int bl = gradientTmp[3];
        float clampedRadius = clampRoundedRadius(radius, w, h);
        int i1 = mesh.vec2(x, y).raw2(texX1, texY1).local2(x, y)
                .color((tl >>> 16) & 0xFF, (tl >>> 8) & 0xFF, tl & 0xFF, (tl >>> 24) & 0xFF)
                .vec4(x, y, w, h).vec4(clampedRadius, softness, 1f, 0f).next();
        int i2 = mesh.vec2(x, y + h).raw2(texX1, texY2).local2(x, y + h)
                .color((bl >>> 16) & 0xFF, (bl >>> 8) & 0xFF, bl & 0xFF, (bl >>> 24) & 0xFF)
                .vec4(x, y, w, h).vec4(clampedRadius, softness, 1f, 0f).next();
        int i3 = mesh.vec2(x + w, y + h).raw2(texX2, texY2).local2(x + w, y + h)
                .color((br >>> 16) & 0xFF, (br >>> 8) & 0xFF, br & 0xFF, (br >>> 24) & 0xFF)
                .vec4(x, y, w, h).vec4(clampedRadius, softness, 1f, 0f).next();
        int i4 = mesh.vec2(x + w, y).raw2(texX2, texY1).local2(x + w, y)
                .color((tr >>> 16) & 0xFF, (tr >>> 8) & 0xFF, tr & 0xFF, (tr >>> 24) & 0xFF)
                .vec4(x, y, w, h).vec4(clampedRadius, softness, 1f, 0f).next();
        mesh.quad(i1, i2, i3, i4);

        context.endAutoBatch(auto);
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
