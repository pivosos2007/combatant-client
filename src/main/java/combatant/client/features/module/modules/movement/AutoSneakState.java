/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import net.minecraft.world.entity.player.Input;

/** Pure sneak-input policy shared by AutoSneak's event and local-input paths. */
public final class AutoSneakState {
    private AutoSneakState() {
    }

    public static boolean canForceSneak(
            boolean flying,
            boolean swimming,
            boolean inWater,
            boolean passenger,
            boolean fallFlying,
            boolean sleeping
    ) {
        return !flying && !swimming && !inWater && !passenger && !fallFlying && !sleeping;
    }

    public static Input withSneak(Input input, boolean forceSneak) {
        if (input == null || !forceSneak || input.shift()) {
            return input;
        }
        return new Input(
                input.forward(),
                input.backward(),
                input.left(),
                input.right(),
                input.jump(),
                true,
                input.sprint()
        );
    }
}
