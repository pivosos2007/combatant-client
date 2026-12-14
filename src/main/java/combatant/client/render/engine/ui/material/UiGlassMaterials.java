/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.material;

import java.util.List;

import combatant.client.render.engine.ui.material.UiMaterialContract.Parameter;
import combatant.client.render.engine.ui.material.UiMaterialContract.Values;
import static combatant.client.render.engine.ui.material.UiMaterialContract.Unit.*;

/** Code-owned glass presets. Definitions and aliases cannot be replaced at runtime. */
public final class UiGlassMaterials {
    private static final List<Parameter<UiGlassOpticsSpec, ?>> PARAMETERS = List.of(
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

    private static final UiGlassOpticsSpec REACTIVE_SMOKED_SPEC = UiGlassOpticsSpec.LIQUID
            .withMode(UiGlassOpticsSpec.Mode.REACTIVE_SMOKED).withCleanReveal(0.0f)
            .withChromaticAberration(0.075f)
            .withOpticalThickness(1.28f).withSurfaceRoughness(0.34f)
            .withFrost(0.24f).withReactiveCoating(0.36f);

    private static final UiGlassOpticsSpec SOFT_LENS_SPEC = UiGlassOpticsSpec.LIQUID
            .withMode(UiGlassOpticsSpec.Mode.SOFT_LENS).withCleanReveal(0.0f)
            .withMagnification(1.055f).withChromaticAberration(0.14f)
            .withOpticalThickness(1.65f).withSurfaceRoughness(0.13f)
            .withThinFilm(460f, 0.18f).withReactiveCoating(0.22f);

    private static final UiGlassOpticsSpec ETCHED_GLASS_SPEC = UiGlassOpticsSpec.LIQUID
            .withMode(UiGlassOpticsSpec.Mode.ETCHED_GLASS).withCleanReveal(0.0f)
            .withChromaticAberration(0.018f)
            .withSurfaceRoughness(0.67f).withFrost(0.78f)
            .withOpticalThickness(0.88f);

    public static final UiMaterialContract.Definition<UiGlassOpticsSpec> LIQUID =
            define("liquid", UiGlassOpticsSpec.LIQUID);
    public static final UiMaterialContract.Definition<UiGlassOpticsSpec> REACTIVE_SMOKED =
            define("reactive-smoked", REACTIVE_SMOKED_SPEC);
    public static final UiMaterialContract.Definition<UiGlassOpticsSpec> SOFT_LENS =
            define("soft-lens", SOFT_LENS_SPEC);
    public static final UiMaterialContract.Definition<UiGlassOpticsSpec> ETCHED_GLASS =
            define("etched-glass", ETCHED_GLASS_SPEC);

    private UiGlassMaterials() {}

    public static UiMaterialContract.Definition<UiGlassOpticsSpec> find(String name) {
        return switch (UiMaterialNames.local("glass", name)) {
            case "liquid" -> LIQUID;
            case "reactive-smoked", "smoked-glass" -> REACTIVE_SMOKED;
            case "soft-lens" -> SOFT_LENS;
            case "etched-glass" -> ETCHED_GLASS;
            default -> null;
        };
    }

    public static UiGlassOpticsSpec preset(String name) {
        var definition = find(name);
        return definition == null ? UiGlassOpticsSpec.LIQUID : definition.defaults();
    }

    private static UiMaterialContract.Definition<UiGlassOpticsSpec> define(String name, UiGlassOpticsSpec value) {
        return new UiMaterialContract.Definition<>(new UiMaterialContract.Key<>(UiMaterialNames.id("glass", name),
                UiGlassOpticsSpec.class), value, PARAMETERS,
                optics -> UiMaterialContract.Inputs.BACKDROP, UiGlassMaterials::create);
    }

    private static UiGlassOpticsSpec create(UiGlassOpticsSpec base, Values v) {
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
