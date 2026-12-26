/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud;

import combatant.client.features.theme.Theme;
import combatant.client.features.theme.Themes;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.util.FastFps;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.renderer.ui.primitive.UiBlurComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiGlassComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiGlowComponent;
import combatant.client.render.engine.renderer.ui.runtime.core.UiMaterialInteractionState;
import combatant.client.render.engine.ui.material.LiquidGlassPreset;
import combatant.client.render.engine.ui.material.UiGlassInteraction;
import combatant.client.render.engine.ui.material.UiGlassOpticsSpec;
import combatant.client.render.engine.ui.material.UiGlassVisual;
import combatant.client.render.engine.ui.material.UiLiquidGlassMaterial;
import net.minecraft.client.Minecraft;

public enum HudRenderUtil {
    ;

    public static final int GLASS_BG = 0x660C0C0C;
    public static final float GLASS_PANEL_FILL_ALPHA = 0.165f;
    public static final float GLASS_SMALL_FILL_ALPHA = 0.212f;
    public static final float HUD_GLASS_KAWASE_OFFSET_PX = 0.38f;
    private static final UiGlassInteraction DEFAULT_LOCAL_INTERACTION =
            new UiGlassInteraction(0.5f, 0.5f, 0f, 0f, 0f, 0f, 0f, true);
    private static final UiLiquidGlassMaterial DEFAULT_LOCAL_MATERIAL = new UiLiquidGlassMaterial(
            UiGlassOpticsSpec.LIQUID,
            0f,
            UiLiquidGlassMaterial.DEFAULT.innerGlowStrength(),
            UiLiquidGlassMaterial.DEFAULT.innerGlowSizePx(),
            UiLiquidGlassMaterial.DEFAULT.innerGlowArgb(),
            UiLiquidGlassMaterial.DEFAULT.tintStrength(),
            DEFAULT_LOCAL_INTERACTION,
            UiGlassVisual.DEFAULT);

    public static int glassBackground() {
        return GLASS_BG;
    }

    public static int glassBackground(float alphaFactor) {
        return scaleAlpha(GLASS_BG, alphaFactor);
    }

    public static int glassBackgroundRgb() {
        return GLASS_BG & 0x00FFFFFF;
    }

    public static int glassPanelBackground(float alphaFactor) {
        return scaleAlpha(GLASS_BG, alphaFactor * GLASS_PANEL_FILL_ALPHA);
    }

    public static int glassSmallBackground(float alphaFactor) {
        return scaleAlpha(GLASS_BG, alphaFactor * GLASS_SMALL_FILL_ALPHA);
    }

    public static void drawBackdropBlur(float x,
                                        float y,
                                        float w,
                                        float h,
                                        float radius,
                                        boolean large,
                                        float alpha) {
        CombatantRenderSystem.ui().drawContext().submit(UiBlurComponent.backdropBlurRect(
                x, y, w, h, radius, large ? 12.0f : 6.0f, 1.0f,
                ScalarInterpolation.clampUnitIeee(alpha)));
    }

    public static void drawBackdropBlurCorners(float x,
                                               float y,
                                               float w,
                                               float h,
                                               float radiusTL,
                                               float radiusTR,
                                               float radiusBR,
                                               float radiusBL,
                                               boolean large,
                                               float alpha) {
        CombatantRenderSystem.ui().drawContext().submit(UiBlurComponent.backdropBlurRectCorners(
                x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL,
                large ? 12.0f : 6.0f, 1.0f,
                ScalarInterpolation.clampUnitIeee(alpha)));
    }

    public static void drawReactiveGlass(float x, float y, float w, float h,
                                         float radius, float scale, boolean large,
                                         float blurAlpha, float glassAlpha,
                                         UiMaterialInteractionState owner,
                                         UiGlassOpticsSpec optics, boolean stacked) {
        drawReactiveGlass(x, y, w, h, radius, scale, large, blurAlpha, glassAlpha,
                owner, optics, stacked, 0f);
    }

    public static void drawReactiveGlass(float x, float y, float w, float h,
                                         float radius, float scale, boolean large,
                                         float blurAlpha, float glassAlpha,
                                         UiMaterialInteractionState owner,
                                         UiGlassOpticsSpec optics, boolean stacked,
                                         float frostPx) {
        drawReactiveGlass(x, y, w, h, radius, scale, large, blurAlpha, glassAlpha,
                owner, optics, stacked, frostPx, 0f);
    }

