/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.renderer.ui.BlurSource;
import combatant.client.render.engine.renderer.ui.DrawBatch;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.batch.UiRenderDescriptor;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.renderer.ui.draw.impl.UiProjectedRaster;
import combatant.client.render.engine.renderer.ui.primitive.UiBlurComponent;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiSquircleProfile;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.uniform.MeshBuilder;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;

import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.clamp01;
import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.clampChamfer;

public final class UiBlurEncoder {
    private final UiDrawContext context;


    public UiBlurEncoder(UiDrawContext context) {
        this.context = context;
    }

    private double drawOpacity() {
        return context.effectiveOpacity();
    }

    public void blurRect(double x, double y, double w, double h,
                         float radius, float quality, float brightness, float alpha, int ignoredTintRgb) {
        blurRect(x, y, w, h, radius, quality, brightness, alpha, ignoredTintRgb, UiBatchDescriptors.BLUR);
    }

    public void backdropBlurRect(double x, double y, double w, double h,
                                 float radius, float quality, float brightness, float alpha) {
        backdropBlurRectCorners(x, y, w, h, radius, radius, radius, radius,
                quality, brightness, alpha);
    }

    public void backdropBlurRectCorners(double x, double y, double w, double h,
                                        float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                        float quality, float brightness, float alpha) {
        if (w <= 0.0 || h <= 0.0 || alpha <= 0.001f) return;

        float rTL = Math.max(0.0f, radiusTL);
        float rTR = Math.max(0.0f, radiusTR);
        float rBR = Math.max(0.0f, radiusBR);
        float rBL = Math.max(0.0f, radiusBL);
        UiRect blurBounds = UiRect.of(x, y, w, h);
        UiBlurQuality blurQuality = UiBackdropState.DEFAULT_LIQUID_GLASS_BLUR_QUALITY;
        float blurOffset = UiBackdropState.LIQUID_GLASS_KAWASE_OFFSET_PX;
        UiBackdropRequest backdrop = UiBackdropRequest.capturedSceneBlur(
                blurBounds, blurQuality, blurOffset);
        context.record(UiCommandKind.EFFECT_REGION);
        BlurSource source = getBlurSource();
        if (source == null) return;

        boolean auto = context.beginAutoBatch();
        try {
            DrawBatch batch = context.batches().getOrCreateBlur(
                    UiBatchDescriptors.BLUR_CORNERS, source.view, source.sampler,
                    blurQuality, blurOffset, backdrop);
            if (batch == null) return;
            MeshBuilder mesh = batch.mesh;
            mesh.alpha = 1.0;

            float finalAlpha = clamp01((float) (alpha * drawOpacity()));
            if (finalAlpha <= 0.001f) return;
            int a = Math.max(0, Math.min(255, Math.round(finalAlpha * 255.0f)));
            float smoothness = 2.0f;

            mesh.ensureQuadCapacity();
            int i1 = mesh.vec2(x, y).local2(x, y).color(255, 255, 255, a)
                    .vec4(x, y, w, h).vec4(rTL, rTR, rBR, rBL)
                    .vec4(quality, brightness, smoothness, 0.0f).next();
            int i2 = mesh.vec2(x, y + h).local2(x, y + h).color(255, 255, 255, a)
                    .vec4(x, y, w, h).vec4(rTL, rTR, rBR, rBL)
                    .vec4(quality, brightness, smoothness, 0.0f).next();
            int i3 = mesh.vec2(x + w, y + h).local2(x + w, y + h).color(255, 255, 255, a)
                    .vec4(x, y, w, h).vec4(rTL, rTR, rBR, rBL)
                    .vec4(quality, brightness, smoothness, 0.0f).next();
            int i4 = mesh.vec2(x + w, y).local2(x + w, y).color(255, 255, 255, a)
                    .vec4(x, y, w, h).vec4(rTL, rTR, rBR, rBL)
                    .vec4(quality, brightness, smoothness, 0.0f).next();
            mesh.quad(i1, i2, i3, i4);
        } finally {
            context.endAutoBatch(auto);
        }
    }

    public void blurSquircle(double x, double y, double w, double h,
                             UiSquircleProfile profile,
                             float quality, float brightness, float alpha, int ignoredTintRgb) {
        UiSquircleProfile safe = profile != null ? profile : UiSquircleProfile.STANDARD;
        blurSquircle(x, y, w, h, safe.exponent(), quality, brightness, alpha, ignoredTintRgb);
    }

