/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;

import combatant.client.runtime.error.ErrorHandler;
import combatant.client.util.pvp.CooldownRegistry;
import combatant.client.util.pvp.ItemCooldownRuleProvider;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class PvpCooldownsProviderTest {
    @Test
    void moduleImplementsProviderWithDisabledDefaultRules() {
        PvpCooldowns module = new PvpCooldowns();
        try {
            assertTrue(module instanceof ItemCooldownRuleProvider);
            assertFalse(module.isItemCooldownRulesEnabled());
            assertNull(module.getCooldownRule(null));
            assertTrue(module.getTrackedCooldownItems().isEmpty());
            assertTrue(module.getLocalCooldownItems().isEmpty());

            CooldownRegistry.setProvider(module);
            assertNull(CooldownRegistry.getRule(null));
            assertTrue(CooldownRegistry.trackedItems().isEmpty());
        } finally {
            CooldownRegistry.clearProvider(module);
            module.toggleBind().detach();
            ErrorHandler.unregister(module);
        }
    }
}
