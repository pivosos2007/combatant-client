/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import combatant.client.render.engine.renderer.ui.DrawBatch;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.uniform.MeshBuilder;
import net.minecraft.util.Mth;

public final class UiSurfaceEffectEncoder {
    private final UiDrawContext context;


    public UiSurfaceEffectEncoder(UiDrawContext context) {
        this.context = context;
    }

    private double drawOpacity() {
        return context.effectiveOpacity();
    }

    public void roundedSmokeFill(double x, double y, double w, double h,
                                 float radius, float softness,
                                 float fillRatio,
                                 boolean fromRight,
                                 int firstArgb,
                                 int secondArgb,
                                 int thirdArgb,
                                 float time,
                                 float smokeScale,
                                 float smokeMix,
                                 int octaves,
                                 float flowX,
                                 float flowY,
                                 float intensity) {
        if (w <= 0.0 || h <= 0.0) return;
        float fill = Math.clamp(fillRatio, 0.0f, 1.0f);
        if (fill <= 0.0001f) return;

        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.ROUNDED_FILL_SMOKE, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();

        mesh.ensureQuadCapacity();

        int a0 = (firstArgb >>> 24) & 0xFF;
        int r0 = (firstArgb >>> 16) & 0xFF;
        int g0 = (firstArgb >>> 8) & 0xFF;
        int b0 = firstArgb & 0xFF;

        float r1 = ((secondArgb >>> 16) & 0xFF) / 255.0f;
        float g1 = ((secondArgb >>> 8) & 0xFF) / 255.0f;
        float b1 = (secondArgb & 0xFF) / 255.0f;
        float a1 = ((secondArgb >>> 24) & 0xFF) / 255.0f;

        float r2 = ((thirdArgb >>> 16) & 0xFF) / 255.0f;
        float g2 = ((thirdArgb >>> 8) & 0xFF) / 255.0f;
        float b2 = (thirdArgb & 0xFF) / 255.0f;
        float a2 = ((thirdArgb >>> 24) & 0xFF) / 255.0f;

        float fromRightFlag = fromRight ? 1.0f : 0.0f;
        float safeScale = Math.max(0.1f, smokeScale);
        float safeMix = Math.clamp(smokeMix, 0.0f, 1.0f);
        float safeOctaves = Math.clamp(octaves, 1, 8);
        float safeIntensity = Math.max(0.0f, intensity);

        int i1 = mesh.vec2(x, y).local2(x, y).color(r0, g0, b0, a0)
                .vec4((float) x, (float) y, (float) w, (float) h)
                .vec4(radius, softness, fill, fromRightFlag)
                .vec4(r1, g1, b1, a1)
                .vec4(r2, g2, b2, a2)
                .vec4(time, safeScale, safeMix, safeOctaves)
                .vec4(flowX, flowY, safeIntensity, 0.0f)
                .next();
        int i2 = mesh.vec2(x, y + h).local2(x, y + h).color(r0, g0, b0, a0)
                .vec4((float) x, (float) y, (float) w, (float) h)
                .vec4(radius, softness, fill, fromRightFlag)
                .vec4(r1, g1, b1, a1)
                .vec4(r2, g2, b2, a2)
                .vec4(time, safeScale, safeMix, safeOctaves)
                .vec4(flowX, flowY, safeIntensity, 0.0f)
                .next();
        int i3 = mesh.vec2(x + w, y + h).local2(x + w, y + h).color(r0, g0, b0, a0)
                .vec4((float) x, (float) y, (float) w, (float) h)
                .vec4(radius, softness, fill, fromRightFlag)
                .vec4(r1, g1, b1, a1)
                .vec4(r2, g2, b2, a2)
                .vec4(time, safeScale, safeMix, safeOctaves)
                .vec4(flowX, flowY, safeIntensity, 0.0f)
                .next();
        int i4 = mesh.vec2(x + w, y).local2(x + w, y).color(r0, g0, b0, a0)
                .vec4((float) x, (float) y, (float) w, (float) h)
                .vec4(radius, softness, fill, fromRightFlag)
                .vec4(r1, g1, b1, a1)
                .vec4(r2, g2, b2, a2)
                .vec4(time, safeScale, safeMix, safeOctaves)
                .vec4(flowX, flowY, safeIntensity, 0.0f)
                .next();
        mesh.quad(i1, i2, i3, i4);

        context.endAutoBatch(auto);
    }

