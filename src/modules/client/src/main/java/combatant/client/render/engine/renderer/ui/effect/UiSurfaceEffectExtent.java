/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.effect;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.mixininterface.IMsaaTexture;
import combatant.client.render.engine.core.ViewportContext;

/** Immutable screen-space domain shared by ordinary sampled and native table responses. */
record UiSurfaceEffectExtent(int framebufferWidth, int framebufferHeight, float logicalWidth, float logicalHeight) {
    UiSurfaceEffectExtent {
        if (framebufferWidth <= 0 || framebufferHeight <= 0 || !positiveFinite(logicalWidth)
                || !positiveFinite(logicalHeight))
            throw new IllegalArgumentException("Invalid surface effect extent");
    }

    static UiSurfaceEffectExtent capture(float width, float height, ViewportContext viewport) {
        return new UiSurfaceEffectExtent(pixels(width), pixels(height),
                viewport != null ? viewport.width() : width, viewport != null ? viewport.height() : height);
    }

    private static int pixels(float value) {
        if (!positiveFinite(value) || (double) value > Integer.MAX_VALUE || value != Math.floor(value))
            throw new IllegalArgumentException("Invalid surface effect framebuffer extent");
        return (int) value;
    }

    private static boolean positiveFinite(float value) {
        return Float.isFinite(value) && value > 0f;
    }

    boolean accepts(int width, int height, int samples, GpuFormat format) {
        return width == framebufferWidth && height == framebufferHeight && samples == 1
                && format == GpuFormat.RGBA8_UNORM;
    }

    boolean accepts(GpuTextureView view) {
        if (view == null || view.isClosed()) return false;
        var texture = view.texture();
        if (texture == null || texture.isClosed()) return false;
        int samples = texture instanceof IMsaaTexture msaa ? msaa.combatant$getSamples() : 1;
        return accepts(view.getWidth(0), view.getHeight(0), samples, texture.getFormat());
    }
}
