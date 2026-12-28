/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class KillEffectDetectionTest {
    @Test
    void detectionIsOnlySkippedWhenNoEnabledEffectConsumesKills() {
        assertFalse(KillEffect.Detection.needed("None", false, false));
        assertFalse(KillEffect.Detection.needed(null, false, false));

        assertTrue(KillEffect.Detection.needed("None", true, false));
        assertTrue(KillEffect.Detection.needed("None", false, true));
        assertTrue(KillEffect.Detection.needed("Orthodox", false, false));
        assertTrue(KillEffect.Detection.needed("Scan", false, false));
        assertTrue(KillEffect.Detection.needed("Dissolve", false, false));
    }

    @Test
    void expiryMatchesTheDamageCreditWindow() {
        long ttl = 30_000L;
        assertFalse(KillEffect.Detection.expired(1_000L, 1_000L, ttl));
        assertFalse(KillEffect.Detection.expired(31_000L, 1_000L, ttl));
        assertTrue(KillEffect.Detection.expired(31_001L, 1_000L, ttl));
        // A clock that moves backwards must not expire a live credit.
        assertFalse(KillEffect.Detection.expired(500L, 1_000L, ttl));
    }
}
