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

/** Code-owned honeycomb presets. Definitions and aliases cannot be replaced at runtime. */
public final class UiHoneycombMaterials {
    private static final List<Parameter<UiHoneycombMaterialSpec, ?>> PARAMETERS = List.of(
            Parameter.writableFloating("cellRadiusPx", LOGICAL_PX, 2f, 1024f, UiHoneycombMaterialSpec::cellRadiusPx),
            Parameter.writableFloating("lineWidthPx", LOGICAL_PX, 0.05f, 12f, UiHoneycombMaterialSpec::lineWidthPx),
            Parameter.writableFloating("lineOpacity", FRACTION, 0f, 1f, UiHoneycombMaterialSpec::lineOpacity),
            Parameter.writableFloating("emission", SCALAR, 0f, 2f, UiHoneycombMaterialSpec::emission),
            Parameter.writableFloating("glow", SCALAR, 0f, 2f, UiHoneycombMaterialSpec::glow),
            Parameter.writableFloating("motionSpeed", SCALAR, 0f, 6f, UiHoneycombMaterialSpec::motionSpeed),
            Parameter.writableFloating("subsurface", SCALAR, 0f, 1.5f, UiHoneycombMaterialSpec::subsurface),
            Parameter.writableFloating("gloss", SCALAR, 0f, 1.5f, UiHoneycombMaterialSpec::gloss));

    public static final UiMaterialContract.Definition<UiHoneycombMaterialSpec> HEX_PATH =
            define("hex-path", UiHoneycombMaterialSpec.HEX_PATH);
    public static final UiMaterialContract.Definition<UiHoneycombMaterialSpec> SUBTLE =
            define("subtle", UiHoneycombMaterialSpec.SUBTLE);
    public static final UiMaterialContract.Definition<UiHoneycombMaterialSpec> EMISSIVE =
            define("emissive", UiHoneycombMaterialSpec.EMISSIVE);

    private UiHoneycombMaterials() {}

    public static UiMaterialContract.Definition<UiHoneycombMaterialSpec> find(String name) {
        return switch (UiMaterialNames.local("honeycomb", name)) {
            case "hex-path" -> HEX_PATH;
            case "subtle", "low" -> SUBTLE;
            case "emissive", "bright" -> EMISSIVE;
            default -> null;
        };
    }

    public static UiHoneycombMaterialSpec preset(String name) {
        var definition = find(name);
        return definition == null ? UiHoneycombMaterialSpec.HEX_PATH : definition.defaults();
    }

    private static UiMaterialContract.Definition<UiHoneycombMaterialSpec> define(String name, UiHoneycombMaterialSpec value) {
        return new UiMaterialContract.Definition<>(new UiMaterialContract.Key<>(UiMaterialNames.id("honeycomb", name),
                UiHoneycombMaterialSpec.class), value, PARAMETERS,
                material -> UiMaterialContract.Inputs.NONE, UiHoneycombMaterials::create);
    }

    private static UiHoneycombMaterialSpec create(UiHoneycombMaterialSpec base, Values v) {
        return new UiHoneycombMaterialSpec(v.floating("cellRadiusPx"), v.floating("lineWidthPx"),
                v.floating("lineOpacity"), v.floating("emission"), v.floating("glow"),
                v.floating("motionSpeed"), v.floating("subsurface"), v.floating("gloss"));
    }
}
