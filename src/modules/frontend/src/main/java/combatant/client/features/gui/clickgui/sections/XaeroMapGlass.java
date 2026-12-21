/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.clickgui.sections;

import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.ui.material.UiLiquidGlassMaterial;

final class XaeroMapGlass {
    private static final float KAWASE_OFFSET_PX = 0.68f;

    private XaeroMapGlass() {}

    static void withMaterial(UiDrawContext renderer, UiLiquidGlassMaterial material, Runnable draw) {
        renderer.backdrop().withLiquidGlassBlurProfile(UiBlurQuality.LIQUID_GLASS,
                KAWASE_OFFSET_PX, () -> renderer.backdrop().withLiquidGlassMaterial(material, draw));
    }
}
