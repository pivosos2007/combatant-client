/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player.inventory;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class FireworkUseControllerTest {

    @Test
    void awaitingSpawnTicksScalesWithLatencyAndStaysBounded() {
        assertEquals(5, FireworkUseController.awaitingSpawnTicks(-1));
        assertEquals(5, FireworkUseController.awaitingSpawnTicks(0));
        assertEquals(7, FireworkUseController.awaitingSpawnTicks(50));
        assertEquals(9, FireworkUseController.awaitingSpawnTicks(100));
        assertEquals(13, FireworkUseController.awaitingSpawnTicks(200));
        assertEquals(30, FireworkUseController.awaitingSpawnTicks(2000));
        for (int ping = 0; ping <= 1500; ping += 25) {
            int wait = FireworkUseController.awaitingSpawnTicks(ping);
            assertTrue(wait >= 5 && wait <= 30, "wait=" + wait + " for ping=" + ping);
        }
    }
}
