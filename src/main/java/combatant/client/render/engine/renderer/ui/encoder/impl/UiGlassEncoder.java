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
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.renderer.ui.DrawBatch;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.renderer.ui.draw.impl.UiProjectedRaster;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.geometry.impl.UiCompoundSdf;
import combatant.client.render.engine.ui.geometry.impl.UiPrimitive;
import combatant.client.render.engine.ui.material.LiquidGlassPreset;
import combatant.client.render.engine.ui.material.UiGlassInteraction;
import combatant.client.render.engine.ui.material.UiGlassOpticsSpec;
import combatant.client.render.engine.ui.material.UiLiquidGlassMaterial;
import combatant.client.render.engine.uniform.MeshBuilder;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.clamp01;
import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.packLiquidGlassPayload;
import static combatant.client.render.engine.ui.geometry.UiCornerFit.normalizeQuadrantCircular;

public final class UiGlassEncoder {
    private final UiDrawContext context;
    private final float[] cornerRadiiTmp = new float[4];
    private final float[] primitivePointsTmp = new float[16];

    public UiGlassEncoder(UiDrawContext context) {
        this.context = context;
    }

    private double drawOpacity() {
        return context.effectiveOpacity();
    }

    public void liquidGlassCompound(UiCompoundSdf compound,
                                    int tintArgb,
                                    float glassAlpha,
                                    float blurAlpha,
                                    LiquidGlassPreset preset) {
        if (compound == null) return;
        LiquidGlassPreset safe = preset != null ? preset : LiquidGlassPreset.BALANCED;
        UiRect bounds = compound.bounds();
        double x = bounds.x();
        double y = bounds.y();
        double w = bounds.width();
        double h = bounds.height();
        if (w <= 0.0 || h <= 0.0) return;

        float effectiveDistort = safe.distortPx * clamp01(glassAlpha);
        UiBlurQuality preparedBlurQuality = context.backdrop().liquidGlassBlurQualityOverride != null
                ? context.backdrop().liquidGlassBlurQualityOverride : UiBackdropState.DEFAULT_LIQUID_GLASS_BLUR_QUALITY;
        float preparedBlurOffset = Float.isFinite(context.backdrop().liquidGlassBlurOffsetOverridePx)
                ? Math.max(0.0f, context.backdrop().liquidGlassBlurOffsetOverridePx) : UiBackdropState.LIQUID_GLASS_KAWASE_OFFSET_PX;
        UiRect glassBounds = UiProjectedRaster.projected(bounds);
        UiBackdropRequest backdrop = liquidGlassBackdrop(
                glassBounds, preparedBlurQuality, preparedBlurOffset,
                safe.thicknessPx, effectiveDistort, 0.0f);
        context.record(UiCommandKind.EFFECT_REGION);

        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        RenderTarget fb = mc.gameRenderer.mainRenderTarget();
        if (fb == null) return;
        GpuTextureView src = fb.getColorTextureView();
        if (src == null) return;
        GpuSampler sampler = PostProcessManager.getSampler();
        if (sampler == null) return;

        float[] payload = new float[16];
        int shapeMode;
        int sourceCount;
        if (compound.mode() == UiCompoundSdf.Mode.ISLAND_BLOB) {
            shapeMode = 2;
            sourceCount = compound.circleCount();
            for (int i = 0; i < sourceCount; i++) {
                UiCompoundSdf.Circle circle = compound.circle(i);
                int o = i * 4;
                payload[o] = (float) (circle.centerX() - x);
                payload[o + 1] = (float) (circle.centerY() - y);
                payload[o + 2] = (float) circle.radius();
            }
        } else {
            shapeMode = 3;
            sourceCount = 2;
            UiRect first = compound.firstBox();
            UiRect second = compound.secondBox();
            payload[0] = first.x() - bounds.x();
            payload[1] = first.y() - bounds.y();
            payload[2] = first.width();
            payload[3] = first.height();
            payload[4] = second.x() - bounds.x();
            payload[5] = second.y() - bounds.y();
            payload[6] = second.width();
            payload[7] = second.height();
            if (compound.mode() == UiCompoundSdf.Mode.SMOOTH_SQUIRCLE_UNION) {
                shapeMode = 4;
                payload[8] = compound.firstSquircleExponent();
                payload[9] = compound.secondSquircleExponent();
            } else {
                payload[8] = compound.firstRadius();
                payload[9] = compound.secondRadius();
            }
        }

        boolean auto = context.beginAutoBatch();
        try {
            DrawBatch batch = context.batches().getOrCreateBlur(UiBatchDescriptors.LIQUID_GLASS, src, sampler,
                    preparedBlurQuality, preparedBlurOffset, backdrop,
                    context.backdrop().backdropBlend, context.backdrop().liquidGlassMaterial.visual());
            if (batch != null) batch.includeGlassBounds(glassBounds);
            if (batch == null) {
                return;
            }
            MeshBuilder mesh = batch.mesh;
            mesh.alpha = drawOpacity();
            mesh.ensureQuadCapacity();

            int tintedGlass = combatant.client.render.engine.renderer.ui.draw.LiquidGlassTheme.tint(
                    tintArgb, materialOptics(context.backdrop().liquidGlassMaterial).themeBlend());
            int a = (tintArgb >>> 24) & 0xFF;
            int r = (tintedGlass >>> 16) & 0xFF;
            int g = (tintedGlass >>> 8) & 0xFF;
            int b = tintedGlass & 0xFF;
            UiGlassOpticsSpec optics = materialOptics(context.backdrop().liquidGlassMaterial);
            int finalA = Math.round(255.0f * clamp01(glassAlpha));
            float alphaPayload = materialTintStrength(context.backdrop().liquidGlassMaterial);
            float mix = 0.0f;
            float packedDistort = packLiquidGlassPayload(effectiveDistort, 2.0f, clamp01(blurAlpha), false);

            int i1 = appendLiquidGlassCompoundVertex(mesh, x, y, mix, packedDistort, r, g, b, finalA, bounds,
                    payload, sourceCount, compound.smoothing(), shapeMode, safe, alphaPayload, context.backdrop().liquidGlassMaterial);
            int i2 = appendLiquidGlassCompoundVertex(mesh, x, y + h, mix, packedDistort, r, g, b, finalA, bounds,
                    payload, sourceCount, compound.smoothing(), shapeMode, safe, alphaPayload, context.backdrop().liquidGlassMaterial);
            int i3 = appendLiquidGlassCompoundVertex(mesh, x + w, y + h, mix, packedDistort, r, g, b, finalA, bounds,
                    payload, sourceCount, compound.smoothing(), shapeMode, safe, alphaPayload, context.backdrop().liquidGlassMaterial);
            int i4 = appendLiquidGlassCompoundVertex(mesh, x + w, y, mix, packedDistort, r, g, b, finalA, bounds,
                    payload, sourceCount, compound.smoothing(), shapeMode, safe, alphaPayload, context.backdrop().liquidGlassMaterial);
            mesh.quad(i1, i2, i3, i4);
        } finally {
            context.endAutoBatch(auto);
        }
    }