    public static void drawReactiveGlass(float x, float y, float w, float h,
                                         float radius, float scale, boolean large,
                                         float blurAlpha, float glassAlpha,
                                         UiMaterialInteractionState owner,
                                         UiGlassOpticsSpec optics, boolean stacked,
                                         float frostPx, float hoverTiltDegrees) {
        drawReactiveGlass(x, y, w, h, radius, scale, large, blurAlpha, glassAlpha,
                owner, optics, stacked, frostPx, hoverTiltDegrees, UiGlassVisual.DEFAULT);
    }

    public static void drawReactiveGlass(float x, float y, float w, float h,
                                         float radius, float scale, boolean large,
                                         float blurAlpha, float glassAlpha,
                                         UiMaterialInteractionState owner,
                                         UiGlassOpticsSpec optics, boolean stacked,
                                         float frostPx, float hoverTiltDegrees, UiGlassVisual visual) {
        if (w <= 0f || h <= 0f) return;
        UiGlassOpticsSpec spec = optics != null ? optics : UiGlassOpticsSpec.LIQUID;
        if (blurAlpha <= 0.001f && glassAlpha <= 0.001f) return;
        UiGlassInteraction interaction = DEFAULT_LOCAL_INTERACTION;
        Minecraft mc = Minecraft.getInstance();
        if (owner != null && mc != null && mc.getWindow() != null && mc.mouseHandler != null) {
            float rawWidth = Math.max(1, mc.getWindow().getScreenWidth());
            float rawHeight = Math.max(1, mc.getWindow().getScreenHeight());
            ViewportContext viewport = ViewportContext.current();
            float viewportWidth = viewport != null ? Math.max(1f, viewport.width()) : rawWidth;
            float viewportHeight = viewport != null ? Math.max(1f, viewport.height()) : rawHeight;
            float mouseX = (float) combatant.client.input.MousePosition.xpos(mc) / rawWidth * viewportWidth;
            float mouseY = (float) combatant.client.input.MousePosition.ypos(mc) / rawHeight * viewportHeight;
            boolean down = combatant.client.input.CombatantInput.state().isPressed(
                    combatant.client.input.InputDevice.MOUSE, combatant.client.input.InputKeys.MOUSE_LEFT);
            interaction = owner.sample(mouseX, mouseY, down, x, y, w, h,
                    spec.interactionViscosity(), spec.interactionStrength(), System.nanoTime());
        }
        UiGlassOpticsSpec effectiveOptics = spec;
        if (hoverTiltDegrees > 0.001f && spec.interactionStrength() > 0f && interaction.local()) {
            float response = Math.min(1.0f, interaction.activity() + interaction.press() * 0.35f);
            float leanX = (interaction.y() - 0.5f) * 2f * hoverTiltDegrees * response;
            float leanY = (interaction.x() - 0.5f) * 2f * hoverTiltDegrees * response;
            effectiveOptics = spec.withTilt(spec.tiltXDegrees() + leanX, spec.tiltYDegrees() + leanY);
        }
        UiGlassVisual resolvedVisual = visual == null || !visual.custom()
                ? HudClimateSurface.glassVisual(true) : visual;
        UiLiquidGlassMaterial material = effectiveOptics == UiGlassOpticsSpec.LIQUID
                && interaction == DEFAULT_LOCAL_INTERACTION
                && frostPx == 0f
                && resolvedVisual == UiGlassVisual.DEFAULT
                ? DEFAULT_LOCAL_MATERIAL
                : new UiLiquidGlassMaterial(
                        effectiveOptics,
                        frostPx,
                        UiLiquidGlassMaterial.DEFAULT.innerGlowStrength(),
                        UiLiquidGlassMaterial.DEFAULT.innerGlowSizePx(),
                        UiLiquidGlassMaterial.DEFAULT.innerGlowArgb(),
                        UiLiquidGlassMaterial.DEFAULT.tintStrength(),
                        interaction,
                        resolvedVisual);
        UiDrawContext renderer = CombatantRenderSystem.ui().drawContext();
        Runnable materialDraw = () -> renderer.backdrop().withLiquidGlassBlurProfile(
                UiBlurQuality.LIQUID_GLASS, HUD_GLASS_KAWASE_OFFSET_PX,
                () -> renderer.backdrop().withLiquidGlassMaterial(material, () -> drawLiquidGlass(x, y, w, h, radius, scale, large,
                        blurAlpha, glassAlpha)));
        if (stacked) {
            renderer.backdrop().withLiquidGlassSceneSource(
                    UiBackdropRequest.SceneSource.STACKED_LENSES, materialDraw);
        } else {
            materialDraw.run();
        }
    }