    public void haloGlow(double x, double y, double w, double h, float radius,
                         int variant, float phase, float progress, boolean translucent, boolean emphasized,
                         int rim, boolean reducedMotion, int color) {
        haloGlow(x, y, w, h, radius, variant, phase, progress, translucent,
                emphasized ? 1.0f : 0.0f, rim, reducedMotion, color);
    }

    public void haloGlow(double x, double y, double w, double h, float radius,
                         int variant, float phase, float progress, boolean translucent, float emphasized,
                         int rim, boolean reducedMotion, int color) {
        if (w <= 0.0 || h <= 0.0) return;
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.HALO_GLOW, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();
        mesh.ensureQuadCapacity();
        float safeRadius = Math.max(0.0f, radius);
        // Phase stays continuous: the shader derives 6/5/4/5.5/1.15 s layer loops from it,
        // so wrapping every primary cycle would introduce a seam in the longer layers.
        float safePhase = Float.isFinite(phase) ? phase : 0.0f;
        float safeProgress = Float.isFinite(progress) ? Math.max(0.0f, Math.min(1.0f, progress)) : 0.0f;
        float safeVariant = Math.max(0, Math.min(11, variant));
        float translucentFlag = translucent ? 1.0f : 0.0f;
        float emphasizedFlag = Float.isFinite(emphasized) ? Math.max(0.0f, Math.min(1.0f, emphasized)) : 0.0f;
        float rimFlag = Math.max(0, Math.min(2, rim));
        float reducedFlag = reducedMotion ? 1.0f : 0.0f;
        int i1 = haloGlowVertex(mesh, x, y, x, y, w, h, safeRadius, safePhase, safeVariant, safeProgress,
                translucentFlag, emphasizedFlag, rimFlag, reducedFlag, color);
        int i2 = haloGlowVertex(mesh, x, y + h, x, y, w, h, safeRadius, safePhase, safeVariant, safeProgress,
                translucentFlag, emphasizedFlag, rimFlag, reducedFlag, color);
        int i3 = haloGlowVertex(mesh, x + w, y + h, x, y, w, h, safeRadius, safePhase, safeVariant, safeProgress,
                translucentFlag, emphasizedFlag, rimFlag, reducedFlag, color);
        int i4 = haloGlowVertex(mesh, x + w, y, x, y, w, h, safeRadius, safePhase, safeVariant, safeProgress,
                translucentFlag, emphasizedFlag, rimFlag, reducedFlag, color);
        mesh.quad(i1, i2, i3, i4);
        context.endAutoBatch(auto);
    }

    private static int haloGlowVertex(MeshBuilder mesh, double px, double py,
                                      double x, double y, double w, double h,
                                      float radius, float phase, float variant, float progress,
                                      float translucent, float emphasized, float rim,
                                      float reducedMotion, int color) {
        return mesh.vec2(px, py).local2(px, py)
                .color((color >> 16) & 0xFF, (color >> 8) & 0xFF, color & 0xFF, (color >>> 24) & 0xFF)
                .vec4((float) x, (float) y, (float) w, (float) h)
                .vec4(radius, phase, variant, progress)
                .vec4(translucent, emphasized, rim, reducedMotion)
                .vec4(0.0f, 0.0f, 0.0f, 0.0f)
                .vec4(0.0f, 0.0f, 0.0f, 0.0f)
                .vec4(0.0f, 0.0f, 0.0f, 0.0f)
                .next();
    }

