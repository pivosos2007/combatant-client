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
import combatant.client.render.engine.ui.effect.UiContentBlur;
import combatant.client.render.engine.ui.geometry.UiSquircleProfile;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.uniform.MeshBuilder;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;

import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.clamp01;
import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.clampChamfer;
import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.computeLinearGradientColors;

public final class UiBlurEncoder {
    private final UiDrawContext context;
    private final int[] maskCorners = new int[4];


    public UiBlurEncoder(UiDrawContext context) {
        this.context = context;
    }

    private double drawOpacity() {
        return context.effectiveOpacity();
    }

    public void blurRect(double x, double y, double w, double h,
                         float radius, float quality, float brightness, float alpha, int ignoredTintRgb) {
        if (w <= 0.0 || h <= 0.0 || alpha <= 0.001f) return;
        blurMaskedRect(UiRect.of(x, y, w, h), radius, UiBackdropRequest.SceneSource.CURRENT_TARGET,
                UiGlassEncoder.legacyBlurQuality(quality), UiGlassEncoder.legacyKawaseOffset(quality),
                brightness, alpha, null);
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

        float finalAlpha = clamp01((float) (alpha * drawOpacity()));
        if (!(finalAlpha > 0.001f)) return;
        UiRect bounds = UiRect.of(x, y, w, h);
        if (!validBlurBounds(bounds)) return;
        UiRect raster = UiProjectedRaster.padded(bounds, 0f);
        if (!validBlurBounds(raster)) return;
        UiBackdropRequest backdrop = capturedCornerBackdrop(raster);
        UiBackdropRequest.BlurParameters profile = backdrop.sceneBlur();
        context.record(UiCommandKind.EFFECT_REGION);
        BlurSource source = getBlurSource();
        if (source == null) return;

        boolean auto = context.beginAutoBatch();
        try {
            DrawBatch batch = context.batches().getOrCreateBlur(
                    UiBatchDescriptors.BLUR_CORNERS, source.view, source.sampler,
                    profile.quality(), profile.offsetPx(), backdrop);
            if (batch == null) return;
            MeshBuilder mesh = batch.mesh;
            mesh.alpha = 1.0;

            appendBlurCornersQuad(mesh, bounds, raster, radiusTL, radiusTR, radiusBR, radiusBL,
                    quality, brightness, finalAlpha);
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
        blurMaskedRect(box.bounds(), -1000.0f - box.squircleExponent(),
                UiBackdropRequest.SceneSource.CURRENT_TARGET,
                UiGlassEncoder.legacyBlurQuality(quality), UiGlassEncoder.legacyKawaseOffset(quality),
                brightness, alpha, null);
    }

    public void blurMaskedRect(UiRect bounds, float radius, UiBackdropRequest.SceneSource sceneSource,
                               UiBlurQuality quality, float offsetPx, float brightness, float alpha, UiPaint mask) {
        blurMaskedRect(bounds, radius, sceneSource, quality, offsetPx, brightness, alpha, mask, null);
    }

    /** Records spatial filtering with the same geometry, mask, clip and ordered source as uniform blur. */
    public void blurSpatialMaskedRect(UiRect bounds, float radius, UiBackdropRequest.SceneSource source,
                                      UiContentBlur filter, float brightness, float alpha, UiPaint mask) {
        if (!filter.active()) return;
        blurMaskedRect(bounds, radius, source, UiBlurQuality.DEFAULT, 0f, brightness, alpha, mask, filter);
    }

    private void blurMaskedRect(UiRect bounds, float radius, UiBackdropRequest.SceneSource sceneSource,
                                UiBlurQuality quality, float offsetPx, float brightness, float alpha, UiPaint mask,
                                UiContentBlur spatial) {
        if (sceneSource != UiBackdropRequest.SceneSource.CAPTURED_SCENE
                && sceneSource != UiBackdropRequest.SceneSource.CURRENT_TARGET) {
            throw new IllegalArgumentException("Blur mask requires a captured scene or current target source");
        }
        if (!validBlurBounds(bounds)) return;
        float finalAlpha = clamp01((float) (alpha * drawOpacity()));
        if (!(finalAlpha > 0.001f)) return;
        int packedMask = packOpacityMask(mask, bounds.width(), bounds.height(), maskCorners);
        if (packedMask == 0) return;
        UiRect raster = UiProjectedRaster.padded(bounds, 0f);
        if (!validBlurBounds(raster)) return;
        UiRect capture = UiProjectedRaster.projected(raster);
        UiBackdropRequest backdrop = spatial != null ? UiBackdropRequest.spatialBlur(sceneSource, capture, spatial)
                : sceneSource == UiBackdropRequest.SceneSource.CAPTURED_SCENE
                ? UiBackdropRequest.capturedSceneBlur(capture, quality, offsetPx)
                : UiBackdropRequest.currentTargetBlur(capture, quality, offsetPx);
        UiBackdropRequest.BlurParameters profile = backdrop.sceneBlur();
        context.record(UiCommandKind.EFFECT_REGION);
        BlurSource source = getBlurSource();
        if (source == null) return;

        boolean auto = context.beginAutoBatch();
        try {
            DrawBatch batch = context.batches().getOrCreateBlur(UiBatchDescriptors.BLUR, source.view, source.sampler,
                    profile.quality(), profile.offsetPx(), backdrop);
            if (batch == null) return;
            MeshBuilder mesh = batch.mesh;
            mesh.alpha = 1.0;
            appendBlurQuad(mesh, bounds, raster, radius, profile.quality().id, brightness, finalAlpha, packedMask);
        } finally {
            context.endAutoBatch(auto);
        }
    }

    /**
     * RGBA stores the mask's TL/TR/BR/BL alpha values, constant over the quad. The blur
     * shader bilinearly reconstructs alpha from those four corners, which is exact for an
     * affine ramp but cannot represent stop clamping inside the reference box.
     */
    static int packOpacityMask(UiPaint mask, float width, float height, int[] corners) {
        if (mask == null) return -1;
        if (!Float.isFinite(width) || !Float.isFinite(height) || !(width > 0f) || !(height > 0f))
            throw new IllegalArgumentException("Blur opacity mask requires positive finite bounds");
        if (corners == null || corners.length < 4)
            throw new IllegalArgumentException("Blur opacity mask requires four corner slots");
        switch (mask.kind()) {
            case SOLID -> {
                int a = mask.solidColor() >>> 24;
                return a * 0x01010101;
            }
            case LINEAR_GRADIENT -> {
                if (!Float.isFinite(mask.angleDeg()) || !Float.isFinite(mask.offsetPx()))
                    throw new IllegalArgumentException("Blur opacity mask requires finite linear parameters");
                if (mask.offsetPx() != 0f)
                    throw new IllegalArgumentException(
                            "Blur opacity mask linear gradient cannot clamp inside its reference bounds");
                computeLinearGradientColors(width, height, mask.topLeft(), mask.topRight(),
                        mask.angleDeg(), 0f, corners);
            }
            case CORNER_GRADIENT -> {
                corners[0] = mask.topLeft();
                corners[1] = mask.topRight();
                corners[2] = mask.bottomRight();
                corners[3] = mask.bottomLeft();
            }
            default -> throw new IllegalArgumentException(
                    "Blur opacity mask requires solid, unshifted linear or corner paint");
        }
        return ((corners[0] >>> 24) << 24) | ((corners[1] >>> 24) << 16)
                | ((corners[2] >>> 24) << 8) | (corners[3] >>> 24);
    }

    public void blurRects(List<UiRect> regions, float quality, float brightness, float alpha) {
        submitBlurRects(regions, 0f, quality, brightness, alpha, UiBatchDescriptors.BLUR);
    }

    private void submitBlurRects(List<UiRect> regions, float radius, float quality, float brightness,
                                 float alpha, UiRenderDescriptor batchType) {
        if (regions.isEmpty() || alpha <= 0.001f) return;
        float finalAlpha = clamp01((float) (alpha * drawOpacity()));
        if (!(finalAlpha > 0.001f)) return;
        UiRect capture = null;
        UiRect[] rasters = new UiRect[regions.size()];
        for (int i = 0; i < regions.size(); i++) {
            UiRect region = regions.get(i);
            if (!validBlurBounds(region)) continue;
            UiRect raster = UiProjectedRaster.padded(region, 0f);
            if (!validBlurBounds(raster)) continue;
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
            for (int i = 0; i < regions.size(); i++) {
                UiRect raster = rasters[i];
                if (raster == null) continue;
                UiRect region = regions.get(i);
                appendBlurQuad(mesh, region, raster, radius, quality, brightness, finalAlpha, -1);
            }
        } finally {
            context.endAutoBatch(auto);
        }
    }

    static boolean validBlurBounds(UiRect bounds) {
        return bounds != null && Float.isFinite(bounds.x()) && Float.isFinite(bounds.y())
                && Float.isFinite(bounds.width()) && Float.isFinite(bounds.height())
                && bounds.width() > 0f && bounds.height() > 0f
                && Float.isFinite(bounds.x() + bounds.width()) && Float.isFinite(bounds.y() + bounds.height());
    }

    /** The capture footprint is the projection of the padded raster, not the shape's SDF bounds. */
    static UiBackdropRequest capturedCornerBackdrop(UiRect raster) {
        UiRect capture = UiProjectedRaster.projected(raster);
        // An unrepresentable projected extent conservatively requests the full captured scene.
        return UiBackdropRequest.capturedSceneBlur(validBlurBounds(capture) ? capture : null,
                UiBackdropState.DEFAULT_LIQUID_GLASS_BLUR_QUALITY,
                UiBackdropState.LIQUID_GLASS_KAWASE_OFFSET_PX);
    }

    private static void appendBlurCornersQuad(MeshBuilder mesh, UiRect bounds, UiRect raster,
                                              float tl, float tr, float br, float bl,
                                              float quality, float brightness, float alpha) {
        double left = raster.x(), top = raster.y();
        double right = (double) raster.x() + raster.width(), bottom = (double) raster.y() + raster.height();
        int a = Math.round(alpha * 255f);
        mesh.ensureQuadCapacity();
        int i1 = blurCornersVertex(mesh, left, top, bounds, tl, tr, br, bl, quality, brightness, a);
        int i2 = blurCornersVertex(mesh, left, bottom, bounds, tl, tr, br, bl, quality, brightness, a);
        int i3 = blurCornersVertex(mesh, right, bottom, bounds, tl, tr, br, bl, quality, brightness, a);
        int i4 = blurCornersVertex(mesh, right, top, bounds, tl, tr, br, bl, quality, brightness, a);
        mesh.quad(i1, i2, i3, i4);
    }

    private static int blurCornersVertex(MeshBuilder mesh, double x, double y, UiRect bounds,
                                         float tl, float tr, float br, float bl,
                                         float quality, float brightness, int alpha) {
        return mesh.vec2(x, y).local2(x, y).color(255, 255, 255, alpha)
                .vec4(bounds.x(), bounds.y(), bounds.width(), bounds.height())
                .vec4(Math.max(0f, tl), Math.max(0f, tr), Math.max(0f, br), Math.max(0f, bl))
                .vec4(quality, brightness, 2f, 0f).next();
    }

    private static void appendBlurQuad(MeshBuilder mesh, UiRect bounds, UiRect raster, float radius,
                                       float quality, float brightness, float alpha, int mask) {
        double left = raster.x(), top = raster.y();
        double right = (double) raster.x() + raster.width(), bottom = (double) raster.y() + raster.height();
        mesh.ensureQuadCapacity();
        int a = blurVertex(mesh, left, top, bounds, radius, quality, brightness, alpha, mask);
        int b = blurVertex(mesh, left, bottom, bounds, radius, quality, brightness, alpha, mask);
        int c = blurVertex(mesh, right, bottom, bounds, radius, quality, brightness, alpha, mask);
        int d = blurVertex(mesh, right, top, bounds, radius, quality, brightness, alpha, mask);
        mesh.quad(a, b, c, d);
    }

    private static int blurVertex(MeshBuilder mesh, double x, double y, UiRect bounds,
                                  float radius, float quality, float brightness, float alpha, int mask) {
        return mesh.vec2(x, y).local2(x, y)
                .color(mask >>> 24, (mask >>> 16) & 255, (mask >>> 8) & 255, mask & 255)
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
            UiRect bounds = UiRect.of(x, y, w, h);
            if (!validBlurBounds(bounds)) return;
            float finalAlpha = clamp01(alpha * globalAlpha);
            if (!(finalAlpha > 0.001f)) return;
            UiRect raster = UiProjectedRaster.padded(bounds, 0f);
            if (!validBlurBounds(raster)) return;
            appendBlurCornersQuad(mesh, bounds, raster, radiusTL, radiusTR, radiusBR, radiusBL,
                    quality, brightness, finalAlpha);
        }
    }
}