    public static void drawLiquidGlass(float x,
                                       float y,
                                       float w,
                                       float h,
                                       float radius,
                                       float scale,
                                       boolean large,
                                       float alpha) {
        drawLiquidGlass(x, y, w, h, radius, scale, large, alpha, alpha);
    }

    public static void drawLiquidGlass(float x,
                                       float y,
                                       float w,
                                       float h,
                                       float radius,
                                       float scale,
                                       boolean large,
                                       float blurAlpha,
                                       float glassAlpha) {
        if (blurAlpha <= 0.001f && glassAlpha <= 0.001f) return;

        float materialAlpha = ScalarInterpolation.clampUnitIeee(glassAlpha);
        float safeScale = Math.max(0.001f, scale);
        if (materialAlpha <= 0.001f) return;
        LiquidGlassPreset preset = large
                ? LiquidGlassPreset.HUD_SURFACE_LARGE
                : LiquidGlassPreset.HUD_SURFACE_SMALL;

        CombatantRenderSystem.ui().drawContext().backdrop().withLiquidGlassBlurProfile(
                UiBlurQuality.LIQUID_GLASS, HUD_GLASS_KAWASE_OFFSET_PX,
                () -> CombatantRenderSystem.ui().drawContext().submit(UiGlassComponent.liquidGlassRect(
                        x, y, w, h, radius, 0xFFFFFFFF, materialAlpha, 1.0f,
                        preset, safeScale, 0.0f)));
    }

    public static void drawLiquidGlassCorners(float x,
                                              float y,
                                              float w,
                                              float h,
                                              float radiusTL,
                                              float radiusTR,
                                              float radiusBR,
                                              float radiusBL,
                                              float scale,
                                              boolean large,
                                              float alpha) {
        drawLiquidGlassCorners(
                x,
                y,
                w,
                h,
                radiusTL,
                radiusTR,
                radiusBR,
                radiusBL,
                scale,
                large,
                alpha,
                0xFFFFFFFF
        );
    }

    public static void drawLiquidGlassCorners(float x,
                                              float y,
                                              float w,
                                              float h,
                                              float radiusTL,
                                              float radiusTR,
                                              float radiusBR,
                                              float radiusBL,
                                              float scale,
                                              boolean large,
                                              float alpha,
                                              int tintArgb) {
        drawLiquidGlassCorners(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL, scale, large, alpha, alpha, tintArgb);
    }

    public static void drawLiquidGlassCorners(float x,
                                              float y,
                                              float w,
                                              float h,
                                              float radiusTL,
                                              float radiusTR,
                                              float radiusBR,
                                              float radiusBL,
                                              float scale,
                                              boolean large,
                                              float blurAlpha,
                                              float glassAlpha,
                                              int tintArgb) {
        if (blurAlpha <= 0.001f && glassAlpha <= 0.001f) return;

        float materialAlpha = ScalarInterpolation.clampUnitIeee(glassAlpha);
        float safeScale = Math.max(0.001f, scale);
        if (materialAlpha <= 0.001f) return;
        LiquidGlassPreset preset = large
                ? LiquidGlassPreset.HUD_SURFACE_LARGE
                : LiquidGlassPreset.HUD_SURFACE_SMALL;

        CombatantRenderSystem.ui().drawContext().backdrop().withLiquidGlassBlurProfile(
                UiBlurQuality.LIQUID_GLASS, HUD_GLASS_KAWASE_OFFSET_PX,
                () -> CombatantRenderSystem.ui().drawContext().submit(UiGlassComponent.liquidGlassRectCorners(
                        x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL,
                        tintArgb, materialAlpha, 1.0f, preset, safeScale, 0.0f)));
    }

    public static final String PANEL_STYLE_DEFAULT = "Default";
    public static final String PANEL_STYLE_ACCENT = "Accent";
    public static final String PANEL_STYLE_GRADIENT = "Gradient";
    public static final String SHADOW_MODE_BLACK = "Black";
    public static final String SHADOW_MODE_THEME = "Theme";

    public record ThemeGradient(int start, int end, float angleDeg) {
    }

    /**
     * Returns a theme-driven accent gradient suitable for HUD outlines/glows.
     * Theme stroke-gradient colors are preferred when defined; otherwise the regular
     * accent/accent-soft pair is used. The returned gradient is normalized top -> bottom.
     */
    public static ThemeGradient themeAccentGradient(int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        Themes.GradientSpec gradient = Themes.hudAccentGradient();
        return new ThemeGradient(
                setAlpha(gradient.start(), a),
                setAlpha(gradient.end(), a),
                gradient.angleDeg()
        );
    }

