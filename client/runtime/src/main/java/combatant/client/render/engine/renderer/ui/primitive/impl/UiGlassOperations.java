/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive.impl;

import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.renderer.ui.primitive.UiDrawOperation;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.geometry.impl.UiCompoundSdf;
import combatant.client.render.engine.ui.geometry.impl.UiPrimitive;
import combatant.client.render.engine.ui.material.LiquidGlassPreset;

public final class UiGlassOperations {
    private UiGlassOperations() {}

    public record LiquidGlassCompound(UiCompoundSdf compound,
                                    int tintArgb,
                                    float glassAlpha,
                                    float blurAlpha,
                                    LiquidGlassPreset preset) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.glass().liquidGlassCompound(compound, tintArgb, glassAlpha, blurAlpha, preset);
        }
    }

    public record LiquidGlassCircle(double cx, double cy, double radius,
                                  float softness,
                                  int tintArgb,
                                  float globalAlpha,
                                  float fresnelPower,
                                  float fresnelAlpha,
                                  float baseAlpha,
                                  float fresnelMix,
                                  float distortPx,
                                  float squirclePower) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.glass().liquidGlassCircle(cx, cy, radius, softness, tintArgb, globalAlpha, fresnelPower, fresnelAlpha, baseAlpha, fresnelMix, distortPx, squirclePower);
        }
    }

    public record LiquidGlassSquircle(UiBoxShape squircle,
                                    int tintArgb,
                                    float glassAlpha,
                                    float blurAlpha,
                                    LiquidGlassPreset preset) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.glass().liquidGlassSquircle(squircle, tintArgb, glassAlpha, blurAlpha, preset);
        }
    }

    public record LiquidGlassPrimitive(UiPrimitive primitive,
                                     int tintArgb,
                                     float glassAlpha,
                                     float blurAlpha,
                                     LiquidGlassPreset preset) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.glass().liquidGlassPrimitive(primitive, tintArgb, glassAlpha, blurAlpha, preset);
        }
    }

    public record LiquidGlassPrimitive2(UiPrimitive primitive,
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
                                     float blurOffsetPx) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.glass().liquidGlassPrimitive(primitive, tintArgb, glassAlpha, blurAlpha, thickness, fresnelPower, fresnelAlpha, baseAlpha, fresnelMix, distortPx, prismStrength, prismPhase, blurQuality, blurOffsetPx);
        }
    }

    public record LiquidGlassCircle2(double cx, double cy, double radius,
                                  int tintArgb,
                                  float globalAlpha,
                                  LiquidGlassPreset preset) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.glass().liquidGlassCircle(cx, cy, radius, tintArgb, globalAlpha, preset);
        }
    }

    public record LiquidGlassRect10(double x, double y, double w, double h,
                                float radius,
                                int tintArgb,
                                float glassAlpha,
                                float blurAlpha,
                                LiquidGlassPreset preset,
                                float thicknessScale,
                                float squirclePower) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.glass().liquidGlassRect(x, y, w, h, radius, tintArgb, glassAlpha, blurAlpha, preset, thicknessScale, squirclePower);
        }
    }

    public record LiquidGlassRectCorners6(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       int tintArgb,
                                       float glassAlpha,
                                       float blurAlpha,
                                       LiquidGlassPreset preset,
                                       float thicknessScale,
                                       float squirclePower) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.glass().liquidGlassRectCorners(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL, tintArgb, glassAlpha, blurAlpha, preset, thicknessScale, squirclePower);
        }
    }

    public record LiquidGlassRectCorners10(double x, double y, double w, double h,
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
                                       float prismPhase) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.glass().liquidGlassRectCorners(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL, softness, tintArgb, glassAlpha, blurAlpha, fresnelPower, fresnelAlpha, baseAlpha, fresnelMix, distortPx, squirclePower, prismStrength, prismPhase);
        }
    }
}