    private static int appendLiquidGlassCompoundVertex(MeshBuilder mesh,
                                                       double x,
                                                       double y,
                                                       float fresnelMix,
                                                       float packedDistort,
                                                       int r,
                                                       int g,
                                                       int b,
                                                       int a,
                                                       UiRect bounds,
                                                       float[] payload,
                                                       int sourceCount,
                                                       float smoothing,
                                                       int shapeMode,
                                                       LiquidGlassPreset preset,
                                                       float alphaPayload,
                                                       UiLiquidGlassMaterial material) {
        UiGlassOpticsSpec optics = materialOptics(material);
        float p0x = payload[0], p0y = payload[1], p0z = payload[2], p0w = payload[3];
        float p3x, p3y, p3z, p3w;
        float p4x, p4y, p4z, p4w;
        float p5x, p5y, p5z, p5w;
        if (shapeMode == 2) {
            p3x = payload[4]; p3y = payload[5]; p3z = payload[6]; p3w = payload[7];
            p4x = payload[8]; p4y = payload[9]; p4z = payload[10]; p4w = payload[11];
            p5x = payload[12]; p5y = payload[13]; p5z = payload[14]; p5w = payload[15];
        } else {
            p3x = payload[4]; p3y = payload[5]; p3z = payload[6]; p3w = payload[7];
            p4x = payload[8]; p4y = payload[9]; p4z = 0.0f; p4w = 0.0f;
            p5x = p5y = p5z = p5w = 0.0f;
        }
        return mesh.vec2(x, y).raw2(fresnelMix, packedDistort).local2(x, y).color(r, g, b, a)
                .vec4(bounds.x(), bounds.y(), bounds.width(), bounds.height())
                .vec4(p0x, p0y, p0z, p0w)
                .vec4(optics.opticalThickness(), optics.refractiveIndex(), optics.surfaceRoughness(), alphaPayload)
                .vec4(p3x, p3y, p3z, p3w)
                .vec4(p4x, p4y, p4z, p4w)
                .vec4(p5x, p5y, p5z, p5w)
                .vec4(sourceCount, smoothing, packGlassOpticalFlags(optics), shapeMode)
                .vec4(optics.chromaticAberration(), materialGlassFrost(material),
                        optics.filmThicknessNm(), optics.filmStrength())
                .vec4(optics.mode().shaderId(), optics.refraction(), optics.bevelWidth(), optics.bevelDepth())
                .vec4(optics.interactionStrength(), optics.interactionRadius(),
                        optics.interactionViscosity(), optics.cleanReveal())
                .vec4(materialInteraction(material).x(), materialInteraction(material).y(),
                        materialInteraction(material).dx(), materialInteraction(material).dy())
                .vec4(materialInteraction(material).activity(), materialInteraction(material).press(),
                        materialInteraction(material).open(), glassMagnificationFlag(optics, materialInteraction(material)))
                .next();
    }

    public void liquidGlassCircle(double cx, double cy, double radius,
                                  float softness,
                                  int tintArgb,
                                  float globalAlpha,
                                  float fresnelPower,
                                  float fresnelAlpha,
                                  float baseAlpha,
                                  float fresnelMix,
                                  float distortPx,
                                  float squirclePower) {
        if (radius <= 0.0) return;
        double size = radius * 2.0;
        liquidGlassRect(cx - radius, cy - radius, size, size,
                (float) radius, softness,
                tintArgb,
                globalAlpha,
                fresnelPower,
                fresnelAlpha,
                baseAlpha,
                fresnelMix,
                distortPx,
                squirclePower);
    }

    private UiBackdropRequest liquidGlassBackdrop(UiRect bounds,
                                                   UiBlurQuality sceneQuality,
                                                   float sceneOffsetPx,
                                                   float thickness,
                                                   float distortStrength,
                                                   float prismStrength) {
        UiRect blurBounds = liquidGlassBlurBounds(bounds);
        UiBackdropRequest.SceneSource sceneSource = context.backdrop().liquidGlassSceneSourceOverride;
        UiBackdropRequest request = switch (sceneSource != null
                ? sceneSource
                : UiBackdropRequest.SceneSource.CAPTURED_SCENE) {
            case UI_UNDERLAY -> UiBackdropRequest.uiUnderlayGlass(
                    blurBounds, sceneQuality, sceneOffsetPx);
            case CURRENT_TARGET -> UiBackdropRequest.currentTargetGlass(
                    blurBounds, sceneQuality, sceneOffsetPx);
            case STACKED_LENSES -> UiBackdropRequest.stackedGlass(
                    blurBounds, sceneQuality, sceneOffsetPx);
            case CAPTURED_SCENE, NONE -> UiBackdropRequest.capturedSceneGlass(
                    blurBounds, sceneQuality, sceneOffsetPx);
        };
        UiBackdropRequest.UiUnderlayMode mode = context.backdrop().liquidGlassUiUnderlayOverride;
        if (mode == null) {
            mode = UiBackdropRequest.UiUnderlayMode.NONE;
        }
        if (mode == UiBackdropRequest.UiUnderlayMode.NONE) return request;

        UiBackdropRequest.BlurParameters uiBlur = mode == UiBackdropRequest.UiUnderlayMode.BLUR
                ? UiBackdropRequest.BlurParameters.of(context.backdrop().liquidGlassUiBlurQuality, context.backdrop().liquidGlassUiBlurOffsetPx)
                : UiBackdropRequest.BlurParameters.NONE;
        return request.withUiUnderlay(mode, uiBlur, context.backdrop().liquidGlassUiMix);
    }