    /**
     * Returns the foreground gradient, preserving its configured angle.
     * The alpha argument replaces the opacity of both endpoints.
     */
    public static ThemeGradient themeForegroundGradient(int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        Themes.GradientSpec gradient = Themes.hudForegroundGradient();
        return new ThemeGradient(
                setAlpha(gradient.start(), a),
                setAlpha(gradient.end(), a),
                gradient.angleDeg()
        );
    }

    /** Selector/health accent gradient with the lighter fallback endpoint. */
    public static ThemeGradient themeSelectionGradient(int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        Themes.GradientSpec gradient = Themes.hudSelectionGradient();
        return new ThemeGradient(
                setAlpha(gradient.start(), a),
                setAlpha(gradient.end(), a),
                gradient.angleDeg()
        );
    }

    /** Returns the actual theme surface gradient, falling back to its accent gradient. */
    public static ThemeGradient themePanelGradient(int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        Themes.GradientSpec gradient = Themes.hudPanelGradient();
        return new ThemeGradient(
                setAlpha(gradient.start(), a),
                setAlpha(gradient.end(), a),
                gradient.angleDeg()
        );
    }

    /** Mixes a neutral HUD surface with one endpoint of the theme's real gradient. */
    public static int gradientSurface(int surface, int themeColor, float strength) {
        float amount = ScalarInterpolation.clampUnitIeee(strength);
        int alpha = (surface >>> 24) & 0xFF;
        return setAlpha(mixColor(surface, setAlpha(themeColor, alpha), amount), alpha);
    }

    /** Mixes a panel surface towards the active theme accent without changing its alpha. */
    public static int accentSurface(int color, float strength) {
        Themes.Theme current = Theme.theme();
        if (current == null) return color;
        int alpha = (color >>> 24) & 0xFF;
        return setAlpha(mixColor(color, current.accent(), strength), alpha);
    }

    /**
     * Draws an optional HUD stroke. Theme-gradient mode is explicitly vertical: top -> bottom.
     */
    public static void drawHudStroke(UiDrawContext renderer,
                                     float x, float y, float w, float h,
                                     float radius, float softness, float thickness,
                                     int solidColor, boolean themeGradient,
                                     int alpha, float alphaFactor) {
        if (renderer == null || w <= 0.0f || h <= 0.0f || thickness <= 0.0f) return;
        int resolvedAlpha = Math.round(Math.max(0, Math.min(255, alpha))
                * ScalarInterpolation.clampUnitIeee(alphaFactor));
        if (resolvedAlpha <= 0) return;

        if (themeGradient) {
            ThemeGradient gradient = themeAccentGradient(resolvedAlpha);
            renderer.submit(UiBoxComponent.roundedRectStrokeGradient(
                    x, y, w, h, radius, softness, thickness,
                    gradient.start(), gradient.end(), gradient.angleDeg()
            ));
            return;
        }

        renderer.submit(UiBoxComponent.roundedRectStroke(
                x, y, w, h, radius, softness, thickness,
                setAlpha(solidColor, resolvedAlpha)
        ));
    }

    /**
     * Uses the theme accent gradient when available in theme-colored mode;
     * otherwise uses the solid accent color.
     */
    public static void drawHudShadow(UiDrawContext renderer,
                                     float x, float y, float w, float h,
                                     float radius, float scale,
                                     boolean themeColored, int alpha, float alphaFactor) {
        drawHudShadow(renderer, x, y, w, h, radius, scale,
                themeColored, alpha, alphaFactor, 1.0f);
    }

