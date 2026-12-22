/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.color;

import net.minecraft.world.item.DyeColor;

/** Vanilla dye diffuse RGB values; DyeColor no longer carries its texture tint in 26.4.1. */
public final class DyeColorRgb {
    private DyeColorRgb() {}

    public static int rgb(DyeColor color) {
        if (color == null) return 0xFFFFFF;
        return switch (color) {
            case WHITE -> 0xFFFFFF;
            case ORANGE -> 0xF9801D;
            case MAGENTA -> 0xC74EBD;
            case LIGHT_BLUE -> 0x3AB3DA;
            case YELLOW -> 0xFED83D;
            case LIME -> 0x80C71F;
            case PINK -> 0xF38BAA;
            case GRAY -> 0x474F52;
            case LIGHT_GRAY -> 0x9D9D97;
            case CYAN -> 0x169C9C;
            case PURPLE -> 0x8932B8;
            case BLUE -> 0x3C44AA;
            case BROWN -> 0x835432;
            case GREEN -> 0x5E7C16;
            case RED -> 0xB02E26;
            case BLACK -> 0x1D1D21;
        };
    }
}
