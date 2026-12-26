/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.renderer.ui.primitive.impl.UiGlassOperations;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.geometry.impl.UiCompoundSdf;
import combatant.client.render.engine.ui.geometry.impl.UiPrimitive;
import combatant.client.render.engine.ui.material.LiquidGlassPreset;

public final class UiGlassComponent {
    private UiGlassComponent() {}

    public static UiDrawOperation liquidGlassCompound(UiCompoundSdf compound,
                                    int tintArgb,
                                    float glassAlpha,
                                    float blurAlpha,
                                    LiquidGlassPreset preset) {
        return new UiGlassOperations.LiquidGlassCompound(compound, tintArgb, glassAlpha, blurAlpha, preset);
    }

    public static UiDrawOperation liquidGlassCircle(double cx, double cy, double radius,
                                  float softness,
                                  int tintArgb,
                                  float globalAlpha,
                                  float fresnelPower,
                                  float fresnelAlpha,
                                  float baseAlpha,
                                  float fresnelMix,
                                  float distortPx,
                                  float squirclePower) {
        return new UiGlassOperations.LiquidGlassCircle(cx, cy, radius, softness, tintArgb, globalAlpha, fresnelPower, fresnelAlpha, baseAlpha, fresnelMix, distortPx, squirclePower);
    }

    public static UiDrawOperation liquidGlassSquircle(UiBoxShape squircle,
                                    int tintArgb,
                                    float glassAlpha,
                                    float blurAlpha,
                                    LiquidGlassPreset preset) {
        return new UiGlassOperations.LiquidGlassSquircle(squircle, tintArgb, glassAlpha, blurAlpha, preset);
    }

    public static UiDrawOperation liquidGlassPrimitive(UiPrimitive primitive,
                                     int tintArgb,
                                     float glassAlpha,
                                     float blurAlpha,
                                     LiquidGlassPreset preset) {
        return new UiGlassOperations.LiquidGlassPrimitive(primitive, tintArgb, glassAlpha, blurAlpha, preset);
    }

    public static UiDrawOperation liquidGlassPrimitive(UiPrimitive primitive,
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
        return new UiGlassOperations.LiquidGlassPrimitive2(primitive, tintArgb, glassAlpha, blurAlpha, thickness, fresnelPower, fresnelAlpha, baseAlpha, fresnelMix, distortPx, prismStrength, prismPhase, blurQuality, blurOffsetPx);
    }

    public static UiDrawOperation liquidGlassCircle(double cx, double cy, double radius,
                                  int tintArgb,
                                  float globalAlpha,
                                  LiquidGlassPreset preset) {
        return new UiGlassOperations.LiquidGlassCircle2(cx, cy, radius, tintArgb, globalAlpha, preset);
    }