    public void gridBeam(double x, double y, double w, double h, float radius,
                         int rows, int cols, int variant, boolean light,
                         float phase, float duration, float strength, boolean breathe,
                         boolean active, boolean reducedMotion, float[] colors, int color) {
        if (w <= 0.0 || h <= 0.0 || colors == null || colors.length != 12) return;
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.GRID_BEAM, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();
        mesh.ensureQuadCapacity();
        float safeRadius = Math.max(0.0f, radius);
        float safeRows = Math.max(2.0f, Math.min(16.0f, rows));
        float safeCols = Math.max(2.0f, Math.min(16.0f, cols));
        float safeVariant = Math.max(0.0f, Math.min(3.0f, variant));
        float safePhase = Float.isFinite(phase) ? phase : 0.0f;
        float safeDuration = Float.isFinite(duration) ? Math.max(0.05f, duration) : 3.0f;
        float safeStrength = Float.isFinite(strength) ? Math.max(0.0f, Math.min(1.0f, strength)) : 1.0f;
        float breatheFlag = breathe ? 1.0f : 0.0f;
        float lightFlag = light ? 1.0f : 0.0f;
        float activeFlag = active ? 1.0f : 0.0f;
        float reducedFlag = reducedMotion ? 1.0f : 0.0f;
        int i1 = gridBeamVertex(mesh, x, y, x, y, w, h, safeRadius, safeRows, safeCols, safeVariant,
                safePhase, safeDuration, safeStrength, breatheFlag, lightFlag, activeFlag, reducedFlag, colors, color);
        int i2 = gridBeamVertex(mesh, x, y + h, x, y, w, h, safeRadius, safeRows, safeCols, safeVariant,
                safePhase, safeDuration, safeStrength, breatheFlag, lightFlag, activeFlag, reducedFlag, colors, color);
        int i3 = gridBeamVertex(mesh, x + w, y + h, x, y, w, h, safeRadius, safeRows, safeCols, safeVariant,
                safePhase, safeDuration, safeStrength, breatheFlag, lightFlag, activeFlag, reducedFlag, colors, color);
        int i4 = gridBeamVertex(mesh, x + w, y, x, y, w, h, safeRadius, safeRows, safeCols, safeVariant,
                safePhase, safeDuration, safeStrength, breatheFlag, lightFlag, activeFlag, reducedFlag, colors, color);
        mesh.quad(i1, i2, i3, i4);
        context.endAutoBatch(auto);
    }

    private static int gridBeamVertex(MeshBuilder mesh, double px, double py,
                                      double x, double y, double w, double h,
                                      float radius, float rows, float cols, float variant,
                                      float phase, float duration, float strength, float breathe,
                                      float light, float active, float reducedMotion,
                                      float[] colors, int color) {
        return mesh.vec2(px, py).local2(px, py)
                .color((color >> 16) & 0xFF, (color >> 8) & 0xFF, color & 0xFF, (color >>> 24) & 0xFF)
                .vec4((float) x, (float) y, (float) w, (float) h)
                .vec4(radius, rows, cols, phase)
                .vec4(duration, strength, breathe, light)
                .vec4(variant, active, reducedMotion, 0.0f)
                .vec4(colors[0], colors[1], colors[2], colors[3])
                .vec4(colors[4], colors[5], colors[6], colors[7])
                .vec4(colors[8], colors[9], colors[10], colors[11])
                .vec4(0.0f, 0.0f, 0.0f, 0.0f)
                .next();
    }

    public void metalFx(double x, double y, double w, double h, float radius,
                        int preset, boolean light, int variant, float phase, float strength,
                        float ringCssPx, float shaderScale, float scale, boolean paused,
                        boolean disableGlow, boolean reducedMotion, int color) {
        if (w <= 0.0 || h <= 0.0) return;
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.METAL_FX, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();
        mesh.ensureQuadCapacity();
        float safeRadius = Math.max(0.0f, radius);
        float safePreset = Math.max(0.0f, Math.min(2.0f, preset));
        float lightFlag = light ? 1.0f : 0.0f;
        float safeVariant = Math.max(0.0f, Math.min(1.0f, variant));
        float safePhase = Float.isFinite(phase) ? phase : 0.0f;
        float safeStrength = Float.isFinite(strength) ? Math.max(0.0f, Math.min(1.0f, strength)) : 0.9f;
        float safeRing = Float.isFinite(ringCssPx) ? Math.max(0.5f, ringCssPx) : 1.0f;
        float safeShaderScale = Float.isFinite(shaderScale) ? Math.max(0.1f, shaderScale) : 1.6f;
        float safeScale = Float.isFinite(scale) ? Math.max(0.1f, scale) : 1.0f;
        float pausedFlag = paused ? 1.0f : 0.0f;
        float disableGlowFlag = disableGlow ? 1.0f : 0.0f;
        float reducedFlag = reducedMotion ? 1.0f : 0.0f;
        int i1 = metalFxVertex(mesh, x, y, x, y, w, h, safeRadius, safePreset, lightFlag, safeVariant,
                safePhase, safeStrength, safeRing, safeShaderScale, safeScale, pausedFlag,
                disableGlowFlag, reducedFlag, color);
        int i2 = metalFxVertex(mesh, x, y + h, x, y, w, h, safeRadius, safePreset, lightFlag, safeVariant,
                safePhase, safeStrength, safeRing, safeShaderScale, safeScale, pausedFlag,
                disableGlowFlag, reducedFlag, color);
        int i3 = metalFxVertex(mesh, x + w, y + h, x, y, w, h, safeRadius, safePreset, lightFlag, safeVariant,
                safePhase, safeStrength, safeRing, safeShaderScale, safeScale, pausedFlag,
                disableGlowFlag, reducedFlag, color);
        int i4 = metalFxVertex(mesh, x + w, y, x, y, w, h, safeRadius, safePreset, lightFlag, safeVariant,
                safePhase, safeStrength, safeRing, safeShaderScale, safeScale, pausedFlag,
                disableGlowFlag, reducedFlag, color);
        mesh.quad(i1, i2, i3, i4);
        context.endAutoBatch(auto);
    }

