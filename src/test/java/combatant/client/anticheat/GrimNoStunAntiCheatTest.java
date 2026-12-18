/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat;

import combatant.client.features.module.modules.movement.NoStun;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class GrimNoStunAntiCheatTest {

    @Test
    void grimModeKeepsVanillaMovementPhysics() {
        assertFalse(NoStun.allowsClientMovementOverride(NoStun.Mode.GRIM));
        assertTrue(NoStun.allowsClientMovementOverride(NoStun.Mode.NORMAL));
        assertTrue(NoStun.allowsClientMovementOverride(NoStun.Mode.VULCAN_297));
    }
}