    private UiRect liquidGlassBlurBounds(UiRect bounds) {
        if (bounds == null) return null;

        ViewportContext viewport = ViewportContext.current();
        if (viewport == null) return bounds;

        float framebufferWidth = Math.max(1.0f, viewport.framebufferWidth());
        float framebufferHeight = Math.max(1.0f, viewport.framebufferHeight());
        float logicalWidth = Math.max(1.0f, viewport.width());
        float logicalHeight = Math.max(1.0f, viewport.height());

        float frostedJitterFramebufferPx = Math.min(4.0f,
                Math.max(0.0f, materialFrostedJitter(context.backdrop().liquidGlassMaterial)));
        UiGlassOpticsSpec optics = materialOptics(context.backdrop().liquidGlassMaterial);
        float bevelReach = (Math.abs(optics.refraction()) + Math.abs(optics.bevelDepth()))
                * Math.max(1.0f, optics.opticalThickness()) * (1.0f + optics.chromaticAberration())
                * Math.max(logicalWidth, logicalHeight);
        float lensRadius = 0.5f * (float) Math.hypot(bounds.width(), bounds.height());
        float zoomReach = lensRadius * Math.abs(1.0f / optics.magnification() - 1.0f);
        float tiltReach = 0.05f * (float) Math.hypot(
                Math.tan(Math.toRadians(optics.tiltYDegrees())) * logicalWidth,
                Math.tan(Math.toRadians(optics.tiltXDegrees())) * logicalHeight);
        UiGlassInteraction interaction = materialInteraction(context.backdrop().liquidGlassMaterial);
        float motionReach = interaction.local() && optics.interactionStrength() > 0.0f
                ? (float) Math.hypot(interaction.dx() * bounds.width(),
                interaction.dy() * bounds.height()) + 6.0f * optics.chromaticAberration()
                : 0.0f;
        float liquidReachLogicalPx = bevelReach + zoomReach + tiltReach + motionReach;
        float liquidReachFramebufferPx = liquidReachLogicalPx
                / Math.max(Math.max(logicalWidth / framebufferWidth, logicalHeight / framebufferHeight), 0.0001f);
        float chromaticReachFramebufferPx = optics.chromaticAberration() > 0.001f
                ? Math.min(24.0f, 10.0f + optics.chromaticAberration() * 42.0f)
                : 0.0f;
        float microReachPx = 2.25f * materialGlassFrost(context.backdrop().liquidGlassMaterial)
                + 1.75f * optics.reactiveCoating();
        float blurSampleReachFramebufferPx = Math.max(
                Math.max(frostedJitterFramebufferPx + microReachPx, liquidReachFramebufferPx),
                chromaticReachFramebufferPx) + context.backdrop().liquidGlassMaterial.visual().sampleReachPx() + 4.0f;

        float logicalPerFramebufferX = logicalWidth / framebufferWidth;
        float logicalPerFramebufferY = logicalHeight / framebufferHeight;
        float logicalPadding = blurSampleReachFramebufferPx
                * Math.max(logicalPerFramebufferX, logicalPerFramebufferY);
        if (!(logicalPadding > 0.0f) || !Float.isFinite(logicalPadding)) return bounds;

        return new UiRect(
                bounds.x() - logicalPadding,
                bounds.y() - logicalPadding,
                bounds.width() + logicalPadding * 2.0f,
                bounds.height() + logicalPadding * 2.0f
        );
    }

    public void liquidGlassSquircle(UiBoxShape squircle,
                                    int tintArgb,
                                    float glassAlpha,
                                    float blurAlpha,
                                    LiquidGlassPreset preset) {
        if (squircle == null || !squircle.isSquircle()) return;
        UiRect b = squircle.bounds();
        liquidGlassRect(b.x(), b.y(), b.width(), b.height(), 0.0f,
                tintArgb, glassAlpha, blurAlpha, preset, -squircle.squircleExponent());
    }

    public void liquidGlassPrimitive(UiPrimitive primitive,
                                     int tintArgb,
                                     float glassAlpha,
                                     float blurAlpha,
                                     LiquidGlassPreset preset) {
        LiquidGlassPreset safe = preset != null ? preset : LiquidGlassPreset.BALANCED;
        liquidGlassPrimitive(primitive, tintArgb, glassAlpha, blurAlpha,
                safe.thicknessPx, safe.fresnelPower, safe.fresnelAlpha,
                safe.baseAlpha, safe.fresnelMix, safe.distortPx, 0.0f, 0.0f,
                context.backdrop().liquidGlassBlurQualityOverride != null
                        ? context.backdrop().liquidGlassBlurQualityOverride : UiBackdropState.DEFAULT_LIQUID_GLASS_BLUR_QUALITY,
                Float.isFinite(context.backdrop().liquidGlassBlurOffsetOverridePx)
                        ? context.backdrop().liquidGlassBlurOffsetOverridePx : UiBackdropState.LIQUID_GLASS_KAWASE_OFFSET_PX);
    }

    private void liquidGlassPrimitive(UiPrimitive primitive,
                                     int tintArgb,
                                     float glassAlpha,
                                     float blurAlpha,
                                     float thickness,
                                     float fresnelPower,
                                     float fresnelAlpha,
                                     float baseAlpha,
                                     float fresnelMix,
                                     float distortPx,
                                     float prismStrength,
                                     float prismPhase) {
        liquidGlassPrimitive(primitive, tintArgb, glassAlpha, blurAlpha,
                thickness, fresnelPower, fresnelAlpha, baseAlpha, fresnelMix, distortPx,
                prismStrength, prismPhase, UiBackdropState.DEFAULT_LIQUID_GLASS_BLUR_QUALITY, UiBackdropState.LIQUID_GLASS_KAWASE_OFFSET_PX);
    }