    private static int metalFxVertex(MeshBuilder mesh, double px, double py,
                                     double x, double y, double w, double h,
                                     float radius, float preset, float light, float variant,
                                     float phase, float strength, float ringCssPx, float shaderScale,
                                     float scale, float paused, float disableGlow, float reducedMotion, int color) {
        return mesh.vec2(px, py).local2(px, py)
                .color((color >> 16) & 0xFF, (color >> 8) & 0xFF, color & 0xFF, (color >>> 24) & 0xFF)
                .vec4((float) x, (float) y, (float) w, (float) h)
                .vec4(radius, preset, light, variant)
                .vec4(phase, strength, ringCssPx, shaderScale)
                .vec4(scale, paused, disableGlow, reducedMotion)
                .vec4(0.0f, 0.0f, 0.0f, 0.0f)
                .vec4(0.0f, 0.0f, 0.0f, 0.0f)
                .next();
    }

    public void roundedSmokeFill(double x, double y, double w, double h,
                                 float radius,
                                 float fillRatio,
                                 boolean fromRight,
                                 int firstArgb,
                                 int secondArgb,
                                 int thirdArgb,
                                 float time,
                                 float smokeScale,
                                 float smokeMix,
                                 int octaves,
                                 float flowX,
                                 float flowY,
                                 float intensity) {
        roundedSmokeFill(x, y, w, h, radius, 0.0f, fillRatio, fromRight,
                firstArgb, secondArgb, thirdArgb, time, smokeScale, smokeMix, octaves, flowX, flowY, intensity);
    }

    public void moduleCategorySurface(double x, double y, double w, double h,
                                      float radius,
                                      double backdropX,
                                      double backdropY,
                                      double backdropW,
                                      double backdropH,
                                      float shaderBackdropRadius,
                                      int effectMode,
                                      float reveal,
                                      float time,
                                      float mouseX,
                                      float mouseY,
                                      float seed,
                                      int primaryArgb,
                                      int secondaryArgb,
                                      int highlightArgb,
                                      float intensity) {
        if (w <= 0.0 || h <= 0.0) return;
        float safeReveal = Math.clamp(reveal, 0.0f, 1.0f);
        float safeIntensity = Math.max(0.0f, intensity);
        if (safeReveal <= 0.0001f || safeIntensity <= 0.0001f) return;

        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.MODULE_CATEGORY_SURFACE, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();
        mesh.ensureQuadCapacity();

        int a0 = (primaryArgb >>> 24) & 0xFF;
        int r0 = (primaryArgb >>> 16) & 0xFF;
        int g0 = (primaryArgb >>> 8) & 0xFF;
        int b0 = primaryArgb & 0xFF;

        float r1 = ((secondaryArgb >>> 16) & 0xFF) / 255.0f;
        float g1 = ((secondaryArgb >>> 8) & 0xFF) / 255.0f;
        float b1 = (secondaryArgb & 0xFF) / 255.0f;

        float r2 = ((highlightArgb >>> 16) & 0xFF) / 255.0f;
        float g2 = ((highlightArgb >>> 8) & 0xFF) / 255.0f;
        float b2 = (highlightArgb & 0xFF) / 255.0f;
        float a2 = ((highlightArgb >>> 24) & 0xFF) / 255.0f;

        float mx = w > 0.0 ? Math.clamp((float) ((mouseX - x) / w), 0.0f, 1.0f) : 0.5f;
        float my = h > 0.0 ? Math.clamp((float) ((mouseY - y) / h), 0.0f, 1.0f) : 0.5f;
        float mode = Math.max(0, effectMode);

        int i1 = mesh.vec2(x, y).local2(x, y).color(r0, g0, b0, a0)
                .vec4((float) x, (float) y, (float) w, (float) h)
                .vec4(radius, mode, safeReveal, safeIntensity)
                .vec4(r1, g1, b1, shaderBackdropRadius)
                .vec4(r2, g2, b2, a2)
                .vec4(time, mx, my, seed)
                .vec4((float) backdropX, (float) backdropY, (float) backdropW, (float) backdropH)
                .next();
        int i2 = mesh.vec2(x, y + h).local2(x, y + h).color(r0, g0, b0, a0)
                .vec4((float) x, (float) y, (float) w, (float) h)
                .vec4(radius, mode, safeReveal, safeIntensity)
                .vec4(r1, g1, b1, shaderBackdropRadius)
                .vec4(r2, g2, b2, a2)
                .vec4(time, mx, my, seed)
                .vec4((float) backdropX, (float) backdropY, (float) backdropW, (float) backdropH)
                .next();
        int i3 = mesh.vec2(x + w, y + h).local2(x + w, y + h).color(r0, g0, b0, a0)
                .vec4((float) x, (float) y, (float) w, (float) h)
                .vec4(radius, mode, safeReveal, safeIntensity)
                .vec4(r1, g1, b1, shaderBackdropRadius)
                .vec4(r2, g2, b2, a2)
                .vec4(time, mx, my, seed)
                .vec4((float) backdropX, (float) backdropY, (float) backdropW, (float) backdropH)
                .next();
        int i4 = mesh.vec2(x + w, y).local2(x + w, y).color(r0, g0, b0, a0)
                .vec4((float) x, (float) y, (float) w, (float) h)
                .vec4(radius, mode, safeReveal, safeIntensity)
                .vec4(r1, g1, b1, shaderBackdropRadius)
                .vec4(r2, g2, b2, a2)
                .vec4(time, mx, my, seed)
                .vec4((float) backdropX, (float) backdropY, (float) backdropW, (float) backdropH)
                .next();
        mesh.quad(i1, i2, i3, i4);

        context.endAutoBatch(auto);
    }

