/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.weather;

import combatant.client.render.engine.math.FrustumCulling;
import net.minecraft.client.renderer.culling.Frustum;

/**
 * Conservative frustum rejection for vertical weather columns. Bounds cover the complete
 * block-width column; missing, reversed-height or non-finite bounds stay visible.
 * Idea adapted from MoreCulling's rain column frustum check (GPL-3.0-only).
 */
public final class WeatherColumnCulling {
    private WeatherColumnCulling() {
    }

    public static boolean shouldCull(Frustum frustum, int x, int z, double minY, double maxY) {
        if (frustum == null) return false;
        if (!Double.isFinite(minY) || !Double.isFinite(maxY)) return false;
        if (maxY < minY) {
            double swap = minY;
            minY = maxY;
            maxY = swap;
        }
        return !FrustumCulling.isVisible(frustum, x, minY, z, x + 1.0, maxY, z + 1.0);
    }

    public static boolean shouldCull(Frustum frustum, int x, int z, int cameraY, int radius) {
        if (frustum == null || radius <= 0) return false;
        return shouldCull(frustum, x, z, (double) cameraY - radius, (double) cameraY + radius);
    }
}
