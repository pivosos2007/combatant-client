/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import combatant.client.config.values.ColorListValue;
import combatant.client.config.values.ItemCooldownRulesValue;
import combatant.client.config.values.ItemIdSetValue;
import combatant.client.config.values.RGBColorValue;
import combatant.client.config.values.SetValue;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigValueNotificationAndImmutabilityTest {

    @Test
    void setValueReturnsUnmodifiableViewAndNotifiesOnEveryMutation() {
        SetValue value = new SetValue("friends", Set.of("alice"));
        AtomicInteger notifications = new AtomicInteger();
        value.subscribe(rev -> notifications.incrementAndGet());

        assertThrows(UnsupportedOperationException.class, () -> value.get().add("bob"));
        assertEquals(0, notifications.get());

        assertTrue(value.add("bob"));
        assertFalse(value.add("bob"));
        assertEquals(1, notifications.get());

        assertTrue(value.remove("alice"));
        assertFalse(value.remove("missing"));
        assertEquals(2, notifications.get());

        value.set(Set.of("charlie"));
        assertEquals(3, notifications.get());
        assertEquals(Set.of("charlie"), value.get());

        value.fromJson(List.of("dave", "erin"));
        assertEquals(4, notifications.get());
        assertEquals(Set.of("dave", "erin"), value.get());

        assertTrue(value.clear());
        assertFalse(value.clear());
        assertEquals(5, notifications.get());
    }

    @Test
    void itemIdSetValueNormalizesAndNotifiesOnMutationsAndFromJson() {
        ItemIdSetValue value = new ItemIdSetValue("items");
        AtomicInteger notifications = new AtomicInteger();
        value.subscribe(rev -> notifications.incrementAndGet());

        assertThrows(UnsupportedOperationException.class, () -> value.get().add("minecraft:stone"));

        assertTrue(value.add("Diamond"));
        assertEquals(Set.of("minecraft:diamond"), value.get());
        assertFalse(value.add("minecraft:diamond"));
        assertEquals(1, notifications.get());

        assertTrue(value.remove("DIAMOND"));
        assertTrue(value.get().isEmpty());
        assertEquals(2, notifications.get());

        value.fromJson(List.of("apple", "mod:custom_item"));
        assertEquals(Set.of("minecraft:apple", "mod:custom_item"), value.get());
        assertEquals(3, notifications.get());
    }

    @Test
    void colorListValueNotifiesOnOverridesAndPrunesOnRemoveOrClear() {
        RGBColorValue fallback = new RGBColorValue("fallback", "#FFFFFF");
        ColorListValue value = new ColorListValue("blocks", Set.of("tnt", "diamond_ore"), fallback);
        AtomicInteger notifications = new AtomicInteger();
        value.subscribe(rev -> notifications.incrementAndGet());

        value.setOverride("tnt", "#FF8800");
        assertTrue(value.hasOverride("minecraft:tnt"));
        assertEquals(1, notifications.get());

        // Same hex is a no-op
        value.setOverride("minecraft:tnt", "#FF8800");
        assertEquals(1, notifications.get());

        // Removing the entry also drops its override
        assertTrue(value.remove("tnt"));
        assertFalse(value.hasOverride("minecraft:tnt"));
        assertEquals(2, notifications.get());

        value.setOverride("diamond_ore", "#00FFFF");
        assertEquals(3, notifications.get());

        value.clearOverride("diamond_ore");
        assertFalse(value.hasOverride("minecraft:diamond_ore"));
        assertEquals(4, notifications.get());

        value.setOverride("diamond_ore", "#00AAFF");
        assertEquals(5, notifications.get());
        value.clearOverrides();
        assertFalse(value.hasOverride("minecraft:diamond_ore"));
        assertEquals(6, notifications.get());
    }

    @Test
    void itemCooldownRulesValueReturnsUnmodifiableViewsAndNotifiesOnMutations() {
        ItemCooldownRulesValue value = new ItemCooldownRulesValue("rules", Map.of());
        AtomicInteger notifications = new AtomicInteger();
        value.subscribe(rev -> notifications.incrementAndGet());

        assertThrows(UnsupportedOperationException.class,
                () -> value.get().put("minecraft:apple", ItemCooldownRulesValue.Rule.DEFAULT));
        assertThrows(UnsupportedOperationException.class,
                () -> value.getRules().put("minecraft:apple", ItemCooldownRulesValue.Rule.DEFAULT));

        value.ensureRule("golden_apple");
        assertEquals(1, notifications.get());
        // Already present -> no second notification
        value.ensureRule("minecraft:golden_apple");
        assertEquals(1, notifications.get());

        ItemCooldownRulesValue.Rule custom = new ItemCooldownRulesValue.Rule(
                true, 15, 2, 5,
                ItemCooldownRulesValue.Scope.ALWAYS,
                ItemCooldownRulesValue.Trigger.CONSUME_FINISH,
                ItemCooldownRulesValue.UseBlockMode.COOLDOWN);
        value.putRule("golden_apple", custom);
        assertEquals(2, notifications.get());
        // Identical rule -> no notification
        value.putRule("minecraft:golden_apple", custom);
        assertEquals(2, notifications.get());

        value.removeRule("golden_apple");
        assertEquals(3, notifications.get());
        value.removeRule("golden_apple");
        assertEquals(3, notifications.get());
    }
}