    public void liquidGlassPrimitive(UiPrimitive primitive,
                                     int tintArgb,
                                     float glassAlpha,
                                     float blurAlpha,
                                     float thickness,
                                     float fresnelPower,
                                     float fresnelAlpha,
                                     float baseAlpha,
                                     float fresnelMix,
                                     float distortPx,
                                     float prismStrength,
                                     float prismPhase,
                                     UiBlurQuality blurQuality,
                                     float blurOffsetPx) {
        if (primitive == null || !UiPolygonLowering.supportsAnalytic(primitive)) {
            throw new IllegalArgumentException("Liquid-glass primitives require a convex shape with 3..8 points");
        }
        UiRect bounds = primitive.bounds();
        double x = bounds.x();
        double y = bounds.y();
        double w = bounds.width();
        double h = bounds.height();
        if (w <= 0.0 || h <= 0.0) return;

        UiBlurQuality preparedBlurQuality = blurQuality != null ? blurQuality : UiBackdropState.DEFAULT_LIQUID_GLASS_BLUR_QUALITY;
        float preparedBlurOffset = Float.isFinite(blurOffsetPx)
                ? Math.max(0.0f, blurOffsetPx)
                : UiBackdropState.LIQUID_GLASS_KAWASE_OFFSET_PX;
        UiRect glassBounds = UiProjectedRaster.projected(bounds);
        UiBackdropRequest backdrop = liquidGlassBackdrop(
                glassBounds, preparedBlurQuality, preparedBlurOffset,
                thickness, distortPx, prismStrength);
        context.record(UiCommandKind.EFFECT_REGION);
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        RenderTarget fb = mc.gameRenderer.mainRenderTarget();
        if (fb == null) return;
        GpuTextureView src = fb.getColorTextureView();
        if (src == null) return;
        GpuSampler sampler = PostProcessManager.getSampler();
        if (sampler == null) return;

        Arrays.fill(primitivePointsTmp, 0.0f);
        for (int i = 0; i < primitive.pointCount(); i++) {
            primitivePointsTmp[i * 2] = primitive.localX(i);
            primitivePointsTmp[i * 2 + 1] = primitive.localY(i);
        }

        boolean auto = context.beginAutoBatch();
        try {
            DrawBatch batch = context.batches().getOrCreateBlur(UiBatchDescriptors.LIQUID_GLASS, src, sampler,
                    preparedBlurQuality, preparedBlurOffset, backdrop, context.backdrop().backdropBlend, context.backdrop().liquidGlassMaterial.visual());
            if (batch != null) batch.includeGlassBounds(glassBounds);
            if (batch == null) {
                return;
            }
            MeshBuilder mesh = batch.mesh;
            mesh.alpha = drawOpacity();
            mesh.ensureQuadCapacity();

            int tintedGlass = combatant.client.render.engine.renderer.ui.draw.LiquidGlassTheme.tint(
                    tintArgb, materialOptics(context.backdrop().liquidGlassMaterial).themeBlend());
            int a = (tintArgb >>> 24) & 0xFF;
            int r = (tintedGlass >>> 16) & 0xFF;
            int g = (tintedGlass >>> 8) & 0xFF;
            int b = tintedGlass & 0xFF;
            UiGlassOpticsSpec optics = materialOptics(context.backdrop().liquidGlassMaterial);
            int finalA = Math.round(255.0f * clamp01(glassAlpha));
            float mix = 0.0f;
            float packedDistort = packLiquidGlassPayload(distortPx, 2.0f, clamp01(blurAlpha), false);
            float fa = clamp01(fresnelAlpha);
            float ba = materialTintStrength(context.backdrop().liquidGlassMaterial);
            float rounding = Math.min(primitive.rounding(), (float) Math.min(w, h) * 0.45f);

            int i1 = appendLiquidGlassPrimitiveVertex(mesh, x, y, mix, packedDistort, r, g, b, finalA,
                    bounds, primitivePointsTmp, primitive.pointCount(), rounding, thickness, fresnelPower, fa, ba, context.backdrop().liquidGlassMaterial);
            int i2 = appendLiquidGlassPrimitiveVertex(mesh, x, y + h, mix, packedDistort, r, g, b, finalA,
                    bounds, primitivePointsTmp, primitive.pointCount(), rounding, thickness, fresnelPower, fa, ba, context.backdrop().liquidGlassMaterial);
            int i3 = appendLiquidGlassPrimitiveVertex(mesh, x + w, y + h, mix, packedDistort, r, g, b, finalA,
                    bounds, primitivePointsTmp, primitive.pointCount(), rounding, thickness, fresnelPower, fa, ba, context.backdrop().liquidGlassMaterial);
            int i4 = appendLiquidGlassPrimitiveVertex(mesh, x + w, y, mix, packedDistort, r, g, b, finalA,
                    bounds, primitivePointsTmp, primitive.pointCount(), rounding, thickness, fresnelPower, fa, ba, context.backdrop().liquidGlassMaterial);
            mesh.quad(i1, i2, i3, i4);
        } finally {
            context.endAutoBatch(auto);
        }
    }

    private static int appendLiquidGlassPrimitiveVertex(MeshBuilder mesh,
                                                        double x,
                                                        double y,
                                                        float fresnelMix,
                                                        float packedDistort,
                                                        int r,
                                                        int g,
                                                        int b,
                                                        int a,
                                                        UiRect bounds,
                                                        float[] points,
                                                        int pointCount,
                                                        float rounding,
                                                        float thickness,
                                                        float fresnelPower,
                                                        float fresnelAlpha,
                                                        float baseAlpha,
                                                        UiLiquidGlassMaterial material) {
        UiGlassOpticsSpec optics = materialOptics(material);
        return mesh.vec2(x, y).raw2(fresnelMix, packedDistort).local2(x, y).color(r, g, b, a)
                .vec4(bounds.x(), bounds.y(), bounds.width(), bounds.height())
                .vec4(points[0], points[1], points[2], points[3])
                .vec4(optics.opticalThickness(), optics.refractiveIndex(), optics.surfaceRoughness(), baseAlpha)
                .vec4(points[4], points[5], points[6], points[7])
                .vec4(points[8], points[9], points[10], points[11])
                .vec4(points[12], points[13], points[14], points[15])
                .vec4(pointCount, rounding, packGlassOpticalFlags(optics), 1.0f)
                .vec4(optics.chromaticAberration(), materialGlassFrost(material),
                        optics.filmThicknessNm(), optics.filmStrength())
                .vec4(optics.mode().shaderId(), optics.refraction(), optics.bevelWidth(), optics.bevelDepth())
                .vec4(optics.interactionStrength(), optics.interactionRadius(),
                        optics.interactionViscosity(), optics.cleanReveal())
                .vec4(materialInteraction(material).x(), materialInteraction(material).y(),
                        materialInteraction(material).dx(), materialInteraction(material).dy())
                .vec4(materialInteraction(material).activity(), materialInteraction(material).press(),
                        materialInteraction(material).open(), glassMagnificationFlag(optics, materialInteraction(material)))
                .next();
    }

