/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.style.UiColor;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.material.UiGlassInteraction;
import combatant.client.render.engine.ui.material.UiGlassOpticsSpec;
import combatant.client.render.engine.ui.material.UiLiquidGlassMaterial;
import combatant.client.render.engine.ui.material.UiMaterialCatalog;
import java.util.Locale;
import net.minecraft.client.Minecraft;

/** Script-facing selection of automatic, sharp or independently blurred UI underlay. */
final class UiBackdropRuntime {
    private UiBackdropRuntime() {
    }

    static void drawLiquidGlass(UiDrawContext renderer, UiProps props, Runnable draw) {
        drawLiquidGlass(renderer, null, null, props, draw);
    }

    static void drawLiquidGlass(UiDrawContext renderer, UiNode node, UiRect bounds,
                                UiProps props, Runnable draw) {
        if (renderer == null || draw == null) return;

        float frostedJitter = props != null ? props.number("glassFrostedJitter", 0.0f) : 0.0f;
        if (props != null && props.bool("glassFrosted", false) && frostedJitter <= 0.001f) {
            frostedJitter = 0.75f;
        }
        float innerGlow = props != null ? props.number("glassInnerGlow", 0.0f) : 0.0f;
        float innerGlowSize = props != null ? props.number("glassInnerGlowSize", 10.0f) : 10.0f;
        int innerGlowColor = materialColor(props != null ? props.get("glassInnerGlowColor") : null, 0xFFFFFFFF);
        String opticsName = props != null
                ? props.string("glassOptics", props.string("materialMode", "reactive-refraction"))
                : "reactive-refraction";
        UiGlassOpticsSpec baseOptics = UiMaterialCatalog.glass(opticsName);
        float interactionStrength = props == null || !props.bool("glassInteraction", false)
                ? 0.0f
                : props != null
                ? props.number("glassInteractionStrength", baseOptics.interactionStrength())
                : baseOptics.interactionStrength();
        UiGlassOpticsSpec optics = baseOptics
                .withRefraction(props != null ? props.number("glassRefraction", baseOptics.refraction()) : baseOptics.refraction())
                .withBevel(props != null ? props.number("glassBevelWidth", baseOptics.bevelWidth()) : baseOptics.bevelWidth(),
                        props != null ? props.number("glassBevelDepth", baseOptics.bevelDepth()) : baseOptics.bevelDepth())
                .withInteractionStrength(interactionStrength)
                .withFluid(props != null ? props.number("glassInteractionRadius", baseOptics.interactionRadius()) : baseOptics.interactionRadius(),
                        props != null ? props.number("glassInteractionViscosity", baseOptics.interactionViscosity()) : baseOptics.interactionViscosity())
                .withCleanReveal(props != null ? props.number("glassCleanReveal", baseOptics.cleanReveal()) : baseOptics.cleanReveal())
                .withChromaticAberration(props != null ? props.number("glassAberration", baseOptics.chromaticAberration()) : baseOptics.chromaticAberration())
                .withMagnification(props != null ? props.number("glassMagnification", baseOptics.magnification()) : baseOptics.magnification())
                .withShapeDeformation(props != null && props.bool("glassDeformShape", baseOptics.shapeDeformation()))
                .withTilt(props != null ? props.number("glassTiltX", baseOptics.tiltXDegrees()) : baseOptics.tiltXDegrees(),
                        props != null ? props.number("glassTiltY", baseOptics.tiltYDegrees()) : baseOptics.tiltYDegrees())
                .withSpecular(props == null ? baseOptics.specular()
                        : props.bool("glassSpecular", baseOptics.specular()));
        if (props != null) {
            optics = optics.withOpticalThickness(props.number("glassOpticalThickness", optics.opticalThickness()))
                    .withRefractiveIndex(props.number("glassIOR", optics.refractiveIndex()))
                    .withSurfaceRoughness(props.number("glassRoughness", optics.surfaceRoughness()))
                    .withFrost(props.number("glassFrost", optics.frost()))
                    .withThinFilm(props.number("glassFilmThicknessNm", optics.filmThicknessNm()),
                            props.number("glassFilmStrength", optics.filmStrength()))
                    .withReactiveCoating(props.number("glassCoatingResponse", optics.reactiveCoating()));
        }
        optics = optics.withThemeBlend(props != null
                ? props.number("glassThemeBlend", 0.0f) : 0.0f);
        UiLiquidGlassMaterial material = new UiLiquidGlassMaterial(
                optics, frostedJitter, innerGlow, innerGlowSize, innerGlowColor);
        if (props != null) {
            material = material.withTintStrength(props.number("glassTintStrength", material.tintStrength()));
        }
        if (props != null && (props.bool("glassIce", false)
                || "ice".equalsIgnoreCase(props.string("glassMaterial", ""))
                || "ice".equalsIgnoreCase(props.string("materialMode", "")))) {
            var baseIce = combatant.client.render.engine.ui.material.UiIceMaterialSpec.LIGHT;
            material = material.withIce(new combatant.client.render.engine.ui.material.UiIceMaterialSpec(
                    props.number("iceSeed", baseIce.seed()),
                    props.number("iceDensity", baseIce.density()),
                    props.number("iceFrost", baseIce.frost()),
                    props.number("iceCracks", baseIce.cracks()),
                    props.number("iceBlueAbsorption", baseIce.blueAbsorption()),
                    props.number("iceDisplacementPx", baseIce.displacementPx()),
                    props.number("iceFacetContrast", baseIce.facetContrast()),
                    props.number("iceClarity", baseIce.clarity())));
        }
        if (node != null && bounds != null && optics.interactionStrength() > 0.0f) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getWindow() != null && mc.mouseHandler != null) {
                ViewportContext viewport = ViewportContext.current();
                float viewportW = viewport != null ? Math.max(1f, viewport.width())
                        : Math.max(1f, mc.getWindow().getScreenWidth());
                float viewportH = viewport != null ? Math.max(1f, viewport.height())
                        : Math.max(1f, mc.getWindow().getScreenHeight());
                float pointerX = (float) combatant.client.input.MousePosition.xpos(mc)
                        / Math.max(1, mc.getWindow().getScreenWidth()) * viewportW;
                float pointerY = (float) combatant.client.input.MousePosition.ypos(mc)
                        / Math.max(1, mc.getWindow().getScreenHeight()) * viewportH;
                boolean pressed = combatant.client.input.CombatantInput.state().isPressed(
                        combatant.client.input.InputDevice.MOUSE, combatant.client.input.InputKeys.MOUSE_LEFT);
                UiGlassInteraction interaction = node.state().materialInteraction().sample(
                        pointerX, pointerY, pressed,
                        (float) bounds.x(), (float) bounds.y(),
                        (float) bounds.width(), (float) bounds.height(),
                        optics.interactionViscosity(), optics.interactionStrength(), System.nanoTime(),
                        props != null && props.bool("glassDismiss", false));
                material = material.withInteraction(interaction);
            }
        }

        // Scripted draggable HUDs use the same weather film as native HUD glass.
        // Preserve explicitly selected ICE visuals until the ICE/climate blend
        // can be performed in one specialized optical shader.
        if (combatant.client.features.gui.hud.HudClimateSurface.materialHudScopeActive()
                && (props == null || props.bool("environmentalEffects", true))
                && !material.visual().custom()) {
            var climateVisual = combatant.client.features.gui.hud.HudClimateSurface.glassVisual(true);
            if (climateVisual.custom()) material = material.withVisual(climateVisual);
        }

        final UiLiquidGlassMaterial resolvedMaterial = material;
        String configured = props != null
                ? props.string("uiUnderlay", props.string("uiBackdropMode", "auto"))
                : "auto";
        String modeName = configured == null ? "auto" : configured.trim().toLowerCase(Locale.ROOT);
        Runnable glassDraw = () -> renderer.backdrop().withLiquidGlassMaterial(resolvedMaterial, draw);
        float blurScale = props == null ? 0f : props.number("glassBlurScale", 0f);
        if (blurScale > 0) {
            Runnable sourceDraw = glassDraw;
            glassDraw = () -> renderer.backdrop().withLiquidGlassBlurProfile(
                    UiBlurQuality.LIQUID_GLASS, blurScale, sourceDraw);
        }
        if (props != null && props.bool("glassStacked", false)) {
            // Ordered CURRENT_TARGET snapshot: lower UI/glass layers are refracted, no feedback.
            Runnable sourceDraw = glassDraw;
            glassDraw = () -> renderer.backdrop().withLiquidGlassSceneSource(
                    UiBackdropRequest.SceneSource.STACKED_LENSES, sourceDraw);
        }
        if (modeName.isEmpty() || "auto".equals(modeName)) {
            glassDraw.run();
            return;
        }

        UiBackdropRequest.UiUnderlayMode mode = switch (modeName) {
            case "blur", "cheap-blur", "cheap_blur" -> UiBackdropRequest.UiUnderlayMode.BLUR;
            case "pass", "pass-through", "pass_through", "sharp" ->
                    UiBackdropRequest.UiUnderlayMode.PASS_THROUGH;
            default -> UiBackdropRequest.UiUnderlayMode.NONE;
        };
        String qualityName = props != null ? props.string("uiUnderlayBlurQuality", "low") : "low";
        UiBlurQuality quality = switch (qualityName.trim().toLowerCase(Locale.ROOT)) {
            case "medium" -> UiBlurQuality.MEDIUM;
            case "high" -> UiBlurQuality.HIGH;
            case "ultra" -> UiBlurQuality.ULTRA;
            default -> UiBlurQuality.LOW;
        };
        float offset = props != null ? props.number("uiUnderlayBlurOffset", 0.85f) : 0.85f;
        float mix = props != null ? props.number("uiUnderlayMix", 1.0f) : 1.0f;
        Runnable finalDraw = glassDraw;
        renderer.backdrop().withLiquidGlassUiUnderlay(mode, quality, offset, mix, finalDraw);
    }

    private static int materialColor(Object value, int fallback) {
        if (value instanceof Number number) return number.intValue();
        if (value instanceof String text) return UiColor.parse(text, fallback);
        return fallback;
    }
}
