/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiTexturedQuadEncoder;
import combatant.client.render.engine.ui.geometry.UiShape;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

public record UiTexturedQuadComponent(
        GpuTextureView texture,
        GpuSampler sampler,
        double x, double y, double width, double height,
        double u0, double v0, double u1, double v1,
        int topLeft, int topRight, int bottomRight, int bottomLeft,
        boolean rotated, double pivotX, double pivotY, double degrees,
        float msdfPxRange, int atlasWidth, int atlasHeight,
        double opacity, RenderWarp transform, @Nullable UiShape clip) implements UiRenderComponent {
    public UiTexturedQuadComponent {
        Objects.requireNonNull(transform, "transform");
        opacity = Double.isFinite(opacity) ? Math.clamp(opacity, 0.0, 1.0) : 0.0;
    }

    public static UiTexturedQuadComponent quad(GpuTextureView texture, GpuSampler sampler,
                                               double x, double y, double width, double height) {
        return quad(texture, sampler, x, y, width, height, 0xFFFFFFFF);
    }

    public static UiTexturedQuadComponent quad(GpuTextureView texture, GpuSampler sampler,
                                               double x, double y, double width, double height, int color) {
        return uv(texture, sampler, x, y, width, height, 0, 0, 1, 1, color);
    }

    public static UiTexturedQuadComponent uv(GpuTextureView texture, GpuSampler sampler,
                                             double x, double y, double width, double height,
                                             double u0, double v0, double u1, double v1, int color) {
        return new UiTexturedQuadComponent(texture, sampler, x, y, width, height,
                u0, v0, u1, v1, color, color, color, color,
                false, 0, 0, 0, 0, 0, 0, 1, RenderWarp.IDENTITY, null);
    }

    public static UiTexturedQuadComponent rotated(GpuTextureView texture, GpuSampler sampler,
                                                  double pivotScreenX, double pivotScreenY,
                                                  double width, double height, double pivotX, double pivotY,
                                                  double degrees, double u0, double v0, double u1, double v1,
                                                  int color) {
        return new UiTexturedQuadComponent(texture, sampler, pivotScreenX, pivotScreenY, width, height,
                u0, v0, u1, v1, color, color, color, color,
                true, pivotX, pivotY, degrees, 0, 0, 0, 1, RenderWarp.IDENTITY, null);
    }

    public static UiTexturedQuadComponent msdf(GpuTextureView texture, GpuSampler sampler,
                                               double x, double y, double width, double height,
                                               int color, float pxRange, int atlasWidth, int atlasHeight) {
        return msdf(texture, sampler, x, y, width, height,
                color, color, color, color, pxRange, atlasWidth, atlasHeight);
    }

    public static UiTexturedQuadComponent msdf(GpuTextureView texture, GpuSampler sampler,
                                               double x, double y, double width, double height,
                                               int topLeft, int topRight, int bottomRight, int bottomLeft,
                                               float pxRange, int atlasWidth, int atlasHeight) {
        return new UiTexturedQuadComponent(texture, sampler, x, y, width, height,
                0, 0, 1, 1, topLeft, topRight, bottomRight, bottomLeft,
                false, 0, 0, 0, pxRange, atlasWidth, atlasHeight,
                1, RenderWarp.IDENTITY, null);
    }

    public boolean msdf() {
        return msdfPxRange > 0;
    }

    public UiTexturedQuadComponent opacity(double value) {
        return new UiTexturedQuadComponent(texture, sampler, x, y, width, height,
                u0, v0, u1, v1, topLeft, topRight, bottomRight, bottomLeft,
                rotated, pivotX, pivotY, degrees, msdfPxRange, atlasWidth, atlasHeight,
                value, transform, clip);
    }

    public UiTexturedQuadComponent transform(RenderWarp value) {
        return new UiTexturedQuadComponent(texture, sampler, x, y, width, height,
                u0, v0, u1, v1, topLeft, topRight, bottomRight, bottomLeft,
                rotated, pivotX, pivotY, degrees, msdfPxRange, atlasWidth, atlasHeight,
                opacity, value, clip);
    }

    public UiTexturedQuadComponent clip(UiShape value) {
        return new UiTexturedQuadComponent(texture, sampler, x, y, width, height,
                u0, v0, u1, v1, topLeft, topRight, bottomRight, bottomLeft,
                rotated, pivotX, pivotY, degrees, msdfPxRange, atlasWidth, atlasHeight,
                opacity, transform, value);
    }

    @Override
    public void encode(UiDrawContext context) {
        UiTexturedQuadEncoder.encode(context, this);
    }
}
