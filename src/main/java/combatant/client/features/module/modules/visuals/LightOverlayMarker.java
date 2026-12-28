/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import net.minecraft.world.phys.AABB;

record LightOverlayMarker(AABB bounds, AABB dash, AABB cross, int color) {
    static LightOverlayMarker at(int x, int y, int z, int light, int threshold) {
        if (light > threshold) return null;
        double bottom = y + 0.012;
        double top = y + 0.018;
        AABB dash = new AABB(x + 0.25, bottom, z + 0.45, x + 0.75, top, z + 0.55);
        if (light > 0) return new LightOverlayMarker(dash, dash, null, 0xFFFFBD45);
        AABB cross = new AABB(x + 0.45, bottom, z + 0.25, x + 0.55, top, z + 0.75);
        return new LightOverlayMarker(dash.minmax(cross), dash, cross, 0xFFFF4949);
    }
}