    public void liquidGlassCircle(double cx, double cy, double radius,
                                  int tintArgb,
                                  float globalAlpha,
                                  LiquidGlassPreset preset) {
        if (radius <= 0.0) return;
        double size = radius * 2.0;
        liquidGlassRect(cx - radius, cy - radius, size, size,
                (float) radius,
                tintArgb,
                globalAlpha,
                preset);
    }

    public void liquidGlassRect(double x, double y, double w, double h,
                                float radius, float softness,
                                int tintArgb,
                                float globalAlpha,
                                float fresnelPower,
                                float fresnelAlpha,
                                float baseAlpha,
                                float fresnelMix,
                                float distortPx) {
        liquidGlassRect(x, y, w, h,
                radius, softness,
                tintArgb,
                globalAlpha,
                fresnelPower,
                fresnelAlpha,
                baseAlpha,
                fresnelMix,
                distortPx,
                0.0f);
    }

    public void liquidGlassRect(double x, double y, double w, double h,
                                float radius, float softness,
                                int tintArgb,
                                float globalAlpha,
                                float fresnelPower,
                                float fresnelAlpha,
                                float baseAlpha,
                                float fresnelMix,
                                float distortPx,
                                float squirclePower) {
        liquidGlassRect(x, y, w, h,
                radius, softness,
                tintArgb,
                globalAlpha,
                globalAlpha,
                fresnelPower,
                fresnelAlpha,
                baseAlpha,
                fresnelMix,
                distortPx,
                squirclePower);
    }

    public void liquidGlassRect(double x, double y, double w, double h,
                                float radius, float softness,
                                int tintArgb,
                                float glassAlpha,
                                float blurAlpha,
                                float fresnelPower,
                                float fresnelAlpha,
                                float baseAlpha,
                                float fresnelMix,
                                float distortPx,
                                float squirclePower) {
        liquidGlassRect(x, y, w, h,
                radius, softness,
                tintArgb,
                glassAlpha,
                blurAlpha,
                fresnelPower,
                fresnelAlpha,
                baseAlpha,
                fresnelMix,
                distortPx,
                squirclePower,
                0.0f,
                0.0f);
    }

    public void liquidGlassRect(double x, double y, double w, double h,
                                float radius, float softness,
                                int tintArgb,
                                float glassAlpha,
                                float blurAlpha,
                                float fresnelPower,
                                float fresnelAlpha,
                                float baseAlpha,
                                float fresnelMix,
                                float distortPx,
                                float squirclePower,
                                float prismStrength,
                                float prismPhase) {
        liquidGlassRectCorners(x, y, w, h,
                radius, radius, radius, radius,
                softness,
                tintArgb,
                glassAlpha,
                blurAlpha,
                fresnelPower,
                fresnelAlpha,
                baseAlpha,
                fresnelMix,
                distortPx,
                squirclePower,
                prismStrength,
                prismPhase);
    }

    public void liquidGlassRect(double x, double y, double w, double h,
                                float radius,
                                int tintArgb,
                                float globalAlpha,
                                LiquidGlassPreset preset) {
        liquidGlassRect(x, y, w, h,
                radius,
                tintArgb,
                globalAlpha,
                globalAlpha,
                preset,
                1.0f,
                0.0f);
    }

    public void liquidGlassRect(double x, double y, double w, double h,
                                float radius,
                                int tintArgb,
                                float glassAlpha,
                                float blurAlpha,
                                LiquidGlassPreset preset) {
        liquidGlassRect(x, y, w, h,
                radius,
                tintArgb,
                glassAlpha,
                blurAlpha,
                preset,
                1.0f,
                0.0f);
    }

    public void liquidGlassRect(double x, double y, double w, double h,
                                float radius,
                                int tintArgb,
                                float globalAlpha,
                                LiquidGlassPreset preset,
                                float squirclePower) {
        liquidGlassRect(x, y, w, h,
                radius,
                tintArgb,
                globalAlpha,
                globalAlpha,
                preset,
                1.0f,
                squirclePower);
    }

    public void liquidGlassRect(double x, double y, double w, double h,
                                float radius,
                                int tintArgb,
                                float glassAlpha,
                                float blurAlpha,
                                LiquidGlassPreset preset,
                                float squirclePower) {
        liquidGlassRect(x, y, w, h,
                radius,
                tintArgb,
                glassAlpha,
                blurAlpha,
                preset,
                1.0f,
                squirclePower);
    }

    public void liquidGlassRect(double x, double y, double w, double h,
                                float radius,
                                int tintArgb,
                                float globalAlpha,
                                LiquidGlassPreset preset,
                                float thicknessScale,
                                float squirclePower) {
        liquidGlassRect(x, y, w, h, radius, tintArgb, globalAlpha, globalAlpha, preset, thicknessScale, squirclePower);
    }

    public void liquidGlassRect(double x, double y, double w, double h,
                                float radius,
                                int tintArgb,
                                float glassAlpha,
                                float blurAlpha,
                                LiquidGlassPreset preset,
                                float thicknessScale,
                                float squirclePower) {
        LiquidGlassPreset p = preset != null ? preset : LiquidGlassPreset.BALANCED;
        float materialAlpha = clamp01(glassAlpha);
        float blurStrength = clamp01(blurAlpha);
        float scale = Math.max(0.001f, thicknessScale);
        liquidGlassRect(x, y, w, h,
                radius, p.thicknessPx * scale,
                tintArgb,
                materialAlpha,
                blurStrength,
                p.fresnelPower,
                p.fresnelAlpha,
                p.baseAlpha,
                p.fresnelMix,
                p.distortPx * materialAlpha,
                squirclePower);
    }

