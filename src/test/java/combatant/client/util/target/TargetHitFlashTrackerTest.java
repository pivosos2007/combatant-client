/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.target;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TargetHitFlashTrackerTest {
    @Test
    void recordsAndClearsHitsIndependentlyPerEntityId() {
        int first = 910_001;
        int second = 910_002;
        try {
            TargetHitFlashTracker.clearHit(first);
            TargetHitFlashTracker.clearHit(second);
            assertNull(TargetHitFlashTracker.hitAt(first));

            long before = System.currentTimeMillis();
            TargetHitFlashTracker.notifyHit(first);
            long after = System.currentTimeMillis();
            Long firstHit = TargetHitFlashTracker.hitAt(first);
            assertNotNull(firstHit);
            assertTrue(firstHit >= before && firstHit <= after);

            TargetHitFlashTracker.notifyHit(second);
            assertNotNull(TargetHitFlashTracker.hitAt(second));
            TargetHitFlashTracker.clearHit(first);
            assertNull(TargetHitFlashTracker.hitAt(first));
            assertNotNull(TargetHitFlashTracker.hitAt(second));
            TargetHitFlashTracker.notifyHit((net.minecraft.world.entity.Entity) null);
        } finally {
            TargetHitFlashTracker.clearHit(first);
            TargetHitFlashTracker.clearHit(second);
        }
    }
}
