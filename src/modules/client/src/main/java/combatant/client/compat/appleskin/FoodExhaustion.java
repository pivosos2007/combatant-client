/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.appleskin;

import net.minecraft.world.entity.player.Player;

public final class FoodExhaustion {
    private FoodExhaustion() { }

    public static float get(Player player) {
        return ((FoodExhaustionAccess) player.getFoodData()).combatant$getExhaustion();
    }

    public static void set(Player player, float exhaustion) {
        ((FoodExhaustionAccess) player.getFoodData()).combatant$setExhaustion(exhaustion);
    }
}