    public void liquidGlassRectCorners(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       int tintArgb,
                                       float globalAlpha,
                                       LiquidGlassPreset preset) {
        liquidGlassRectCorners(x, y, w, h,
                radiusTL, radiusTR, radiusBR, radiusBL,
                tintArgb,
                globalAlpha,
                globalAlpha,
                preset,
                1.0f,
                0.0f);
    }

    public void liquidGlassRectCorners(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       int tintArgb,
                                       float glassAlpha,
                                       float blurAlpha,
                                       LiquidGlassPreset preset) {
        liquidGlassRectCorners(x, y, w, h,
                radiusTL, radiusTR, radiusBR, radiusBL,
                tintArgb,
                glassAlpha,
                blurAlpha,
                preset,
                1.0f,
                0.0f);
    }

    public void liquidGlassRectCorners(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       int tintArgb,
                                       float globalAlpha,
                                       LiquidGlassPreset preset,
                                       float squirclePower) {
        liquidGlassRectCorners(x, y, w, h,
                radiusTL, radiusTR, radiusBR, radiusBL,
                tintArgb,
                globalAlpha,
                globalAlpha,
                preset,
                1.0f,
                squirclePower);
    }

    public void liquidGlassRectCorners(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       int tintArgb,
                                       float glassAlpha,
                                       float blurAlpha,
                                       LiquidGlassPreset preset,
                                       float squirclePower) {
        liquidGlassRectCorners(x, y, w, h,
                radiusTL, radiusTR, radiusBR, radiusBL,
                tintArgb,
                glassAlpha,
                blurAlpha,
                preset,
                1.0f,
                squirclePower);
    }

    public void liquidGlassRectCorners(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       int tintArgb,
                                       float globalAlpha,
                                       LiquidGlassPreset preset,
                                       float thicknessScale,
                                       float squirclePower) {
        liquidGlassRectCorners(x, y, w, h,
                radiusTL, radiusTR, radiusBR, radiusBL,
                tintArgb,
                globalAlpha,
                globalAlpha,
                preset,
                thicknessScale,
                squirclePower);
    }

    public void liquidGlassRectCorners(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       int tintArgb,
                                       float glassAlpha,
                                       float blurAlpha,
                                       LiquidGlassPreset preset,
                                       float thicknessScale,
                                       float squirclePower) {
        LiquidGlassPreset p = preset != null ? preset : LiquidGlassPreset.BALANCED;
        float materialAlpha = clamp01(glassAlpha);
        float blurStrength = clamp01(blurAlpha);
        float scale = Math.max(0.001f, thicknessScale);
        liquidGlassRectCorners(x, y, w, h,
                radiusTL, radiusTR, radiusBR, radiusBL,
                p.thicknessPx * scale,
                tintArgb,
                materialAlpha,
                blurStrength,
                p.fresnelPower,
                p.fresnelAlpha,
                p.baseAlpha,
                p.fresnelMix,
                p.distortPx * materialAlpha,
                squirclePower);
    }

    public void liquidGlassRectCorners(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       float softness,
                                       int tintArgb,
                                       float globalAlpha,
                                       float fresnelPower,
                                       float fresnelAlpha,
                                       float baseAlpha,
                                       float fresnelMix,
                                       float distortPx) {
        liquidGlassRectCorners(x, y, w, h,
                radiusTL, radiusTR, radiusBR, radiusBL,
                softness,
                tintArgb,
                globalAlpha,
                fresnelPower,
                fresnelAlpha,
                baseAlpha,
                fresnelMix,
                distortPx,
                0.0f);
    }

    public void liquidGlassRectCorners(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       float softness,
                                       int tintArgb,
                                       float globalAlpha,
                                       float fresnelPower,
                                       float fresnelAlpha,
                                       float baseAlpha,
                                       float fresnelMix,
                                       float distortPx,
                                       float squirclePower) {
        liquidGlassRectCorners(x, y, w, h,
                radiusTL, radiusTR, radiusBR, radiusBL,
                softness,
                tintArgb,
                globalAlpha,
                globalAlpha,
                fresnelPower,
                fresnelAlpha,
                baseAlpha,
                fresnelMix,
                distortPx,
                squirclePower);
    }

    public void liquidGlassRectCorners(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       float softness,
                                       int tintArgb,
                                       float glassAlpha,
                                       float blurAlpha,
                                       float fresnelPower,
                                       float fresnelAlpha,
                                       float baseAlpha,
                                       float fresnelMix,
                                       float distortPx,
                                       float squirclePower) {
        liquidGlassRectCorners(x, y, w, h,
                radiusTL, radiusTR, radiusBR, radiusBL,
                softness,
                tintArgb,
                glassAlpha,
                blurAlpha,
                fresnelPower,
                fresnelAlpha,
                baseAlpha,
                fresnelMix,
                distortPx,
                squirclePower,
                0.0f,
                0.0f);
    }

