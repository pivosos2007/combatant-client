/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.renderer.ui.primitive.impl.UiRoundedTextureOperations;
import net.minecraft.resources.Identifier;

public final class UiRoundedTextureComponent {
    private UiRoundedTextureComponent() {}

    public static UiDrawOperation roundedTexRect(double x, double y, double w, double h,
                               float radius, float softness,
                               double texX1, double texY1, double texX2, double texY2,
                               int argb, GpuTextureView samplerView, GpuSampler sampler) {
        return new UiRoundedTextureOperations.RoundedTexRect(x, y, w, h, radius, softness, texX1, texY1, texX2, texY2, argb, samplerView, sampler);
    }

    public static UiDrawOperation roundedTexMaskRect(double x, double y, double w, double h,
                                   float radius, float softness,
                                   double texX1, double texY1, double texX2, double texY2,
                                   int argb, GpuTextureView samplerView, GpuSampler sampler) {
        return new UiRoundedTextureOperations.RoundedTexMaskRect(x, y, w, h, radius, softness, texX1, texY1, texX2, texY2, argb, samplerView, sampler);
    }

    public static UiDrawOperation roundedTexMaskRectGradient(double x, double y, double w, double h,
                                           float radius, float softness,
                                           double texX1, double texY1, double texX2, double texY2,
                                           int startArgb, int endArgb, float angleDeg,
                                           GpuTextureView samplerView, GpuSampler sampler) {
        return new UiRoundedTextureOperations.RoundedTexMaskRectGradient(x, y, w, h, radius, softness, texX1, texY1, texX2, texY2, startArgb, endArgb, angleDeg, samplerView, sampler);
    }

    public static UiDrawOperation roundedTexRect(double x, double y, double w, double h,
                               float radius, float softness, int argb,
                               Identifier textureId) {
        return new UiRoundedTextureOperations.RoundedTexRect2(x, y, w, h, radius, softness, argb, textureId);
    }

    public static UiDrawOperation roundedTexRect(double x, double y, double w, double h,
                               float radius, int argb,
                               Identifier textureId) {
        return roundedTexRect(x, y, w, h, radius, 0.0f, argb, textureId);
    }

    public static UiDrawOperation roundedTexMaskRect(double x, double y, double w, double h,
                                   float radius, float softness, int argb,
                                   Identifier textureId) {
        return new UiRoundedTextureOperations.RoundedTexMaskRect2(x, y, w, h, radius, softness, argb, textureId);
    }

    public static UiDrawOperation roundedTexMaskRect(double x, double y, double w, double h,
                                   float radius, int argb,
                                   Identifier textureId) {
        return roundedTexMaskRect(x, y, w, h, radius, 0.0f, argb, textureId);
    }

    public static UiDrawOperation roundedTexMaskRectGradient(double x, double y, double w, double h,
                                           float radius, float softness,
                                           int startArgb, int endArgb, float angleDeg,
                                           Identifier textureId) {
        return new UiRoundedTextureOperations.RoundedTexMaskRectGradient2(x, y, w, h, radius, softness, startArgb, endArgb, angleDeg, textureId);
    }

    public static UiDrawOperation roundedTexRect(double x, double y, double w, double h,
                               float radius, float softness,
                               double texX1, double texY1, double texX2, double texY2,
                               int argb, Identifier textureId) {
        return new UiRoundedTextureOperations.RoundedTexRect4(x, y, w, h, radius, softness, texX1, texY1, texX2, texY2, argb, textureId);
    }

    public static UiDrawOperation roundedTexMaskRect(double x, double y, double w, double h,
                                   float radius, float softness,
                                   double texX1, double texY1, double texX2, double texY2,
                                   int argb, Identifier textureId) {
        return new UiRoundedTextureOperations.RoundedTexMaskRect4(x, y, w, h, radius, softness, texX1, texY1, texX2, texY2, argb, textureId);
    }

}
