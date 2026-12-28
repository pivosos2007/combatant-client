/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.pvp;

import combatant.client.config.values.ItemCooldownRulesValue;
import net.minecraft.world.item.Item;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

final class CooldownRegistryTest {
    private static final ItemCooldownRulesValue.Rule RULE = new ItemCooldownRulesValue.Rule(
            true, 30, 2, 10,
            ItemCooldownRulesValue.Scope.PVP_GRACE,
            ItemCooldownRulesValue.Trigger.CONSUME_FINISH,
            ItemCooldownRulesValue.UseBlockMode.COOLDOWN);

    private static final class StubProvider implements ItemCooldownRuleProvider {
        boolean enabled = true;
        ItemCooldownRulesValue.Rule rule = RULE;
        Set<Item> tracked = new LinkedHashSet<>();
        int ruleCalls;
        int trackedCalls;

        StubProvider() {
            tracked.add(null);
        }

        @Override
        public boolean isItemCooldownRulesEnabled() {
            return enabled;
        }

        @Override
        public ItemCooldownRulesValue.Rule getCooldownRule(Item item) {
            ruleCalls++;
            return rule;
        }

        @Override
        public Set<Item> getTrackedCooldownItems() {
            trackedCalls++;
            return tracked;
        }
    }

    @AfterEach
    void clearRegistry() {
        CooldownRegistry.setProvider(null);
    }

    @Test
    void registeredProviderSuppliesRulesAndDerivedValues() {
        StubProvider stub = new StubProvider();
        CooldownRegistry.setProvider(stub);

        assertSame(RULE, CooldownRegistry.getRule(null));
        assertEquals(1, stub.ruleCalls);
        assertEquals(30, CooldownRegistry.getCooldown(null));
        assertEquals(2, CooldownRegistry.getMaxUses(null));
        assertEquals(10, CooldownRegistry.getWindowSeconds(null));
        assertTrue(CooldownRegistry.isTracked(null));
        assertEquals(5, stub.ruleCalls);

        Set<Item> tracked = CooldownRegistry.trackedItems();
        assertEquals(1, tracked.size());
        assertTrue(tracked.contains(null));
        assertThrows(UnsupportedOperationException.class, tracked::clear);
        assertEquals(1, stub.trackedCalls);
    }

    @Test
    void disabledProviderReturnsDefaultsWithoutConsultingRules() {
        StubProvider stub = new StubProvider();
        stub.enabled = false;
        CooldownRegistry.setProvider(stub);

        assertNull(CooldownRegistry.getRule(null));
        assertEquals(0, CooldownRegistry.getCooldown(null));
        assertEquals(1, CooldownRegistry.getMaxUses(null));
        assertEquals(0, CooldownRegistry.getWindowSeconds(null));
        assertFalse(CooldownRegistry.isTracked(null));
        assertTrue(CooldownRegistry.trackedItems().isEmpty());
        assertEquals(0, stub.ruleCalls);
        assertEquals(0, stub.trackedCalls);
    }

    @Test
    void isTrackedRequiresEnabledRuleWithCooldownOrMultipleUses() {
        StubProvider stub = new StubProvider();
        CooldownRegistry.setProvider(stub);

        stub.rule = new ItemCooldownRulesValue.Rule(false, 30, 2, 10,
                ItemCooldownRulesValue.Scope.ALWAYS, ItemCooldownRulesValue.Trigger.CONSUME_FINISH,
                ItemCooldownRulesValue.UseBlockMode.NONE);
        assertFalse(CooldownRegistry.isTracked(null));
        assertEquals(30, CooldownRegistry.getCooldown(null));

        stub.rule = new ItemCooldownRulesValue.Rule(true, 0, 1, 10,
                ItemCooldownRulesValue.Scope.ALWAYS, ItemCooldownRulesValue.Trigger.CONSUME_FINISH,
                ItemCooldownRulesValue.UseBlockMode.NONE);
        assertFalse(CooldownRegistry.isTracked(null));
        assertEquals(1, CooldownRegistry.getMaxUses(null));

        stub.rule = new ItemCooldownRulesValue.Rule(true, 0, 2, 10,
                ItemCooldownRulesValue.Scope.ALWAYS, ItemCooldownRulesValue.Trigger.CONSUME_FINISH,
                ItemCooldownRulesValue.UseBlockMode.NONE);
        assertTrue(CooldownRegistry.isTracked(null));

        stub.rule = null;
        assertNull(CooldownRegistry.getRule(null));
        assertFalse(CooldownRegistry.isTracked(null));
        assertEquals(0, CooldownRegistry.getCooldown(null));
        assertEquals(1, CooldownRegistry.getMaxUses(null));
    }

    @Test
    void clearProviderOnlyClearsTheCurrentProvider() {
        StubProvider first = new StubProvider();
        StubProvider second = new StubProvider();
        second.enabled = false;

        CooldownRegistry.setProvider(first);
        CooldownRegistry.clearProvider(second);
        assertSame(RULE, CooldownRegistry.getRule(null));

        CooldownRegistry.setProvider(second);
        CooldownRegistry.clearProvider(first);
        assertNull(CooldownRegistry.getRule(null));

        CooldownRegistry.clearProvider(second);
        assertNull(CooldownRegistry.getRule(null));
        assertTrue(CooldownRegistry.trackedItems().isEmpty());
    }

    @Test
    void nullTrackedItemsBecomeEmptySet() {
        StubProvider stub = new StubProvider();
        stub.tracked = null;
        CooldownRegistry.setProvider(stub);
        assertTrue(CooldownRegistry.trackedItems().isEmpty());
    }
}
