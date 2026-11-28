/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive.impl;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiDrawOperation;
import net.minecraft.resources.Identifier;

public final class UiRoundedTextureOperations {
    private UiRoundedTextureOperations() {}

    public record RoundedTexRect(double x, double y, double w, double h,
                               float radius, float softness,
                               double texX1, double texY1, double texX2, double texY2,
                               int argb, GpuTextureView samplerView, GpuSampler sampler) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.roundedTexture().roundedTexRect(x, y, w, h, radius, softness, texX1, texY1, texX2, texY2, argb, samplerView, sampler);
        }
    }

    public record RoundedTexMaskRect(double x, double y, double w, double h,
                                   float radius, float softness,
                                   double texX1, double texY1, double texX2, double texY2,
                                   int argb, GpuTextureView samplerView, GpuSampler sampler) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.roundedTexture().roundedTexMaskRect(x, y, w, h, radius, softness, texX1, texY1, texX2, texY2, argb, samplerView, sampler);
        }
    }

    public record RoundedTexMaskRectGradient(double x, double y, double w, double h,
                                           float radius, float softness,
                                           double texX1, double texY1, double texX2, double texY2,
                                           int startArgb, int endArgb, float angleDeg,
                                           GpuTextureView samplerView, GpuSampler sampler) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.roundedTexture().roundedTexMaskRectGradient(x, y, w, h, radius, softness, texX1, texY1, texX2, texY2, startArgb, endArgb, angleDeg, samplerView, sampler);
        }
    }

    public record RoundedTexRect2(double x, double y, double w, double h,
                               float radius, float softness, int argb,
                               Identifier textureId) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.roundedTexture().roundedTexRect(x, y, w, h, radius, softness, argb, textureId);
        }
    }

    public record RoundedTexMaskRect2(double x, double y, double w, double h,
                                   float radius, float softness, int argb,
                                   Identifier textureId) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.roundedTexture().roundedTexMaskRect(x, y, w, h, radius, softness, argb, textureId);
        }
    }

    public record RoundedTexMaskRectGradient2(double x, double y, double w, double h,
                                           float radius, float softness,
                                           int startArgb, int endArgb, float angleDeg,
                                           Identifier textureId) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.roundedTexture().roundedTexMaskRectGradient(x, y, w, h, radius, softness, startArgb, endArgb, angleDeg, textureId);
        }
    }

    public record RoundedTexRect4(double x, double y, double w, double h,
                               float radius, float softness,
                               double texX1, double texY1, double texX2, double texY2,
                               int argb, Identifier textureId) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.roundedTexture().roundedTexRect(x, y, w, h, radius, softness, texX1, texY1, texX2, texY2, argb, textureId);
        }
    }

    public record RoundedTexMaskRect4(double x, double y, double w, double h,
                                   float radius, float softness,
                                   double texX1, double texY1, double texX2, double texY2,
                                   int argb, Identifier textureId) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.roundedTexture().roundedTexMaskRect(x, y, w, h, radius, softness, texX1, texY1, texX2, texY2, argb, textureId);
        }
    }
}