    public void blurSquircle(double x, double y, double w, double h,
                             float exponent,
                             float quality, float brightness, float alpha, int ignoredTintRgb) {
        if (w <= 0.0 || h <= 0.0 || alpha <= 0.001f) return;
        UiBoxShape box = UiBoxShape.squircle(x, y, w, h, exponent);
        UiBlurQuality blurQuality = UiGlassEncoder.legacyBlurQuality(quality);
        float blurOffset = UiGlassEncoder.legacyKawaseOffset(quality);
        UiBackdropRequest backdrop = UiBackdropRequest.currentTargetBlur(
                box.bounds(), blurQuality, blurOffset);
        context.record(UiCommandKind.EFFECT_REGION);
        BlurSource source = getBlurSource();
        if (source == null) return;

        boolean auto = context.beginAutoBatch();
        try {
            DrawBatch batch = context.batches().getOrCreateBlur(UiBatchDescriptors.BLUR, source.view, source.sampler,
                    blurQuality, blurOffset, backdrop);
            if (batch == null) return;
            MeshBuilder mesh = batch.mesh;
            mesh.alpha = 1.0;
            float finalAlpha = (float) (alpha * drawOpacity());
            float encodedShape = -1000.0f - box.squircleExponent();
            mesh.ensureQuadCapacity();
            int i1 = mesh.vec2(x, y).local2(x, y).color(255, 255, 255, 255).vec4(x, y, w, h).vec4(encodedShape, quality, brightness, finalAlpha).next();
            int i2 = mesh.vec2(x, y + h).local2(x, y + h).color(255, 255, 255, 255).vec4(x, y, w, h).vec4(encodedShape, quality, brightness, finalAlpha).next();
            int i3 = mesh.vec2(x + w, y + h).local2(x + w, y + h).color(255, 255, 255, 255).vec4(x, y, w, h).vec4(encodedShape, quality, brightness, finalAlpha).next();
            int i4 = mesh.vec2(x + w, y).local2(x + w, y).color(255, 255, 255, 255).vec4(x, y, w, h).vec4(encodedShape, quality, brightness, finalAlpha).next();
            mesh.quad(i1, i2, i3, i4);
        } finally {
            context.endAutoBatch(auto);
        }
    }

    private void blurRect(double x, double y, double w, double h,
                          float radius, float quality, float brightness, float alpha, int ignoredTintRgb,
                          UiRenderDescriptor batchType) {
        if (w <= 0.0 || h <= 0.0 || alpha <= 0.001f) return;
        submitBlurRects(List.of(UiRect.of(x, y, w, h)), radius, quality, brightness, alpha, batchType);
    }

    public void blurRects(List<UiRect> regions, float quality, float brightness, float alpha) {
        submitBlurRects(regions, 0f, quality, brightness, alpha, UiBatchDescriptors.BLUR);
    }

    private void submitBlurRects(List<UiRect> regions, float radius, float quality, float brightness,
                                 float alpha, UiRenderDescriptor batchType) {
        if (regions.isEmpty() || alpha <= 0.001f) return;
        UiRect capture = null;
        UiRect[] rasters = new UiRect[regions.size()];
        for (int i = 0; i < regions.size(); i++) {
            UiRect region = regions.get(i);
            if (region.width() <= 0f || region.height() <= 0f) continue;
            UiRect raster = UiProjectedRaster.padded(region, 0f);
            rasters[i] = raster;
            capture = UiProjectedRaster.union(capture, UiProjectedRaster.projected(raster));
        }
        if (capture == null) return;
        UiBlurQuality blurQuality = UiGlassEncoder.legacyBlurQuality(quality);
        float blurOffset = UiGlassEncoder.legacyKawaseOffset(quality);
        UiBackdropRequest backdrop = UiBackdropRequest.currentTargetBlur(capture, blurQuality, blurOffset);
        context.record(UiCommandKind.EFFECT_REGION);
        BlurSource source = getBlurSource();
        if (source == null) return;
        boolean auto = context.beginAutoBatch();
        try {
            DrawBatch batch = context.batches().getOrCreateBlur(batchType, source.view, source.sampler,
                    blurQuality, blurOffset, backdrop);
            if (batch == null) return;
            MeshBuilder mesh = batch.mesh;
            mesh.alpha = 1.0;
            float finalAlpha = clamp01((float) (alpha * drawOpacity()));
            for (int i = 0; i < regions.size(); i++) {
                UiRect raster = rasters[i];
                if (raster == null) continue;
                UiRect region = regions.get(i);
                double left = raster.x(), top = raster.y();
                double right = (double) raster.x() + raster.width(), bottom = (double) raster.y() + raster.height();
                mesh.ensureQuadCapacity();
                int a = blurVertex(mesh, left, top, region, radius, quality, brightness, finalAlpha);
                int b = blurVertex(mesh, left, bottom, region, radius, quality, brightness, finalAlpha);
                int c = blurVertex(mesh, right, bottom, region, radius, quality, brightness, finalAlpha);
                int d = blurVertex(mesh, right, top, region, radius, quality, brightness, finalAlpha);
                mesh.quad(a, b, c, d);
            }
        } finally {
            context.endAutoBatch(auto);
        }
    }

