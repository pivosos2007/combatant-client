/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess.impl;

/** Depth-validity policy mirrored by temporal/taa_resolve*.comp. */
public final class TaaHistoryPolicy {
    public static final float BACKGROUND_DEPTH_TOLERANCE = 1.0e-6f;
    public static final float MIN_FOREGROUND_DEPTH_TOLERANCE = 1.0e-6f;
    public static final float FOREGROUND_DEPTH_TOLERANCE_SCALE = 0.008f;

    private TaaHistoryPolicy() {}

    public static float expectedHistoryDepth(boolean background, float projectedOldNdc,
                                             float backgroundDepth, float depthNdcScale,
                                             float depthNdcBias) {
        return background ? backgroundDepth
                : (projectedOldNdc - depthNdcBias) / depthNdcScale;
    }

    public static float depthTolerance(boolean background, float expectedHistoryDepth,
                                       float backgroundDepth) {
        if (background) return BACKGROUND_DEPTH_TOLERANCE;
        float distanceFromClear = Math.abs(expectedHistoryDepth - backgroundDepth);
        return Math.max(MIN_FOREGROUND_DEPTH_TOLERANCE,
                FOREGROUND_DEPTH_TOLERANCE_SCALE * distanceFromClear);
    }

    public static boolean validDepthHistory(boolean background, float historyDepth,
                                            float expectedHistoryDepth, float backgroundDepth) {
        return Math.abs(historyDepth - expectedHistoryDepth)
                <= depthTolerance(background, expectedHistoryDepth, backgroundDepth);
    }
}
