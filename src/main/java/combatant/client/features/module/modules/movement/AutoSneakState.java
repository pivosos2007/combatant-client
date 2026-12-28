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

    /** Removes sprint from an input that just received synthetic sneak; sneaking cannot sprint. */
    public static Input clearSprint(Input input) {
        if (input == null || !input.sprint()) {
            return input;
        }
        return new Input(
                input.forward(),
                input.backward(),
                input.left(),
                input.right(),
                input.jump(),
                input.shift(),
                false
        );
    }

    public static boolean addsSneak(Input beforeOverride, Input afterOverride) {
        return beforeOverride != null && afterOverride != null
                && !beforeOverride.shift() && afterOverride.shift();
    }

    /** True only when AutoSneak added shift beyond the physical keys and pre-override input. */
    public static boolean addsAutomaticSneak(
            Input physicalInput, Input beforeOverride, Input afterOverride) {
        return physicalInput != null && !physicalInput.shift()
                && addsSneak(beforeOverride, afterOverride);
    }

    /**
     * Suppresses only vanilla's voluntary sneak speed reduction for automatic PACKET sneak while
     * standing space exists. Manual Shift, INPUT mode, item use and environment-forced crouching
     * or crawling keep their vanilla movement factors.
     */
    public static boolean shouldApplySneakSlowdown(
            boolean movingSlowly,
            boolean automaticSneakOnlyShift,
            boolean crouching,
            boolean visuallyCrawling,
            boolean standingSpaceAvailable
    ) {
        if (!movingSlowly) {
            return false;
        }
        boolean onlyAutomaticCrouch = automaticSneakOnlyShift
                && crouching
                && !visuallyCrawling
                && standingSpaceAvailable;
        return !onlyAutomaticCrouch;
    }
}