    public void widgetSurface(double x, double y, double w, double h,
                              float radius, int kind, float hover, boolean enabled, boolean focused,
                              int primaryArgb, int secondaryArgb, int accentArgb,
                              float time, float mouseX, float mouseY,
                              float value, boolean dragging, float softness, float globalAlpha,
                              float gradientAngleDeg, float gradientIntensity, float fieldStrength) {
        if (w <= 0.0 || h <= 0.0) return;
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.WIDGET_SURFACE, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();
        mesh.ensureQuadCapacity();

        int pa = (primaryArgb >>> 24) & 0xFF;
        int pr = (primaryArgb >>> 16) & 0xFF;
        int pg = (primaryArgb >>> 8) & 0xFF;
        int pb = primaryArgb & 0xFF;
        float sr = ((secondaryArgb >>> 16) & 0xFF) / 255.0f;
        float sg = ((secondaryArgb >>> 8) & 0xFF) / 255.0f;
        float sb = (secondaryArgb & 0xFF) / 255.0f;
        float sa = ((secondaryArgb >>> 24) & 0xFF) / 255.0f;
        float ar = ((accentArgb >>> 16) & 0xFF) / 255.0f;
        float ag = ((accentArgb >>> 8) & 0xFF) / 255.0f;
        float ab = (accentArgb & 0xFF) / 255.0f;
        float aa = ((accentArgb >>> 24) & 0xFF) / 255.0f;
        float mx = w > 0.0 ? Math.clamp((float) ((mouseX - x) / w), 0.0f, 1.0f) : 0.5f;
        float my = h > 0.0 ? Math.clamp((float) ((mouseY - y) / h), 0.0f, 1.0f) : 0.5f;
        float safeHover = Math.clamp(hover, 0.0f, 1.0f);
        float safeValue = Math.clamp(value, 0.0f, 1.0f);
        float safeAlpha = Math.clamp(globalAlpha, 0.0f, 1.0f);
        float safeAngle = ((gradientAngleDeg % 360.0f) + 360.0f) % 360.0f;
        float angleRad = (float) Math.toRadians(safeAngle);
        float gradientDirX = (float) Math.cos(angleRad);
        float gradientDirY = (float) Math.sin(angleRad);
        float safeGradientIntensity = Math.clamp(gradientIntensity, 0.0f, 1.0f);
        float safeFieldStrength = Math.clamp(fieldStrength, 0.0f, 1.0f);

        int i1 = appendWidgetSurfaceVertex(mesh, x, y, pr, pg, pb, pa, x, y, w, h, radius, kind, safeHover, enabled, sr, sg, sb, sa, ar, ag, ab, aa, time, mx, my, focused, safeValue, dragging, softness, safeAlpha, gradientDirX, gradientDirY, safeGradientIntensity, safeFieldStrength);
        int i2 = appendWidgetSurfaceVertex(mesh, x, y + h, pr, pg, pb, pa, x, y, w, h, radius, kind, safeHover, enabled, sr, sg, sb, sa, ar, ag, ab, aa, time, mx, my, focused, safeValue, dragging, softness, safeAlpha, gradientDirX, gradientDirY, safeGradientIntensity, safeFieldStrength);
        int i3 = appendWidgetSurfaceVertex(mesh, x + w, y + h, pr, pg, pb, pa, x, y, w, h, radius, kind, safeHover, enabled, sr, sg, sb, sa, ar, ag, ab, aa, time, mx, my, focused, safeValue, dragging, softness, safeAlpha, gradientDirX, gradientDirY, safeGradientIntensity, safeFieldStrength);
        int i4 = appendWidgetSurfaceVertex(mesh, x + w, y, pr, pg, pb, pa, x, y, w, h, radius, kind, safeHover, enabled, sr, sg, sb, sa, ar, ag, ab, aa, time, mx, my, focused, safeValue, dragging, softness, safeAlpha, gradientDirX, gradientDirY, safeGradientIntensity, safeFieldStrength);
        mesh.quad(i1, i2, i3, i4);
        context.endAutoBatch(auto);
    }

