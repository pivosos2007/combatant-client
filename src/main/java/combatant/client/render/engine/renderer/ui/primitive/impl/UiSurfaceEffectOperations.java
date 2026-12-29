/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive.impl;

import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiDrawOperation;
import combatant.client.render.engine.ui.material.UiEffectPalette;
import java.util.Objects;

public final class UiSurfaceEffectOperations {
    private UiSurfaceEffectOperations() {}

    public record HaloGlow(double x, double y, double w, double h, float radius,
                           int variant, float phase, float progress, boolean translucent, float emphasized,
                           boolean reducedMotion, int color, UiEffectPalette palette) implements UiDrawOperation {
        public HaloGlow {
            palette = Objects.requireNonNull(palette, "palette");
        }
        @Override public void encode(UiDrawContext context) {
            context.surfaceEffect().haloGlow(x, y, w, h, radius, variant, phase, progress, translucent,
                    emphasized, reducedMotion, color, palette);
        }
    }

    public record GridBeam(double x, double y, double w, double h, float radius,
                           int rows, int cols, float phase, float duration, float strength, boolean breathe,
                           boolean active, boolean reducedMotion, int color, UiEffectPalette palette)
            implements UiDrawOperation {
        public GridBeam {
            palette = Objects.requireNonNull(palette, "palette");
        }
        @Override public void encode(UiDrawContext context) {
            context.surfaceEffect().gridBeam(x, y, w, h, radius, rows, cols, phase, duration, strength,
                    breathe, active, reducedMotion, color, palette);
        }
    }

    public record MetalFx(double x, double y, double w, double h, float radius,
                          int variant, float phase, float strength, float ringCssPx, float shaderScale,
                          float scale, boolean paused, boolean disableGlow, boolean reducedMotion,
                          int color, UiEffectPalette palette) implements UiDrawOperation {
        public MetalFx {
            palette = Objects.requireNonNull(palette, "palette");
        }
        @Override public void encode(UiDrawContext context) {
            context.surfaceEffect().metalFx(x, y, w, h, radius, variant, phase, strength,
                    ringCssPx, shaderScale, scale, paused, disableGlow, reducedMotion, color, palette);
        }
    }

    public record RoundedSmokeFill(double x, double y, double w, double h,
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
                                 float intensity) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.surfaceEffect().roundedSmokeFill(x, y, w, h, radius, softness, fillRatio, fromRight, firstArgb, secondArgb, thirdArgb, time, smokeScale, smokeMix, octaves, flowX, flowY, intensity);
        }
    }

    public record ModuleCategorySurface(double x, double y, double w, double h,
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
                                      float intensity) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.surfaceEffect().moduleCategorySurface(x, y, w, h, radius, backdropX, backdropY, backdropW, backdropH, shaderBackdropRadius, effectMode, reveal, time, mouseX, mouseY, seed, primaryArgb, secondaryArgb, highlightArgb, intensity);
        }
    }

    public record WidgetSurface(double x, double y, double w, double h,
                              float radius, int kind, float hover, boolean enabled, boolean focused,
                              int primaryArgb, int secondaryArgb, int accentArgb,
                              float time, float mouseX, float mouseY,
                              float value, boolean dragging, float softness, float globalAlpha,
                              float gradientAngleDeg, float gradientIntensity, float fieldStrength) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.surfaceEffect().widgetSurface(x, y, w, h, radius, kind, hover, enabled, focused, primaryArgb, secondaryArgb, accentArgb, time, mouseX, mouseY, value, dragging, softness, globalAlpha, gradientAngleDeg, gradientIntensity, fieldStrength);
        }
    }

    public record MenuSmokePuff(float centerX, float centerY, float radiusX, float radiusY,
                              float time, float seed, float intensity, float drift, int color) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.surfaceEffect().menuSmokePuff(centerX, centerY, radiusX, radiusY, time, seed, intensity, drift, color);
        }
    }
}
