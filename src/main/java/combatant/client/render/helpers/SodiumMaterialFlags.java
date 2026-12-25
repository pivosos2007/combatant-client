/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.helpers;

public enum SodiumMaterialFlags {
    ;
    public static final int SURFACE_FLAG_SOFT_FADE = 1 << 0;
    public static final int WIND_KIND_SHIFT = 1;
    public static final int WIND_WEIGHT_SHIFT = 3;
    public static final int WIND_GRASS = 1;
    public static final int WIND_LEAF = 2;
    public static final int WIND_VINE = 3;

    public static int wind(int kind, float weight) {
        return (kind << WIND_KIND_SHIFT) | (Math.round(Math.clamp(weight, 0f, 1f) * 255f) << WIND_WEIGHT_SHIFT);
    }
}
