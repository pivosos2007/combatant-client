/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendSpec;
import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.ui.material.UiLiquidGlassMaterial;
import org.jetbrains.annotations.Nullable;

import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.clamp01;

public final class UiBackdropState {
    public static final UiBlurQuality DEFAULT_BLUR_QUALITY = UiBlurQuality.MEDIUM;
    public static final UiBlurQuality DEFAULT_LIQUID_GLASS_BLUR_QUALITY = UiBlurQuality.LIQUID_GLASS;
    public static final float DEFAULT_KAWASE_OFFSET_PX = 1.0f;
    public static final float LIQUID_GLASS_KAWASE_OFFSET_PX = 1.15f;

    @Nullable UiBackdropRequest.SceneSource liquidGlassSceneSourceOverride;
    @Nullable UiBackdropRequest.UiUnderlayMode liquidGlassUiUnderlayOverride;
    UiBlurQuality liquidGlassUiBlurQuality = UiBlurQuality.LOW;
    float liquidGlassUiBlurOffsetPx = 0.85f;
    float liquidGlassUiMix = 1.0f;
    UiLiquidGlassMaterial liquidGlassMaterial = UiLiquidGlassMaterial.DEFAULT;
    UiBackdropBlendSpec backdropBlend = UiBackdropBlendSpec.NORMAL;
    @Nullable UiBlurQuality liquidGlassBlurQualityOverride;
    float liquidGlassBlurOffsetOverridePx = Float.NaN;

    public void withLiquidGlassMaterial(UiLiquidGlassMaterial material, Runnable draw) {
        if (draw == null) return;
        UiLiquidGlassMaterial previous = liquidGlassMaterial;
        liquidGlassMaterial = material != null ? material : UiLiquidGlassMaterial.DEFAULT;
        try {
            draw.run();
        } finally {
            liquidGlassMaterial = previous;
        }
    }

    public void withBackdropBlend(UiBackdropBlendSpec blend, Runnable draw) {
        if (draw == null) return;
        UiBackdropBlendSpec previous = backdropBlend;
        backdropBlend = blend != null ? blend : UiBackdropBlendSpec.NORMAL;
        try {
            draw.run();
        } finally {
            backdropBlend = previous;
        }
    }

    public void withLiquidGlassBlurProfile(UiBlurQuality quality, float offsetPx, Runnable draw) {
        if (draw == null) return;
        UiBlurQuality previousQuality = liquidGlassBlurQualityOverride;
        float previousOffset = liquidGlassBlurOffsetOverridePx;
        liquidGlassBlurQualityOverride = quality != null ? quality : DEFAULT_LIQUID_GLASS_BLUR_QUALITY;
        liquidGlassBlurOffsetOverridePx = Float.isFinite(offsetPx)
                ? Math.max(0.0f, offsetPx)
                : LIQUID_GLASS_KAWASE_OFFSET_PX;
        try {
            draw.run();
        } finally {
            liquidGlassBlurQualityOverride = previousQuality;
            liquidGlassBlurOffsetOverridePx = previousOffset;
        }
    }

    public void withLiquidGlassSceneSource(UiBackdropRequest.SceneSource source, Runnable draw) {
        if (draw == null) return;
        UiBackdropRequest.SceneSource previous = liquidGlassSceneSourceOverride;
        liquidGlassSceneSourceOverride = source;
        try {
            draw.run();
        } finally {
            liquidGlassSceneSourceOverride = previous;
        }
    }

    public void withLiquidGlassUiUnderlay(UiBackdropRequest.UiUnderlayMode mode,
                                          UiBlurQuality blurQuality,
                                          float blurOffsetPx,
                                          float mix,
                                          Runnable draw) {
        if (draw == null) return;
        UiBackdropRequest.UiUnderlayMode previousMode = liquidGlassUiUnderlayOverride;
        UiBlurQuality previousQuality = liquidGlassUiBlurQuality;
        float previousOffset = liquidGlassUiBlurOffsetPx;
        float previousMix = liquidGlassUiMix;
        liquidGlassUiUnderlayOverride = mode != null ? mode : UiBackdropRequest.UiUnderlayMode.NONE;
        liquidGlassUiBlurQuality = blurQuality != null ? blurQuality : UiBlurQuality.LOW;
        liquidGlassUiBlurOffsetPx = Float.isFinite(blurOffsetPx) ? Math.max(0.0f, blurOffsetPx) : 0.85f;
        liquidGlassUiMix = clamp01(mix);
        try {
            draw.run();
        } finally {
            liquidGlassUiUnderlayOverride = previousMode;
            liquidGlassUiBlurQuality = previousQuality;
            liquidGlassUiBlurOffsetPx = previousOffset;
            liquidGlassUiMix = previousMix;
        }
    }
}
