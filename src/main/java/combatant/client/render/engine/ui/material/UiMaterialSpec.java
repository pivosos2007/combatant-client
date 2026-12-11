/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.material;

public sealed interface UiMaterialSpec permits UiMaterialSpec.Content, UiLiquidGlassMaterial {
    Family family();

    default boolean samplesBackdrop() {
        return family() == Family.GLASS;
    }

    /** Material painted on geometry. Scene-lit content may also sample the backdrop. */
    sealed interface Content extends UiMaterialSpec
            permits UiSurfaceMaterialSpec, UiHoneycombMaterialSpec, UiIceMaterialSpec {}

    enum Family { SOLID, GLASS, HONEYCOMB }
}
