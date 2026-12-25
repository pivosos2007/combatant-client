/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

public enum LiquidGlassPreset {
    LIGHT(7.0f, -5.50f, 0.70f, 0.42f, 0.40f, 0.030f),
    BALANCED(11.0f, -7.50f, 0.78f, 0.52f, 0.42f, 0.040f),
    HEAVY(15.0f, -9.00f, 0.86f, 0.62f, 0.48f, 0.052f),
    HUD_SMALL(11.0f, -12.00f, 0.84f, 0.78f, 0.22f, 0.055f),
    HUD_LARGE(13.5f, -14.00f, 0.88f, 0.72f, 0.20f, 0.060f),
    HEALTH_BAR(3.25f, -18.00f, 0.52f, 0.96f, 0.055f, 0.0030f),
    // Same four-pass prepared Kawase quality as ordinary glass, but HUD glass uses
    // less lens thickness / distortion. Blur footprint is controlled by the
    // caller's separate offset profile, never by alpha or render resolution.
    HUD_SURFACE_SMALL(6.5f, -11.0f, 0.74f, 0.68f, 0.14f, 0.018f),
    HUD_SURFACE_LARGE(8.0f, -12.0f, 0.78f, 0.66f, 0.14f, 0.022f);

    public final float thicknessPx;
    public final float fresnelPower;
    public final float fresnelAlpha;
    public final float baseAlpha;
    public final float fresnelMix;
    public final float distortPx;

    LiquidGlassPreset(float thicknessPx,
                      float fresnelPower,
                      float fresnelAlpha,
                      float baseAlpha,
                      float fresnelMix,
                      float distortPx) {
        this.thicknessPx = thicknessPx;
        this.fresnelPower = fresnelPower;
        this.fresnelAlpha = fresnelAlpha;
        this.baseAlpha = baseAlpha;
        this.fresnelMix = fresnelMix;
        this.distortPx = distortPx;
    }
}
