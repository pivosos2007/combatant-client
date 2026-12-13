/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.material;

import java.util.List;

import combatant.client.render.engine.ui.material.UiMaterialRegistry.Parameter;
import combatant.client.render.engine.ui.material.UiMaterialRegistry.Values;
import static combatant.client.render.engine.ui.material.UiMaterialRegistry.Unit.*;

/** Native schemas for the existing immutable value types. GPU packing remains in their lowerers. */
final class UiMaterialSchemas {
    private UiMaterialSchemas() {}

    static final List<Parameter<UiSurfaceMaterialSpec, ?>> SURFACE = List.of(
            Parameter.value("mode", UiSurfaceMaterialSpec.Mode.class, VALUE, UiSurfaceMaterialSpec::mode),
            Parameter.writableFloating("detailScale", SCALAR, 0.01f, 64f, UiSurfaceMaterialSpec::detailScale),
            Parameter.writableFloating("roughness", FRACTION, 0f, 1f, UiSurfaceMaterialSpec::roughness),
            Parameter.writableFloating("bevelStrength", FRACTION, 0f, 1f, UiSurfaceMaterialSpec::bevelStrength),
            Parameter.writableFloating("response", FRACTION, 0f, 1f, UiSurfaceMaterialSpec::response),
            Parameter.writableValue("accentArgb", Integer.class, ARGB, UiSurfaceMaterialSpec::accentArgb),
            Parameter.value("ice", UiIceMaterialSpec.class, VALUE, UiSurfaceMaterialSpec::ice),
            Parameter.writableValue("lighting", UiMaterialLightingSpec.class, VALUE, UiSurfaceMaterialSpec::lighting),
            Parameter.writableValue("microtextureEnabled", Boolean.class, VALUE, UiSurfaceMaterialSpec::microtextureEnabled),
            Parameter.writableValue("texture", UiMaterialTextureSpec.class, VALUE, UiSurfaceMaterialSpec::texture));

    static final List<Parameter<UiHoneycombMaterialSpec, ?>> HONEYCOMB = List.of(
            Parameter.writableFloating("cellRadiusPx", LOGICAL_PX, 2f, 1024f, UiHoneycombMaterialSpec::cellRadiusPx),
            Parameter.writableFloating("lineWidthPx", LOGICAL_PX, 0.05f, 12f, UiHoneycombMaterialSpec::lineWidthPx),
            Parameter.writableFloating("lineOpacity", FRACTION, 0f, 1f, UiHoneycombMaterialSpec::lineOpacity),
            Parameter.writableFloating("emission", SCALAR, 0f, 2f, UiHoneycombMaterialSpec::emission),
            Parameter.writableFloating("glow", SCALAR, 0f, 2f, UiHoneycombMaterialSpec::glow),
            Parameter.writableFloating("motionSpeed", SCALAR, 0f, 6f, UiHoneycombMaterialSpec::motionSpeed),
            Parameter.writableFloating("subsurface", SCALAR, 0f, 1.5f, UiHoneycombMaterialSpec::subsurface),
            Parameter.writableFloating("gloss", SCALAR, 0f, 1.5f, UiHoneycombMaterialSpec::gloss));

