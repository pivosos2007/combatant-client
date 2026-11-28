/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import combatant.client.render.engine.ui.geometry.impl.UiPrimitive;

public final class UiPolygonLowering {
    private UiPolygonLowering() {}

    public static boolean supportsAnalytic(UiPrimitive polygon) {
        return polygon != null && polygon.isConvex() && polygon.pointCount() >= 3 && polygon.pointCount() <= 8;
    }
}
