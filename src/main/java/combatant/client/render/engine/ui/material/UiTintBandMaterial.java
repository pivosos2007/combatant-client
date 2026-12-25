/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.material;

import net.minecraft.resources.Identifier;
import java.util.List;

/** Java-owned shader definition. Resource reload may replace GLSL, not its parameter contract. */
public final class UiTintBandMaterial {
    public static final UiMaterialContract.Definition<UiShaderMaterialSpec> DEFINITION =
            UiShaderMaterialSpec.definition(UiMaterialNames.id("shader", "tint-band"),
                    Identifier.fromNamespaceAndPath("combatant", "shaders/ui/materials/custom/tint_band.glsl"), List.of(
                            new UiShaderMaterialSpec.Scalar("intensity", UiMaterialContract.Unit.FRACTION, 0f, 1f, 0.65f),
                            new UiShaderMaterialSpec.Color("tint", 0xff99bbff),
                            new UiShaderMaterialSpec.Toggle("enabled", true)));

    private UiTintBandMaterial() {}
}