    private static int appendWidgetSurfaceVertex(MeshBuilder mesh, double px, double py,
                                                  int r, int g, int b, int a,
                                                  double x, double y, double w, double h,
                                                  float radius, int kind, float hover, boolean enabled,
                                                  float sr, float sg, float sb, float sa,
                                                  float ar, float ag, float ab, float aa,
                                                  float time, float mouseX, float mouseY, boolean focused,
                                                  float value, boolean dragging, float softness, float globalAlpha,
                                                  float gradientDirX, float gradientDirY, float gradientIntensity, float fieldStrength) {
        return mesh.vec2(px, py).local2(px, py).color(r, g, b, a)
                .vec4((float) x, (float) y, (float) w, (float) h)
                .vec4(radius, kind, hover, enabled ? 1.0f : 0.0f)
                .vec4(sr, sg, sb, sa)
                .vec4(ar, ag, ab, aa)
                .vec4(time, mouseX, mouseY, focused ? 1.0f : 0.0f)
                .vec4(value, dragging ? 1.0f : 0.0f, softness, globalAlpha)
                .vec4(gradientDirX, gradientDirY, gradientIntensity, fieldStrength)
                .next();
    }

    public void menuSmokePuff(float centerX, float centerY, float radiusX, float radiusY,
                              float time, float seed, float intensity, float drift, int color) {
        if (radiusX <= 0f || radiusY <= 0f || intensity <= 0.001f) return;
        float x = centerX - radiusX * 1.45f;
        float y = centerY - radiusY * 1.45f;
        float w = radiusX * 2.9f;
        float h = radiusY * 2.9f;
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.MENU_SMOKE, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();
        mesh.ensureQuadCapacity();
        int a = (color >>> 24) & 255;
        int r = (color >>> 16) & 255;
        int g = (color >>> 8) & 255;
        int b = color & 255;
        int i1 = menuSmokeVertex(mesh, x, y, r, g, b, a, x, y, w, h,
                centerX, centerY, radiusX, radiusY, time, seed, intensity, drift);
        int i2 = menuSmokeVertex(mesh, x, y + h, r, g, b, a, x, y, w, h,
                centerX, centerY, radiusX, radiusY, time, seed, intensity, drift);
        int i3 = menuSmokeVertex(mesh, x + w, y + h, r, g, b, a, x, y, w, h,
                centerX, centerY, radiusX, radiusY, time, seed, intensity, drift);
        int i4 = menuSmokeVertex(mesh, x + w, y, r, g, b, a, x, y, w, h,
                centerX, centerY, radiusX, radiusY, time, seed, intensity, drift);
        mesh.quad(i1, i2, i3, i4);
        context.endAutoBatch(auto);
    }

    private static int menuSmokeVertex(MeshBuilder mesh, double x, double y,
                                      int r, int g, int b, int a,
                                      float rectX, float rectY, float rectW, float rectH,
                                      float centerX, float centerY, float radiusX, float radiusY,
                                      float time, float seed, float intensity, float drift) {
        return mesh.vec2(x, y).local2(x, y).color(r, g, b, a)
                .vec4(rectX, rectY, rectW, rectH)
                .vec4(centerX, centerY, radiusX, radiusY)
                .vec4(time, seed, intensity, drift)
                .next();
    }
}
