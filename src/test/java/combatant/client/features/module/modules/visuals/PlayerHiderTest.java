/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class PlayerHiderTest {
    @Test
    void includesRadiusBoundaryAndHonorsFriends() {
        assertTrue(PlayerHider.shouldCull("other", 256, 16, true, "friend"::equals));
        assertFalse(PlayerHider.shouldCull("friend", 256, 16, true, "friend"::equals));
    }

    @Test
    void skipsUnneededFriendLookups() {
        assertFalse(PlayerHider.shouldCull("other", 256.01, 16, true, p -> fail()));
        assertTrue(PlayerHider.shouldCull("friend", 0, 16, false, p -> fail()));
    }
}