    static final List<Parameter<UiGlassOpticsSpec, ?>> OPTICS = List.of(
            Parameter.value("mode", UiGlassOpticsSpec.Mode.class, VALUE, UiGlassOpticsSpec::mode),
            Parameter.writableFloating("refraction", SCALAR, -0.08f, 0.08f, UiGlassOpticsSpec::refraction),
            Parameter.writableFloating("bevelWidth", FRACTION, 0.001f, 1f, UiGlassOpticsSpec::bevelWidth),
            Parameter.writableFloating("bevelDepth", SCALAR, -0.15f, 0.15f, UiGlassOpticsSpec::bevelDepth),
            Parameter.writableFloating("interactionStrength", SCALAR, 0f, 5f, UiGlassOpticsSpec::interactionStrength),
            Parameter.writableFloating("interactionRadius", SCALAR, 0f, 2f, UiGlassOpticsSpec::interactionRadius),
            Parameter.writableFloating("interactionViscosity", FRACTION, 0f, 1f, UiGlassOpticsSpec::interactionViscosity),
            Parameter.writableFloating("cleanReveal", FRACTION, 0f, 1f, UiGlassOpticsSpec::cleanReveal),
            Parameter.writableFloating("chromaticAberration", FRACTION, 0f, 0.95f, UiGlassOpticsSpec::chromaticAberration),
            Parameter.writableFloating("magnification", SCALAR, 0.65f, 1.8f, UiGlassOpticsSpec::magnification),
            Parameter.writableValue("shapeDeformation", Boolean.class, VALUE, UiGlassOpticsSpec::shapeDeformation),
            Parameter.writableFloating("tiltXDegrees", DEGREES, -16f, 15.75f, UiGlassOpticsSpec::tiltXDegrees),
            Parameter.writableFloating("tiltYDegrees", DEGREES, -16f, 15.75f, UiGlassOpticsSpec::tiltYDegrees),
            Parameter.writableValue("specular", Boolean.class, VALUE, UiGlassOpticsSpec::specular),
            Parameter.writableValue("chromaticMotion", UiGlassOpticsSpec.ChromaticMotion.class, VALUE, UiGlassOpticsSpec::chromaticMotion),
            Parameter.writableFloating("opticalThickness", SCALAR, 0f, 2.5f, UiGlassOpticsSpec::opticalThickness),
            Parameter.writableFloating("refractiveIndex", SCALAR, 1f, 2f, UiGlassOpticsSpec::refractiveIndex),
            Parameter.writableFloating("surfaceRoughness", FRACTION, 0f, 1f, UiGlassOpticsSpec::surfaceRoughness),
            Parameter.writableFloating("frost", FRACTION, 0f, 1f, UiGlassOpticsSpec::frost),
            Parameter.writableFloating("filmThicknessNm", NANOMETRES, 0f, 1200f, UiGlassOpticsSpec::filmThicknessNm),
            Parameter.writableFloating("filmStrength", FRACTION, 0f, 1f, UiGlassOpticsSpec::filmStrength),
            Parameter.writableFloating("reactiveCoating", FRACTION, 0f, 1f, UiGlassOpticsSpec::reactiveCoating),
            Parameter.writableFloating("themeBlend", FRACTION, 0f, 1f, UiGlassOpticsSpec::themeBlend));

    static UiSurfaceMaterialSpec surface(UiSurfaceMaterialSpec base, Values v) {
        float scale = v.floating("detailScale");
        float roughness = v.floating("roughness");
        float bevel = v.floating("bevelStrength");
        var lighting = v.get("lighting", UiMaterialLightingSpec.class);
        boolean microtexture = v.get("microtextureEnabled", Boolean.class);
        var texture = v.get("texture", UiMaterialTextureSpec.class);
        if (!base.mode().supportsPhysicalTexture() && (lighting.enabled() || microtexture))
            throw new IllegalArgumentException("Material preset does not admit scene lighting or microtexture: " + base.mode());
        UiIceMaterialSpec ice = base.ice();
        if (base.mode() == UiSurfaceMaterialSpec.Mode.ICE) {
            if (scale < 0.5f || scale > 6f || !microtexture)
                throw new IllegalArgumentException("ICE requires detailScale in [0.5, 6] and enabled microtexture");
            // Keep the nested optical model and surface fields coherent, including texture detail.
            ice = new UiIceMaterialSpec(ice.seed(), scale, roughness, bevel,
                    ice.blueAbsorption(), ice.displacementPx(), ice.facetContrast(), ice.clarity(), texture);
        }
        return new UiSurfaceMaterialSpec(base.mode(), scale, roughness, bevel, v.floating("response"),
                v.get("accentArgb", Integer.class), ice, lighting, microtexture, texture);
    }

    static UiHoneycombMaterialSpec honeycomb(UiHoneycombMaterialSpec base, Values v) {
        return new UiHoneycombMaterialSpec(v.floating("cellRadiusPx"), v.floating("lineWidthPx"),
                v.floating("lineOpacity"), v.floating("emission"), v.floating("glow"),
                v.floating("motionSpeed"), v.floating("subsurface"), v.floating("gloss"));
    }

    static UiGlassOpticsSpec optics(UiGlassOpticsSpec base, Values v) {
        return new UiGlassOpticsSpec(base.mode(), v.floating("refraction"), v.floating("bevelWidth"),
                v.floating("bevelDepth"), v.floating("interactionStrength"), v.floating("interactionRadius"),
                v.floating("interactionViscosity"), v.floating("cleanReveal"), v.floating("chromaticAberration"),
                v.floating("magnification"), v.get("shapeDeformation", Boolean.class),
                v.floating("tiltXDegrees"), v.floating("tiltYDegrees"), v.get("specular", Boolean.class),
                v.get("chromaticMotion", UiGlassOpticsSpec.ChromaticMotion.class), v.floating("opticalThickness"),
                v.floating("refractiveIndex"), v.floating("surfaceRoughness"), v.floating("frost"),
                v.floating("filmThicknessNm"), v.floating("filmStrength"), v.floating("reactiveCoating"),
                v.floating("themeBlend"));
    }
}
