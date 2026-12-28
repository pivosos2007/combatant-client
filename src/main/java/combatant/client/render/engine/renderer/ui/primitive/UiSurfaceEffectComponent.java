/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.ui.primitive.impl.UiSurfaceEffectOperations;

public final class UiSurfaceEffectComponent {
    private UiSurfaceEffectComponent() {}

    public static UiDrawOperation haloGlow(double x, double y, double w, double h, float radius,
                                           int variant, float phase, float progress, boolean translucent,
                                           boolean emphasized, int rim, boolean reducedMotion, int color) {
        return haloGlow(x, y, w, h, radius, variant, phase, progress, translucent,
                emphasized ? 1.0f : 0.0f, rim, reducedMotion, color);
    }

    public static UiDrawOperation haloGlow(double x, double y, double w, double h, float radius,
                                           int variant, float phase, float progress, boolean translucent,
                                           float emphasized, int rim, boolean reducedMotion, int color) {
        return new UiSurfaceEffectOperations.HaloGlow(x, y, w, h, radius, variant, phase, progress,
                translucent, emphasized, rim, reducedMotion, color);
    }

    public static UiDrawOperation gridBeam(double x, double y, double w, double h, float radius,
                                           int rows, int cols, int variant, boolean light,
                                           float phase, float duration, float strength, boolean breathe,
                                           boolean active, boolean reducedMotion, float[] colors, int color) {
        return new UiSurfaceEffectOperations.GridBeam(x, y, w, h, radius, rows, cols, variant, light,
                phase, duration, strength, breathe, active, reducedMotion, colors, color);
    }

    public static UiDrawOperation metalFx(double x, double y, double w, double h, float radius,
                                          int preset, boolean light, int variant, float phase, float strength,
                                          float ringCssPx, float shaderScale, float scale, boolean paused,
                                          boolean disableGlow, boolean reducedMotion, int color) {
        return new UiSurfaceEffectOperations.MetalFx(x, y, w, h, radius, preset, light, variant,
                phase, strength, ringCssPx, shaderScale, scale, paused, disableGlow, reducedMotion, color);
    }

    public static UiDrawOperation roundedSmokeFill(double x, double y, double w, double h,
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
        return new UiSurfaceEffectOperations.RoundedSmokeFill(x, y, w, h, radius, softness, fillRatio, fromRight, firstArgb, secondArgb, thirdArgb, time, smokeScale, smokeMix, octaves, flowX, flowY, intensity);
    }

    public static UiDrawOperation roundedSmokeFill(double x, double y, double w, double h,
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
        return roundedSmokeFill(x, y, w, h, radius, 0.0f, fillRatio, fromRight,
                firstArgb, secondArgb, thirdArgb, time, smokeScale, smokeMix, octaves, flowX, flowY, intensity);
    }

    public static UiDrawOperation moduleCategorySurface(double x, double y, double w, double h,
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
        return new UiSurfaceEffectOperations.ModuleCategorySurface(x, y, w, h, radius, backdropX, backdropY, backdropW, backdropH, shaderBackdropRadius, effectMode, reveal, time, mouseX, mouseY, seed, primaryArgb, secondaryArgb, highlightArgb, intensity);
    }

    public static UiDrawOperation widgetSurface(double x, double y, double w, double h,
                              float radius, int kind, float hover, boolean enabled, boolean focused,
                              int primaryArgb, int secondaryArgb, int accentArgb,
                              float time, float mouseX, float mouseY,
                              float value, boolean dragging, float softness, float globalAlpha,
                              float gradientAngleDeg, float gradientIntensity, float fieldStrength) {
        return new UiSurfaceEffectOperations.WidgetSurface(x, y, w, h, radius, kind, hover, enabled, focused, primaryArgb, secondaryArgb, accentArgb, time, mouseX, mouseY, value, dragging, softness, globalAlpha, gradientAngleDeg, gradientIntensity, fieldStrength);
    }

    public static UiDrawOperation menuSmokePuff(float centerX, float centerY, float radiusX, float radiusY,
                              float time, float seed, float intensity, float drift, int color) {
        return new UiSurfaceEffectOperations.MenuSmokePuff(centerX, centerY, radiusX, radiusY, time, seed, intensity, drift, color);
    }

}
