/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.network;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class FakeLagQueuePolicyTest {
    @Test
    void tickEndIsOnlyDelayedTogetherWithQueuedMovement() {
        assertFalse(FakeLagController.shouldDelayTickEnd(false, false));
        assertTrue(FakeLagController.shouldDelayTickEnd(false, true));
        assertTrue(FakeLagController.shouldDelayTickEnd(true, false));
        assertTrue(FakeLagController.shouldDelayTickEnd(true, true));
    }

    @Test
    void recoilWindowOnlyExtends() {
        assertEquals(1250L, FakeLagController.extendRecoil(0L, 1000L, 250));
        assertEquals(2000L, FakeLagController.extendRecoil(2000L, 1000L, 250),
                "A second safety packet must not shorten an active recoil window");
        assertEquals(1000L, FakeLagController.extendRecoil(0L, 1000L, -50));
        assertEquals(1500L, FakeLagController.extendRecoil(1200L, 1400L, 100));
    }
}
