/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive.impl;

import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiDrawOperation;
import combatant.client.render.engine.ui.geometry.impl.UiPrimitive;
import combatant.client.render.engine.ui.material.UiCellularStructureSpec;
import combatant.client.render.engine.ui.material.UiHoneycombMaterialSpec;
import combatant.client.render.engine.ui.material.UiIceMaterialSpec;
import combatant.client.render.engine.ui.material.UiMaterialClimateSpec;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiSurfaceMaterialSpec;

public final class UiMaterialOperations {
    private UiMaterialOperations() {}

    public record MaterialPrimitive(UiPrimitive primitive, UiPaint paint, UiIceMaterialSpec material) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.material().materialPrimitive(primitive, paint, material);
        }
    }

    public record MaterialPrimitive2(UiPrimitive primitive, UiPaint paint, UiHoneycombMaterialSpec material) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.material().materialPrimitive(primitive, paint, material);
        }
    }

    public record MaterialPrimitive3(UiPrimitive primitive, UiPaint paint, UiSurfaceMaterialSpec material) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.material().materialPrimitive(primitive, paint, material);
        }
    }

    public record CellularPrimitive(UiPrimitive primitive, UiPaint tint, UiCellularStructureSpec structure) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.material().cellularPrimitive(primitive, tint, structure);
        }
    }

    public record ClimatePrimitive(UiPrimitive primitive, UiPaint paint, UiMaterialClimateSpec climate) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.material().climatePrimitive(primitive, paint, climate);
        }
    }
}
