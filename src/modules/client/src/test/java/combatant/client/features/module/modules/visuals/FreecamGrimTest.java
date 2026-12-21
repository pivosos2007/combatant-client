/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import net.minecraft.world.entity.player.Input;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;

final class FreecamGrimTest {
    @Test
    void sanitizeCameraInputClearsSprintAndMovementToAvoidGrimBadPacketsF() {
        Input sanitized = Freecam.sanitizeCameraInput();
        assertFalse(sanitized.forward());
        assertFalse(sanitized.backward());
        assertFalse(sanitized.left());
        assertFalse(sanitized.right());
        assertFalse(sanitized.jump());
        assertFalse(sanitized.shift());
        assertFalse(sanitized.sprint());
    }
}