    public static void drawHudShadow(UiDrawContext renderer,
                                     float x, float y, float w, float h,
                                     float radius, float scale,
                                     boolean themeColored, int alpha, float alphaFactor,
                                     float themeStrength) {
        if (renderer == null || w <= 0.0f || h <= 0.0f) return;
        int resolvedAlpha = Math.round(Math.max(0, Math.min(255, alpha))
                * ScalarInterpolation.clampUnitIeee(alphaFactor));
        if (resolvedAlpha <= 0) return;

        float safeScale = Math.max(0.001f, scale);
        float blur = 6.0f * safeScale;
        float innerAlpha = 0.055f;
        if (!themeColored) {
            renderer.submit(UiGlowComponent.roundedRectSoftShadow(
                    x, y, w, h, radius, blur, innerAlpha, setAlpha(0xFF000000, resolvedAlpha)
            ));
            return;
        }

        Themes.GradientSpec gradient = Themes.hudShadowGradient();
        float colorStrength = ScalarInterpolation.clampUnitIeee(themeStrength);
        int black = setAlpha(0xFF000000, resolvedAlpha);
        int start = setAlpha(mixColor(black, gradient.start(), colorStrength), resolvedAlpha);
        int end = setAlpha(mixColor(black, gradient.end(), colorStrength), resolvedAlpha);
        if ((start & 0x00FFFFFF) == (end & 0x00FFFFFF)) {
            renderer.submit(UiGlowComponent.roundedRectSoftShadow(x, y, w, h, radius, blur, innerAlpha, start));
        } else {
            renderer.submit(UiGlowComponent.roundedRectSoftShadowGradient(
                    x, y, w, h, radius, blur, innerAlpha,
                    start, end, gradient.angleDeg()
            ));
        }
    }

    public static void drawHudBackground(UiDrawContext renderer,
                                         float x, float y,
                                         float w, float h,
                                         float radius, float softness,
                                         int solidColor,
                                         boolean useGradient) {
        if (renderer == null) return;
        if (useGradient) {
            int alpha = (solidColor >>> 24) & 0xFF;
            Themes.GradientSpec gradient = Themes.hudBackgroundGradient();
            int start = setAlpha(gradient.start(), alpha);
            int end = setAlpha(gradient.end(), alpha);
            renderer.submit(UiBoxComponent.roundedRectGradient(x, y, w, h, radius, softness, start, end, gradient.angleDeg()));
        } else {
            renderer.submit(UiBoxComponent.roundedRect(x, y, w, h, radius, softness, solidColor));
        }
    }

    public static int setAlpha(int color, int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        return (color & 0x00FFFFFF) | (a << 24);
    }

    public static int scaleAlpha(int color, float factor) {
        factor = Math.max(0f, Math.min(1f, factor));
        int a = (color >>> 24) & 0xFF;
        int na = (int) (a * factor);
        return (color & 0x00FFFFFF) | ((na & 0xFF) << 24);
    }

    public static int mixColor(int from, int to, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int a = (int) (((from >>> 24) & 0xFF) * (1 - t) + ((to >>> 24) & 0xFF) * t);
        int r = (int) (((from >>> 16) & 0xFF) * (1 - t) + ((to >>> 16) & 0xFF) * t);
        int g = (int) (((from >>> 8) & 0xFF) * (1 - t) + ((to >>> 8) & 0xFF) * t);
        int b = (int) (((from) & 0xFF) * (1 - t) + ((to) & 0xFF) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static int mixRgb(int baseColor, int targetRgb, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int a = (baseColor >>> 24) & 0xFF;
        int r = (baseColor >>> 16) & 0xFF;
        int g = (baseColor >>> 8) & 0xFF;
        int b = baseColor & 0xFF;
        int tr = (targetRgb >>> 16) & 0xFF;
        int tg = (targetRgb >>> 8) & 0xFF;
        int tb = targetRgb & 0xFF;
        int nr = (int) (r * (1 - t) + tr * t);
        int ng = (int) (g * (1 - t) + tg * t);
        int nb = (int) (b * (1 - t) + tb * t);
        return (a << 24) | (nr << 16) | (ng << 8) | nb;
    }

    public static float animateVisibility(float current, boolean visible) {
        float target = visible ? 1.0f : 0.0f;
        float duration = visible ? 0.30f : 0.20f;
        float step = duration <= 0.0f ? 1.0f : ScalarInterpolation.clampUnitIeee(FastFps.frameTiming().frameDeltaSeconds() / duration);
        if (current < target) {
            current = Math.min(target, current + step);
        } else {
            current = Math.max(target, current - step);
        }
        return ScalarInterpolation.snapWithinIeee(current, target, 0.001f);
    }

    public static float visibilityScale(float progress) {
        return Easing.OUT_BACK.applyBackClampedIeee(progress, 1.0f);
    }

    public static float animateDimension(float current, float target) {
        if (current < 0.0f) return target;
        float progress = ScalarInterpolation.clampUnitIeee(FastFps.frameTiming().frameDeltaSeconds() / 0.10f);
        float eased = 1.0f - (float) Math.pow(1.0f - progress, 4.0f);
        float next = ScalarInterpolation.lerpClampedNativePrecision(current, target, eased);
        return ScalarInterpolation.snapWithinIeee(next, target, 0.05f);
    }
}
