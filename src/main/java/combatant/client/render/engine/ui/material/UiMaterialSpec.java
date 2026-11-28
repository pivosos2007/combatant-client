/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.material;

public sealed interface UiMaterialSpec permits UiSurfaceMaterialSpec, UiLiquidGlassMaterial, UiHoneycombMaterialSpec, UiIceMaterialSpec {
    Family family();

    default boolean samplesBackdrop() {
        return family() == Family.GLASS;
    }

    enum Family { SOLID, GLASS, HONEYCOMB }
}