    public void liquidGlassRectCorners(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       float softness,
                                       int tintArgb,
                                       float glassAlpha,
                                       float blurAlpha,
                                       float fresnelPower,
                                       float fresnelAlpha,
                                       float baseAlpha,
                                       float fresnelMix,
                                       float distortPx,
                                       float squirclePower,
                                       float prismStrength,
                                       float prismPhase) {
        if (w <= 0.0 || h <= 0.0) return;

        boolean wholeBoxSquircle = squirclePower <= -1.5f;
        float shapePower = Math.abs(squirclePower);
        UiRect glassBounds = UiProjectedRaster.projected(UiRect.of(x, y, w, h));
        UiBlurQuality preparedBlurQuality = context.backdrop().liquidGlassBlurQualityOverride != null
                ? context.backdrop().liquidGlassBlurQualityOverride
                : UiBackdropState.DEFAULT_LIQUID_GLASS_BLUR_QUALITY;
        float preparedBlurOffset = Float.isFinite(context.backdrop().liquidGlassBlurOffsetOverridePx)
                ? Math.max(0.0f, context.backdrop().liquidGlassBlurOffsetOverridePx)
                : UiBackdropState.LIQUID_GLASS_KAWASE_OFFSET_PX;
        UiBackdropRequest backdrop = liquidGlassBackdrop(
                glassBounds, preparedBlurQuality, preparedBlurOffset,
                softness, distortPx, prismStrength);
        context.record(UiCommandKind.EFFECT_REGION);
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        RenderTarget fb = mc.gameRenderer.mainRenderTarget();
        if (fb == null) return;
        GpuTextureView src = fb.getColorTextureView();
        if (src == null) return;
        GpuSampler sampler = PostProcessManager.getSampler();
        if (sampler == null) return;

        boolean auto = context.beginAutoBatch();
        try {
            DrawBatch batch = context.batches().getOrCreateBlur(UiBatchDescriptors.LIQUID_GLASS, src, sampler,
                    preparedBlurQuality, preparedBlurOffset, backdrop, context.backdrop().backdropBlend, context.backdrop().liquidGlassMaterial.visual());
            if (batch != null) batch.includeGlassBounds(glassBounds);
            if (batch == null) {
                return;
            }
            MeshBuilder mesh = batch.mesh;
            mesh.alpha = drawOpacity();

            mesh.ensureQuadCapacity();

            int tintedGlass = combatant.client.render.engine.renderer.ui.draw.LiquidGlassTheme.tint(
                    tintArgb, materialOptics(context.backdrop().liquidGlassMaterial).themeBlend());
            int a = (tintArgb >>> 24) & 0xFF;
            int r = (tintedGlass >>> 16) & 0xFF;
            int g = (tintedGlass >>> 8) & 0xFF;
            int b = tintedGlass & 0xFF;

            float clampedGlassAlpha = clamp01(glassAlpha);
            float clampedBlurAlpha = clamp01(blurAlpha);
            UiGlassOpticsSpec optics = materialOptics(context.backdrop().liquidGlassMaterial);
            int finalA = Math.round(255.0f * clampedGlassAlpha);

            normalizeQuadrantCircular(w, h, radiusTL, radiusTR, radiusBR, radiusBL, cornerRadiiTmp);

            float thickness = Math.max(0.0f, softness);
            float mix = 0.0f;
            float fa = clamp01(fresnelAlpha);
            float ba = materialTintStrength(context.backdrop().liquidGlassMaterial);
            float packedDistort = packLiquidGlassPayload(distortPx, shapePower, clampedBlurAlpha, wholeBoxSquircle);

            int i1 = mesh.vec2(x, y).raw2(mix, packedDistort).local2(x, y).color(r, g, b, finalA)
                    .vec4(x, y, w, h)
                    .vec4(cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3])
                    .vec4(optics.opticalThickness(), optics.refractiveIndex(), optics.surfaceRoughness(), ba)
                    .vec4(0f, 0f, 0f, 0f).vec4(0f, 0f, 0f, 0f)
                    .vec4(0f, 0f, 0f, 0f).vec4(0f, 0f, packGlassOpticalFlags(optics), 0f)
                    .vec4(optics.chromaticAberration(), materialGlassFrost(context.backdrop().liquidGlassMaterial),
                            optics.filmThicknessNm(), optics.filmStrength())
                    .vec4(optics.mode().shaderId(), optics.refraction(), optics.bevelWidth(), optics.bevelDepth())
                    .vec4(optics.interactionStrength(), optics.interactionRadius(),
                            optics.interactionViscosity(), optics.cleanReveal())
                    .vec4(materialInteraction(context.backdrop().liquidGlassMaterial).x(), materialInteraction(context.backdrop().liquidGlassMaterial).y(),
                            materialInteraction(context.backdrop().liquidGlassMaterial).dx(), materialInteraction(context.backdrop().liquidGlassMaterial).dy())
                    .vec4(materialInteraction(context.backdrop().liquidGlassMaterial).activity(), materialInteraction(context.backdrop().liquidGlassMaterial).press(),
                            materialInteraction(context.backdrop().liquidGlassMaterial).open(), glassMagnificationFlag(optics, materialInteraction(context.backdrop().liquidGlassMaterial)))
                    .next();
            int i2 = mesh.vec2(x, y + h).raw2(mix, packedDistort).local2(x, y + h).color(r, g, b, finalA)
                    .vec4(x, y, w, h)
                    .vec4(cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3])
                    .vec4(optics.opticalThickness(), optics.refractiveIndex(), optics.surfaceRoughness(), ba)
                    .vec4(0f, 0f, 0f, 0f).vec4(0f, 0f, 0f, 0f)
                    .vec4(0f, 0f, 0f, 0f).vec4(0f, 0f, packGlassOpticalFlags(optics), 0f)
                    .vec4(optics.chromaticAberration(), materialGlassFrost(context.backdrop().liquidGlassMaterial),
                            optics.filmThicknessNm(), optics.filmStrength())
                    .vec4(optics.mode().shaderId(), optics.refraction(), optics.bevelWidth(), optics.bevelDepth())
                    .vec4(optics.interactionStrength(), optics.interactionRadius(),
                            optics.interactionViscosity(), optics.cleanReveal())
                    .vec4(materialInteraction(context.backdrop().liquidGlassMaterial).x(), materialInteraction(context.backdrop().liquidGlassMaterial).y(),
                            materialInteraction(context.backdrop().liquidGlassMaterial).dx(), materialInteraction(context.backdrop().liquidGlassMaterial).dy())
                    .vec4(materialInteraction(context.backdrop().liquidGlassMaterial).activity(), materialInteraction(context.backdrop().liquidGlassMaterial).press(),
                            materialInteraction(context.backdrop().liquidGlassMaterial).open(), glassMagnificationFlag(optics, materialInteraction(context.backdrop().liquidGlassMaterial)))
                    .next();
            int i3 = mesh.vec2(x + w, y + h).raw2(mix, packedDistort).local2(x + w, y + h).color(r, g, b, finalA)
                    .vec4(x, y, w, h)
                    .vec4(cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3])
                    .vec4(optics.opticalThickness(), optics.refractiveIndex(), optics.surfaceRoughness(), ba)
                    .vec4(0f, 0f, 0f, 0f).vec4(0f, 0f, 0f, 0f)
                    .vec4(0f, 0f, 0f, 0f).vec4(0f, 0f, packGlassOpticalFlags(optics), 0f)
                    .vec4(optics.chromaticAberration(), materialGlassFrost(context.backdrop().liquidGlassMaterial),
                            optics.filmThicknessNm(), optics.filmStrength())
                    .vec4(optics.mode().shaderId(), optics.refraction(), optics.bevelWidth(), optics.bevelDepth())
                    .vec4(optics.interactionStrength(), optics.interactionRadius(),
                            optics.interactionViscosity(), optics.cleanReveal())
                    .vec4(materialInteraction(context.backdrop().liquidGlassMaterial).x(), materialInteraction(context.backdrop().liquidGlassMaterial).y(),
                            materialInteraction(context.backdrop().liquidGlassMaterial).dx(), materialInteraction(context.backdrop().liquidGlassMaterial).dy())
                    .vec4(materialInteraction(context.backdrop().liquidGlassMaterial).activity(), materialInteraction(context.backdrop().liquidGlassMaterial).press(),
                            materialInteraction(context.backdrop().liquidGlassMaterial).open(), glassMagnificationFlag(optics, materialInteraction(context.backdrop().liquidGlassMaterial)))
                    .next();
            int i4 = mesh.vec2(x + w, y).raw2(mix, packedDistort).local2(x + w, y).color(r, g, b, finalA)
                    .vec4(x, y, w, h)
                    .vec4(cornerRadiiTmp[0], cornerRadiiTmp[1], cornerRadiiTmp[2], cornerRadiiTmp[3])
                    .vec4(optics.opticalThickness(), optics.refractiveIndex(), optics.surfaceRoughness(), ba)
                    .vec4(0f, 0f, 0f, 0f).vec4(0f, 0f, 0f, 0f)
                    .vec4(0f, 0f, 0f, 0f).vec4(0f, 0f, packGlassOpticalFlags(optics), 0f)
                    .vec4(optics.chromaticAberration(), materialGlassFrost(context.backdrop().liquidGlassMaterial),
                            optics.filmThicknessNm(), optics.filmStrength())
                    .vec4(optics.mode().shaderId(), optics.refraction(), optics.bevelWidth(), optics.bevelDepth())
                    .vec4(optics.interactionStrength(), optics.interactionRadius(),
                            optics.interactionViscosity(), optics.cleanReveal())
                    .vec4(materialInteraction(context.backdrop().liquidGlassMaterial).x(), materialInteraction(context.backdrop().liquidGlassMaterial).y(),
                            materialInteraction(context.backdrop().liquidGlassMaterial).dx(), materialInteraction(context.backdrop().liquidGlassMaterial).dy())
                    .vec4(materialInteraction(context.backdrop().liquidGlassMaterial).activity(), materialInteraction(context.backdrop().liquidGlassMaterial).press(),
                            materialInteraction(context.backdrop().liquidGlassMaterial).open(), glassMagnificationFlag(optics, materialInteraction(context.backdrop().liquidGlassMaterial)))
                    .next();

            mesh.quad(i1, i2, i3, i4);
        } finally {
            context.endAutoBatch(auto);
        }
    }

    private static float packGlassOpticalFlags(UiGlassOpticsSpec optics) {
        int tiltX = Math.max(0, Math.min(127, Math.round(optics.tiltXDegrees() * 4f) + 64));
        int tiltY = Math.max(0, Math.min(127, Math.round(optics.tiltYDegrees() * 4f) + 64));
        int coating = Math.round(optics.reactiveCoating() * 63f);
        int bits = optics.chromaticMotion().shaderId() | (coating << 2)
                | (tiltX << 8) | (tiltY << 15)
                | (optics.shapeDeformation() ? (1 << 22) : 0)
                | (optics.specular() ? (1 << 23) : 0);
        return bits;
    }

    private static float glassMagnificationFlag(UiGlassOpticsSpec optics, UiGlassInteraction state) {
        return (state.local() ? -1.0f : 1.0f) * optics.magnification();
    }

    private static float materialFrostedJitter(UiLiquidGlassMaterial material) {
        return material != null ? material.frostedJitterPx() : 0.0f;
    }

    private static float materialGlassFrost(UiLiquidGlassMaterial material) {
        UiGlassOpticsSpec optics = materialOptics(material);
        return Math.max(optics.frost(), materialFrostedJitter(material) * 0.25f);
    }

    private static UiGlassInteraction materialInteraction(UiLiquidGlassMaterial material) {
        return material != null && material.interaction() != null
                ? material.interaction() : UiGlassInteraction.FRAME_POINTER;
    }

    private static UiGlassOpticsSpec materialOptics(UiLiquidGlassMaterial material) {
        return material != null && material.optics() != null
                ? material.optics()
                : UiGlassOpticsSpec.LIQUID;
    }

    private static float materialInnerGlowStrength(UiLiquidGlassMaterial material) {
        if (material == null) return 0.0f;
        float alpha = ((material.innerGlowArgb() >>> 24) & 0xFF) / 255.0f;
        return material.innerGlowStrength() * alpha;
    }

    private static float materialInnerGlowSize(UiLiquidGlassMaterial material) {
        return material != null ? material.innerGlowSizePx() : 0.0f;
    }

    private static int materialInnerGlowArgb(UiLiquidGlassMaterial material) {
        return material != null ? material.innerGlowArgb() : 0x00FFFFFF;
    }

    private static float materialTintStrength(UiLiquidGlassMaterial material) {
        float base = material != null ? material.tintStrength() : 0.12f;
        // Theme blending increases the surface tint only, never the lens alpha.
        return Math.max(base, materialOptics(material).themeBlend() * 0.40f);
    }

    private static float packLiquidGlassRgb(int argb) {
        int rgb = argb & 0x00FFFFFF;
        return (float) rgb;
    }

    public static UiBlurQuality legacyBlurQuality(float legacyQuality) {
        if (legacyQuality >= 32.0f) return UiBlurQuality.ULTRA;
        if (legacyQuality >= 12.0f) return UiBlurQuality.HIGH;
        if (legacyQuality >= 5.0f) return UiBlurQuality.MEDIUM;
        return UiBlurQuality.LOW;
    }

    public static float legacyKawaseOffset(float legacyQuality) {
        if (!Float.isFinite(legacyQuality)) return UiBackdropState.DEFAULT_KAWASE_OFFSET_PX;
        return Math.clamp(legacyQuality / 18.0f, 0.85f, 3.25f);
    }
}
