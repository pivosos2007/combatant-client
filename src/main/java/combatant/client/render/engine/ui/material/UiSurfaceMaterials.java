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

/** Code-owned solid presets. Definitions and aliases cannot be replaced at runtime. */
public final class UiSurfaceMaterials {
    private static final List<Parameter<UiSurfaceMaterialSpec, ?>> PARAMETERS = List.of(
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

    public static final UiMaterialContract.Definition<UiSurfaceMaterialSpec> ICE =
            define("ice", UiSurfaceMaterialSpec.ICE);
    public static final UiMaterialContract.Definition<UiSurfaceMaterialSpec> GRAPHITE =
            define("graphite", UiSurfaceMaterialSpec.GRAPHITE);
    public static final UiMaterialContract.Definition<UiSurfaceMaterialSpec> CERAMIC =
            define("ceramic", UiSurfaceMaterialSpec.CERAMIC);
    public static final UiMaterialContract.Definition<UiSurfaceMaterialSpec> BRUSHED_METAL =
            define("brushed-metal", UiSurfaceMaterialSpec.BRUSHED_METAL);
    public static final UiMaterialContract.Definition<UiSurfaceMaterialSpec> SATIN_TITANIUM =
            define("satin-titanium", UiSurfaceMaterialSpec.SATIN_TITANIUM);
    public static final UiMaterialContract.Definition<UiSurfaceMaterialSpec> SOFT_TOUCH =
            define("soft-touch", UiSurfaceMaterialSpec.SOFT_TOUCH);
    public static final UiMaterialContract.Definition<UiSurfaceMaterialSpec> PHOSPHOR_LED =
            define("phosphor-led", UiSurfaceMaterialSpec.PHOSPHOR_LED);

    private UiSurfaceMaterials() {}

    public static UiMaterialContract.Definition<UiSurfaceMaterialSpec> find(String name) {
        return switch (UiMaterialNames.local("solid", name)) {
            case "ice", "light-ice" -> ICE;
            case "graphite" -> GRAPHITE;
            case "ceramic" -> CERAMIC;
            case "brushed-metal", "brushed", "brushedmetal" -> BRUSHED_METAL;
            case "satin-titanium", "satin", "titanium", "satin-metal" -> SATIN_TITANIUM;
            case "soft-touch", "softtouch", "polymer" -> SOFT_TOUCH;
            case "phosphor-led", "led", "dot-matrix", "dotmatrix" -> PHOSPHOR_LED;
            default -> null;
        };
    }

    public static UiSurfaceMaterialSpec preset(String name) {
        var definition = find(name);
        return definition == null ? null : definition.defaults();
    }

    private static UiMaterialContract.Definition<UiSurfaceMaterialSpec> define(String name, UiSurfaceMaterialSpec value) {
        return new UiMaterialContract.Definition<>(new UiMaterialContract.Key<>(UiMaterialNames.id("solid", name),
                UiSurfaceMaterialSpec.class), value, PARAMETERS,
                material -> new UiMaterialContract.Inputs(
                        material.samplesBackdrop() ? material.lighting().source() : UiMaterialLightingSpec.Source.NONE,
                        false, material.usesMaterialTexture()), UiSurfaceMaterials::create);
    }

    private static UiSurfaceMaterialSpec create(UiSurfaceMaterialSpec base, Values v) {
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
}