    private static int blurVertex(MeshBuilder mesh, double x, double y, UiRect bounds,
                                  float radius, float quality, float brightness, float alpha) {
        return mesh.vec2(x, y).local2(x, y).color(255, 255, 255, 255)
                .vec4(bounds.x(), bounds.y(), bounds.width(), bounds.height())
                .vec4(radius, quality, brightness, alpha).next();
    }

    public void blurChamferedRect(double x, double y, double w, double h,
                                  double chamfer, float quality, float brightness, float alpha, int ignoredTintRgb) {
        if (w <= 0.0 || h <= 0.0) return;
        if (alpha <= 0.001f) return;
        float cut = clampChamfer(chamfer, w, h);
        if (cut <= 0.0f) {
            blurRect(x, y, w, h, 0.0f, quality, brightness, alpha, ignoredTintRgb);
            return;
        }
        blurRect(x, y, w, h, -cut, quality, brightness, alpha, ignoredTintRgb);
    }

    public void blurComposite(Consumer<UiBlurComponent.BlurComposite> consumer) {
        if (consumer == null) return;

        BlurSource source = getBlurSource();
        if (source == null) return;

        UiBackdropRequest backdrop = UiBackdropRequest.currentTargetBlur(
                null, UiBlurQuality.MEDIUM, UiBackdropState.DEFAULT_KAWASE_OFFSET_PX);

        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreateBlur(UiBatchDescriptors.BLUR_CORNERS, source.view, source.sampler,
                UiBackdropState.DEFAULT_BLUR_QUALITY, UiBackdropState.DEFAULT_KAWASE_OFFSET_PX, backdrop);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }

        MeshBuilder mesh = batch.mesh;
        mesh.alpha = 1.0;

        try {
            consumer.accept(new BlurComposite(mesh, (float) drawOpacity()));
        } finally {
            context.endAutoBatch(auto);
        }
    }

    private BlurSource getBlurSource() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return null;
        RenderTarget fb = mc.gameRenderer.mainRenderTarget();
        if (fb == null) return null;
        GpuTextureView src = fb.getColorTextureView();
        if (src == null) return null;
        GpuSampler sampler = PostProcessManager.getSampler();
        if (sampler == null) return null;
        return new BlurSource(src, sampler);
    }

    private static final class BlurComposite implements UiBlurComponent.BlurComposite {
        private final MeshBuilder mesh;
        private final float globalAlpha;

        private BlurComposite(MeshBuilder mesh, float globalAlpha) {
            this.mesh = mesh;
            this.globalAlpha = globalAlpha;
        }

        public void rect(double x, double y, double w, double h,
                         float quality, float brightness, float alpha, int ignoredTintRgb) {
            roundedRect(x, y, w, h, 0.0f, quality, brightness, alpha, ignoredTintRgb);
        }

        public void roundedRect(double x, double y, double w, double h,
                                float radius, float quality, float brightness, float alpha, int ignoredTintRgb) {
            roundedRectCorners(x, y, w, h, radius, radius, radius, radius, quality, brightness, alpha, ignoredTintRgb);
        }

        public void roundedRectCorners(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       float quality, float brightness, float alpha, int ignoredTintRgb) {
            if (w <= 0.0 || h <= 0.0) return;
            float finalAlpha = clamp01(alpha * globalAlpha);
            if (finalAlpha <= 0.001f) return;

            mesh.ensureQuadCapacity();

            int a = Math.max(0, Math.min(255, Math.round(finalAlpha * 255.0f)));

            float smoothness = 2.0f;

            int i1 = mesh.vec2(x, y).local2(x, y).color(255, 255, 255, a)
                    .vec4(x, y, w, h)
                    .vec4(radiusTL, radiusTR, radiusBR, radiusBL)
                    .vec4(quality, brightness, smoothness, 0.0f)
                    .next();
            int i2 = mesh.vec2(x, y + h).local2(x, y + h).color(255, 255, 255, a)
                    .vec4(x, y, w, h)
                    .vec4(radiusTL, radiusTR, radiusBR, radiusBL)
                    .vec4(quality, brightness, smoothness, 0.0f)
                    .next();
            int i3 = mesh.vec2(x + w, y + h).local2(x + w, y + h).color(255, 255, 255, a)
                    .vec4(x, y, w, h)
                    .vec4(radiusTL, radiusTR, radiusBR, radiusBL)
                    .vec4(quality, brightness, smoothness, 0.0f)
                    .next();
            int i4 = mesh.vec2(x + w, y).local2(x + w, y).color(255, 255, 255, a)
                    .vec4(x, y, w, h)
                    .vec4(radiusTL, radiusTR, radiusBR, radiusBL)
                    .vec4(quality, brightness, smoothness, 0.0f)
                    .next();
            mesh.quad(i1, i2, i3, i4);
        }
    }
}
