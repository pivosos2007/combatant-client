/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.ui.primitive.impl.UiMaterialOperations;
import combatant.client.render.engine.ui.geometry.impl.UiPrimitive;
import combatant.client.render.engine.ui.material.UiCellularStructureSpec;
import combatant.client.render.engine.ui.material.UiHoneycombMaterialSpec;
import combatant.client.render.engine.ui.material.UiIceMaterialSpec;
import combatant.client.render.engine.ui.material.UiMaterialClimateSpec;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiSurfaceMaterialSpec;

public final class UiMaterialComponent {
    private UiMaterialComponent() {}

    public static UiDrawOperation materialPrimitive(UiPrimitive primitive, UiPaint paint, UiIceMaterialSpec material) {
        return new UiMaterialOperations.MaterialPrimitive(primitive, paint, material);
    }

    public static UiDrawOperation materialPrimitive(UiPrimitive primitive, UiPaint paint, UiHoneycombMaterialSpec material) {
        return new UiMaterialOperations.MaterialPrimitive2(primitive, paint, material);
    }

    public static UiDrawOperation materialPrimitive(UiPrimitive primitive, UiPaint paint, UiSurfaceMaterialSpec material) {
        return new UiMaterialOperations.MaterialPrimitive3(primitive, paint, material);
    }

    public static UiDrawOperation cellularPrimitive(UiPrimitive primitive, UiPaint tint, UiCellularStructureSpec structure) {
        return new UiMaterialOperations.CellularPrimitive(primitive, tint, structure);
    }

    public static UiDrawOperation climatePrimitive(UiPrimitive primitive, UiPaint paint, UiMaterialClimateSpec climate) {
        return new UiMaterialOperations.ClimatePrimitive(primitive, paint, climate);
    }

}