    public static UiDrawOperation liquidGlassRect(double x, double y, double w, double h,
                                float radius, float softness,
                                int tintArgb,
                                float globalAlpha,
                                float fresnelPower,
                                float fresnelAlpha,
                                float baseAlpha,
                                float fresnelMix,
                                float distortPx) {
        return liquidGlassRect(x, y, w, h,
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

    public static UiDrawOperation liquidGlassRect(double x, double y, double w, double h,
                                float radius, float softness,
                                int tintArgb,
                                float globalAlpha,
                                float fresnelPower,
                                float fresnelAlpha,
                                float baseAlpha,
                                float fresnelMix,
                                float distortPx,
                                float squirclePower) {
        return liquidGlassRect(x, y, w, h,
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

    public static UiDrawOperation liquidGlassRect(double x, double y, double w, double h,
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
        return liquidGlassRect(x, y, w, h,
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

    public static UiDrawOperation liquidGlassRect(double x, double y, double w, double h,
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
        return liquidGlassRectCorners(x, y, w, h,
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

    public static UiDrawOperation liquidGlassRect(double x, double y, double w, double h,
                                float radius,
                                int tintArgb,
                                float globalAlpha,
                                LiquidGlassPreset preset) {
        return liquidGlassRect(x, y, w, h,
                radius,
                tintArgb,
                globalAlpha,
                globalAlpha,
                preset,
                1.0f,
                0.0f);
    }

    public static UiDrawOperation liquidGlassRect(double x, double y, double w, double h,
                                float radius,
                                int tintArgb,
                                float glassAlpha,
                                float blurAlpha,
                                LiquidGlassPreset preset) {
        return liquidGlassRect(x, y, w, h,
                radius,
                tintArgb,
                glassAlpha,
                blurAlpha,
                preset,
                1.0f,
                0.0f);
    }

    public static UiDrawOperation liquidGlassRect(double x, double y, double w, double h,
                                float radius,
                                int tintArgb,
                                float globalAlpha,
                                LiquidGlassPreset preset,
                                float squirclePower) {
        return liquidGlassRect(x, y, w, h,
                radius,
                tintArgb,
                globalAlpha,
                globalAlpha,
                preset,
                1.0f,
                squirclePower);
    }

    public static UiDrawOperation liquidGlassRect(double x, double y, double w, double h,
                                float radius,
                                int tintArgb,
                                float glassAlpha,
                                float blurAlpha,
                                LiquidGlassPreset preset,
                                float squirclePower) {
        return liquidGlassRect(x, y, w, h,
                radius,
                tintArgb,
                glassAlpha,
                blurAlpha,
                preset,
                1.0f,
                squirclePower);
    }

    public static UiDrawOperation liquidGlassRect(double x, double y, double w, double h,
                                float radius,
                                int tintArgb,
                                float globalAlpha,
                                LiquidGlassPreset preset,
                                float thicknessScale,
                                float squirclePower) {
        return liquidGlassRect(x, y, w, h, radius, tintArgb, globalAlpha, globalAlpha, preset, thicknessScale, squirclePower);
    }

    public static UiDrawOperation liquidGlassRect(double x, double y, double w, double h,
                                float radius,
                                int tintArgb,
                                float glassAlpha,
                                float blurAlpha,
                                LiquidGlassPreset preset,
                                float thicknessScale,
                                float squirclePower) {
        return new UiGlassOperations.LiquidGlassRect10(x, y, w, h, radius, tintArgb, glassAlpha, blurAlpha, preset, thicknessScale, squirclePower);
    }

    public static UiDrawOperation liquidGlassRectCorners(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       int tintArgb,
                                       float globalAlpha,
                                       LiquidGlassPreset preset) {
        return liquidGlassRectCorners(x, y, w, h,
                radiusTL, radiusTR, radiusBR, radiusBL,
                tintArgb,
                globalAlpha,
                globalAlpha,
                preset,
                1.0f,
                0.0f);
    }

    public static UiDrawOperation liquidGlassRectCorners(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       int tintArgb,
                                       float glassAlpha,
                                       float blurAlpha,
                                       LiquidGlassPreset preset) {
        return liquidGlassRectCorners(x, y, w, h,
                radiusTL, radiusTR, radiusBR, radiusBL,
                tintArgb,
                glassAlpha,
                blurAlpha,
                preset,
                1.0f,
                0.0f);
    }

    public static UiDrawOperation liquidGlassRectCorners(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       int tintArgb,
                                       float globalAlpha,
                                       LiquidGlassPreset preset,
                                       float squirclePower) {
        return liquidGlassRectCorners(x, y, w, h,
                radiusTL, radiusTR, radiusBR, radiusBL,
                tintArgb,
                globalAlpha,
                globalAlpha,
                preset,
                1.0f,
                squirclePower);
    }

    public static UiDrawOperation liquidGlassRectCorners(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       int tintArgb,
                                       float glassAlpha,
                                       float blurAlpha,
                                       LiquidGlassPreset preset,
                                       float squirclePower) {
        return liquidGlassRectCorners(x, y, w, h,
                radiusTL, radiusTR, radiusBR, radiusBL,
                tintArgb,
                glassAlpha,
                blurAlpha,
                preset,
                1.0f,
                squirclePower);
    }

    public static UiDrawOperation liquidGlassRectCorners(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       int tintArgb,
                                       float globalAlpha,
                                       LiquidGlassPreset preset,
                                       float thicknessScale,
                                       float squirclePower) {
        return liquidGlassRectCorners(x, y, w, h,
                radiusTL, radiusTR, radiusBR, radiusBL,
                tintArgb,
                globalAlpha,
                globalAlpha,
                preset,
                thicknessScale,
                squirclePower);
    }

    public static UiDrawOperation liquidGlassRectCorners(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       int tintArgb,
                                       float glassAlpha,
                                       float blurAlpha,
                                       LiquidGlassPreset preset,
                                       float thicknessScale,
                                       float squirclePower) {
        return new UiGlassOperations.LiquidGlassRectCorners6(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL, tintArgb, glassAlpha, blurAlpha, preset, thicknessScale, squirclePower);
    }

    public static UiDrawOperation liquidGlassRectCorners(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       float softness,
                                       int tintArgb,
                                       float globalAlpha,
                                       float fresnelPower,
                                       float fresnelAlpha,
                                       float baseAlpha,
                                       float fresnelMix,
                                       float distortPx) {
        return liquidGlassRectCorners(x, y, w, h,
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

    public static UiDrawOperation liquidGlassRectCorners(double x, double y, double w, double h,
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
        return liquidGlassRectCorners(x, y, w, h,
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

    public static UiDrawOperation liquidGlassRectCorners(double x, double y, double w, double h,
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
        return liquidGlassRectCorners(x, y, w, h,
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

    public static UiDrawOperation liquidGlassRectCorners(double x, double y, double w, double h,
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
        return new UiGlassOperations.LiquidGlassRectCorners10(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL, softness, tintArgb, glassAlpha, blurAlpha, fresnelPower, fresnelAlpha, baseAlpha, fresnelMix, distortPx, squirclePower, prismStrength, prismPhase);
    }

}
