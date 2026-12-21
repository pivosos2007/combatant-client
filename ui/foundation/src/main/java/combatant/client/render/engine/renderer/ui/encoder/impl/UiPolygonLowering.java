/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import combatant.client.render.engine.ui.geometry.UiConvexCoverage;
import combatant.client.render.engine.ui.geometry.UiShape;
import java.util.Arrays;

public final class UiPolygonLowering {
    private UiPolygonLowering() {}

    public static boolean supportsAnalytic(UiShape shape) {
        if (!(shape instanceof UiConvexCoverage coverage) || !coverage.providesConvexCoverage()) return false;
        int count = coverage.pointCount();
        return count >= 3 && count <= 8 && (!coverage.hasRoundedCorners() || count == 4);
    }

    /** Geometry-only portion of the existing eight-vertex primitive payload. */
    static void writeVertices(UiConvexCoverage coverage, float[] destination) {
        if (!supportsAnalytic(coverage) || destination.length < 16)
            throw new IllegalArgumentException("Unsupported analytic convex coverage");
        Arrays.fill(destination, 0, 16, 0f);
        for (int i = 0; i < coverage.pointCount(); i++) {
            destination[i * 2] = coverage.localX(i);
            destination[i * 2 + 1] = coverage.localY(i);
        }
    }
}
