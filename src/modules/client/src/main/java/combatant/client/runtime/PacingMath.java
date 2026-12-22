/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime;

import net.minecraft.util.Mth;

public final class PacingMath {
    private PacingMath() {}

    public static int immediatePacingTarget(int refreshRate) {
        int base = refreshRate > 0 ? refreshRate : 120;
        return Math.clamp(base * 2, 120, 360);
    }
}
