/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive.impl;

import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiDrawOperation;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.material.UiCellularStructureSpec;
import combatant.client.render.engine.ui.material.UiMaterialClimateSpec;
import combatant.client.render.engine.ui.material.UiMaterialSpec;
import combatant.client.render.engine.ui.material.UiPaint;

public final class UiMaterialOperations {
    private UiMaterialOperations() {}

    public record MaterialPrimitive(UiShape geometry, UiPaint paint, UiMaterialSpec.Content material) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.material().materialPrimitive(geometry, paint, material);
        }
    }

    public record CellularPrimitive(UiShape geometry, UiPaint tint, UiCellularStructureSpec structure) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.material().cellularPrimitive(geometry, tint, structure);
        }
    }

    public record ClimatePrimitive(UiShape geometry, UiPaint paint, UiMaterialClimateSpec climate) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.material().climatePrimitive(geometry, paint, climate);
        }
    }
}
