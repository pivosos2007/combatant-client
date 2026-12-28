/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.util.text.FastFormat;
import net.minecraft.world.phys.HitResult;

final class RangeFinderReadout {
    private double lastDistance = Double.NaN;
    private int lastDecimals;
    private String label;

    static boolean accepts(HitResult.Type type, boolean blocks, boolean entities) {
        return switch (type) {
            case BLOCK -> blocks;
            case ENTITY -> entities;
            case MISS -> false;
        };
    }

    String label(double distance, int decimals) {
        if (distance != lastDistance || decimals != lastDecimals) {
            String value = switch (decimals) {
                case 0 -> FastFormat.noDecimals(distance);
                case 2 -> FastFormat.twoDecimals(distance);
                default -> FastFormat.oneDecimal(distance);
            };
            label = value + " m";
            lastDistance = distance;
            lastDecimals = decimals;
        }
        return label;
    }
}
