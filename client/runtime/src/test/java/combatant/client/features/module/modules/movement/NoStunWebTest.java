/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class NoStunWebTest {

    @Test
    void normalAndGrimModesNeverBlockWebJump() {
        assertFalse(NoStun.shouldBlockWebJump(true, NoStun.Mode.NORMAL, true, true, true));
        assertFalse(NoStun.shouldBlockWebJump(true, NoStun.Mode.GRIM, true, true, true));
    }

    @Test
    void vulcan297BlocksWebJumpOnlyWhenEnabledAndInsideWeb() {
        assertTrue(NoStun.shouldBlockWebJump(true, NoStun.Mode.VULCAN_297, true, true, true));
        assertFalse(NoStun.shouldBlockWebJump(false, NoStun.Mode.VULCAN_297, true, true, true));
        assertFalse(NoStun.shouldBlockWebJump(true, NoStun.Mode.VULCAN_297, false, true, true));
        assertFalse(NoStun.shouldBlockWebJump(true, NoStun.Mode.VULCAN_297, true, false, true));
        assertFalse(NoStun.shouldBlockWebJump(true, NoStun.Mode.VULCAN_297, true, true, false));
    }
}
