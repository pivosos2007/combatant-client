/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.material;

import java.util.List;

import combatant.client.render.engine.ui.material.UiMaterialRegistry.Parameter;
import static combatant.client.render.engine.ui.material.UiMaterialRegistry.Unit.*;

/** Native schemas for the existing immutable value types. GPU packing remains in their lowerers. */
final class UiMaterialSchemas {
    private UiMaterialSchemas() {}

    static final List<Parameter<UiSurfaceMaterialSpec, ?>> SURFACE = List.of(
            Parameter.value("mode", UiSurfaceMaterialSpec.Mode.class, VALUE, UiSurfaceMaterialSpec::mode),
            Parameter.floating("detailScale", SCALAR, 0.01f, 64f, UiSurfaceMaterialSpec::detailScale),
            Parameter.floating("roughness", FRACTION, 0f, 1f, UiSurfaceMaterialSpec::roughness),
            Parameter.floating("bevelStrength", FRACTION, 0f, 1f, UiSurfaceMaterialSpec::bevelStrength),
            Parameter.floating("response", FRACTION, 0f, 1f, UiSurfaceMaterialSpec::response),
            Parameter.value("accentArgb", Integer.class, ARGB, UiSurfaceMaterialSpec::accentArgb),
            Parameter.value("ice", UiIceMaterialSpec.class, VALUE, UiSurfaceMaterialSpec::ice),
            Parameter.value("lighting", UiMaterialLightingSpec.class, VALUE, UiSurfaceMaterialSpec::lighting),
            Parameter.value("microtextureEnabled", Boolean.class, VALUE, UiSurfaceMaterialSpec::microtextureEnabled),
            Parameter.value("texture", UiMaterialTextureSpec.class, VALUE, UiSurfaceMaterialSpec::texture));

    static final List<Parameter<UiHoneycombMaterialSpec, ?>> HONEYCOMB = List.of(
            Parameter.floating("cellRadiusPx", LOGICAL_PX, 2f, 1024f, UiHoneycombMaterialSpec::cellRadiusPx),
            Parameter.floating("lineWidthPx", LOGICAL_PX, 0.05f, 12f, UiHoneycombMaterialSpec::lineWidthPx),
            Parameter.floating("lineOpacity", FRACTION, 0f, 1f, UiHoneycombMaterialSpec::lineOpacity),
            Parameter.floating("emission", SCALAR, 0f, 2f, UiHoneycombMaterialSpec::emission),
            Parameter.floating("glow", SCALAR, 0f, 2f, UiHoneycombMaterialSpec::glow),
            Parameter.floating("motionSpeed", SCALAR, 0f, 6f, UiHoneycombMaterialSpec::motionSpeed),
            Parameter.floating("subsurface", SCALAR, 0f, 1.5f, UiHoneycombMaterialSpec::subsurface),
            Parameter.floating("gloss", SCALAR, 0f, 1.5f, UiHoneycombMaterialSpec::gloss));

    static final List<Parameter<UiGlassOpticsSpec, ?>> OPTICS = List.of(
            Parameter.value("mode", UiGlassOpticsSpec.Mode.class, VALUE, UiGlassOpticsSpec::mode),
            Parameter.floating("refraction", SCALAR, -0.08f, 0.08f, UiGlassOpticsSpec::refraction),
            Parameter.floating("bevelWidth", FRACTION, 0.001f, 1f, UiGlassOpticsSpec::bevelWidth),
            Parameter.floating("bevelDepth", SCALAR, -0.15f, 0.15f, UiGlassOpticsSpec::bevelDepth),
            Parameter.floating("interactionStrength", SCALAR, 0f, 5f, UiGlassOpticsSpec::interactionStrength),
            Parameter.floating("interactionRadius", SCALAR, 0f, 2f, UiGlassOpticsSpec::interactionRadius),
            Parameter.floating("interactionViscosity", FRACTION, 0f, 1f, UiGlassOpticsSpec::interactionViscosity),
            Parameter.floating("cleanReveal", FRACTION, 0f, 1f, UiGlassOpticsSpec::cleanReveal),
            Parameter.floating("chromaticAberration", FRACTION, 0f, 0.95f, UiGlassOpticsSpec::chromaticAberration),
            Parameter.floating("magnification", SCALAR, 0.65f, 1.8f, UiGlassOpticsSpec::magnification),
            Parameter.value("shapeDeformation", Boolean.class, VALUE, UiGlassOpticsSpec::shapeDeformation),
            Parameter.floating("tiltXDegrees", DEGREES, -16f, 15.75f, UiGlassOpticsSpec::tiltXDegrees),
            Parameter.floating("tiltYDegrees", DEGREES, -16f, 15.75f, UiGlassOpticsSpec::tiltYDegrees),
            Parameter.value("specular", Boolean.class, VALUE, UiGlassOpticsSpec::specular),
            Parameter.value("chromaticMotion", UiGlassOpticsSpec.ChromaticMotion.class, VALUE, UiGlassOpticsSpec::chromaticMotion),
            Parameter.floating("opticalThickness", SCALAR, 0f, 2.5f, UiGlassOpticsSpec::opticalThickness),
            Parameter.floating("refractiveIndex", SCALAR, 1f, 2f, UiGlassOpticsSpec::refractiveIndex),
            Parameter.floating("surfaceRoughness", FRACTION, 0f, 1f, UiGlassOpticsSpec::surfaceRoughness),
            Parameter.floating("frost", FRACTION, 0f, 1f, UiGlassOpticsSpec::frost),
            Parameter.floating("filmThicknessNm", NANOMETRES, 0f, 1200f, UiGlassOpticsSpec::filmThicknessNm),
            Parameter.floating("filmStrength", FRACTION, 0f, 1f, UiGlassOpticsSpec::filmStrength),
            Parameter.floating("reactiveCoating", FRACTION, 0f, 1f, UiGlassOpticsSpec::reactiveCoating),
            Parameter.floating("themeBlend", FRACTION, 0f, 1f, UiGlassOpticsSpec::themeBlend));

}
