/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.mainmenu;

import combatant.client.render.engine.ui.geometry.impl.UiPrimitive;

record MainMenuNavigationGeometry(UiPrimitive body, UiPrimitive iconPlate, float centerX, float centerY) {
    static MainMenuNavigationGeometry of(MainMenuShowroomLayout layout, int index) {
        float x = layout.navX(), y = layout.rowY(index);
        float h = layout.rowHeight(), u = layout.unit();
        float cx = x + 27f * u, cy = y + h * .5f;
        float radius = Math.min(18f * u, h * .38f);
        float iconWidth = (float) Math.sqrt(3) * radius;
        UiPrimitive body = UiPrimitive.builder(x, y, layout.navWidth(), h)
                .preset(UiPrimitive.Preset.DIRECTIONAL_RIGHT)
                .cut(11f * u).rounding(2f * u).build();
        UiPrimitive iconPlate = UiPrimitive.builder(cx - iconWidth * .5f, cy - radius, iconWidth, radius * 2f)
                .customConvex(.5, 0, 1, .25, 1, .75, .5, 1, 0, .75, 0, .25)
                .rounding(1.5f * u).build();
        return new MainMenuNavigationGeometry(body, iconPlate, cx, cy);
    }
}
