/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.workspace;

import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.misc.ClickGui;
import combatant.client.render.engine.ui.material.UiGlassOpticsSpec;

import java.util.LinkedHashMap;
import java.util.Map;

final class ModuleGlass {
    private static final UiGlassOpticsSpec BASE = UiGlassOpticsSpec.LIQUID
            .withRefraction(0.012f).withBevel(0.085f, 0.042f).withChromaticAberration(0f)
            .withMagnification(1.008f).withInteractionStrength(0f).withShapeDeformation(false);

    public static boolean weather() {
        var module = Modules.get(ClickGui.class);
        return module != null && module.environmentalEffectsEnabled();
    }

    public static Map<String, Object> glass() {
        var module = Modules.get(ClickGui.class);
        var optics = module == null || !module.hasCustomGlassOptics() ? BASE : module.glassOptics(BASE);
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("liquidGlass", true);
        props.put("blurAlpha", 1f);
        props.put("glassPreset", "hud-large");
        props.put("glassOptics", "liquid");
        props.put("glassTint", "#FFB4DBF3");
        props.put("glassTintStrength", 0.16f);
        props.put("glassBlurScale", 1.65f);
        props.put("glassDeformShape", optics.shapeDeformation());
        props.put("glassInteraction", optics.interactionStrength() > 0);
        props.put("glassSpecular", optics.specular());
        props.put("glassRefraction", optics.refraction());
        props.put("glassBevelWidth", optics.bevelWidth());
        props.put("glassBevelDepth", optics.bevelDepth());
        props.put("glassInteractionStrength", optics.interactionStrength());
        props.put("glassInteractionRadius", optics.interactionRadius());
        props.put("glassInteractionViscosity", optics.interactionViscosity());
        props.put("glassCleanReveal", optics.cleanReveal());
        props.put("glassAberration", optics.chromaticAberration());
        props.put("glassMagnification", optics.magnification());
        props.put("glassOpticalThickness", optics.opticalThickness());
        props.put("glassIOR", optics.refractiveIndex());
        props.put("glassRoughness", optics.surfaceRoughness());
        props.put("glassFrost", optics.frost());
        props.put("glassFilmThicknessNm", optics.filmThicknessNm());
        props.put("glassFilmStrength", optics.filmStrength());
        props.put("glassCoatingResponse", optics.reactiveCoating());
        props.put("glassThemeBlend", optics.themeBlend());
        return props;
    }
}
