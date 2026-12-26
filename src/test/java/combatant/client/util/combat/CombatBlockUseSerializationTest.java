/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.combat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Cross-module same-tick block interaction serialization. */
class CombatBlockUseSerializationTest {
    private final Object player = new Object();
    private final Object level = new Object();

    @BeforeEach
    void setUp() {
        CombatBlockUseUtil.resetBlockInteractionSerializationForTest();
    }

    @AfterEach
    void tearDown() {
        CombatBlockUseUtil.resetBlockInteractionSerializationForTest();
    }

    @Test
    void onlyOneCombatBlockInteractionIsAdmittedPerPlayerTick() {
        assertTrue(CombatBlockUseUtil.claimBlockInteractionSlot(player, level, 7));
        assertFalse(CombatBlockUseUtil.claimBlockInteractionSlot(player, level, 7),
                "a second module must not interact in the same tick (GrimAC MultiPlace)");
        assertTrue(CombatBlockUseUtil.claimBlockInteractionSlot(player, level, 8),
                "the next client tick is a fresh interaction window");
    }

    @Test
    void newPlayerOrLevelStartsWithAFreshClaim() {
        assertTrue(CombatBlockUseUtil.claimBlockInteractionSlot(player, level, 7));
        Object otherPlayer = new Object();
        assertTrue(CombatBlockUseUtil.claimBlockInteractionSlot(otherPlayer, level, 7));
        assertFalse(CombatBlockUseUtil.claimBlockInteractionSlot(otherPlayer, level, 7));
        assertTrue(CombatBlockUseUtil.claimBlockInteractionSlot(player, level, 8));
        assertTrue(CombatBlockUseUtil.claimBlockInteractionSlot(player, new Object(), 8));
    }

    @Test
    void missingIdentityNeverClaims() {
        assertFalse(CombatBlockUseUtil.claimBlockInteractionSlot(null, level, 0));
        assertFalse(CombatBlockUseUtil.claimBlockInteractionSlot(player, null, 0));
    }
}
