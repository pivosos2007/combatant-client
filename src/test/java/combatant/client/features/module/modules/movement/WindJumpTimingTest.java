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

final class WindJumpTimingTest {
    @Test
    void pendingUseExecutesInTheSameTickOrWithinItsExpiryWindow() {
        assertTrue(WindJump.canExecutePendingUse(100, 102, 0, false));
        assertTrue(WindJump.canExecutePendingUse(102, 102, 100, false), "expiry boundary still executes");
    }

    @Test
    void expiredCooldownOrEarlyTickClearsThePendingUse() {
        assertFalse(WindJump.canExecutePendingUse(103, 102, 0, false), "stale request must not leak into a later tick");
        assertFalse(WindJump.canExecutePendingUse(100, 102, 101, false), "use cooldown must finish first");
        assertFalse(WindJump.canExecutePendingUse(100, 102, 0, true), "item cooldown must block execution");
    }
}