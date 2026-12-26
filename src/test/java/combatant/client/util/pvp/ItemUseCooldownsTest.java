/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.pvp;

import combatant.client.config.values.ItemCooldownRulesValue;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class ItemUseCooldownsTest {
    private static final ItemCooldownRulesValue.Rule COOLDOWN_RULE = new ItemCooldownRulesValue.Rule(
            true, 30, 1, 0,
            ItemCooldownRulesValue.Scope.ALWAYS,
            ItemCooldownRulesValue.Trigger.CONSUME_FINISH,
            ItemCooldownRulesValue.UseBlockMode.NONE);

    private static final ItemCooldownRulesValue.Rule WINDOW_RULE = new ItemCooldownRulesValue.Rule(
            true, 0, 2, 10,
            ItemCooldownRulesValue.Scope.ALWAYS,
            ItemCooldownRulesValue.Trigger.CONSUME_FINISH,
            ItemCooldownRulesValue.UseBlockMode.NONE);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void resetBefore() {
        resetState();
    }

    @AfterEach
    void resetAfter() {
        resetState();
    }

    private static void resetState() {
        ItemUseCooldowns.clearAll();
        PvpState.reset();
        CooldownRegistry.setProvider(null);
    }

    @Test
    void unknownOwnerReadsDoNotCreateOwnerMaps() {
        UUID owner = UUID.randomUUID();
        Item item = Items.GOLDEN_APPLE;
        CooldownRegistry.setProvider(new ItemCooldownRuleProvider() {
            @Override
            public boolean isItemCooldownRulesEnabled() {
                return true;
            }

            @Override
            public ItemCooldownRulesValue.Rule getCooldownRule(Item trackedItem) {
                return COOLDOWN_RULE;
            }

            @Override
            public Set<Item> getTrackedCooldownItems() {
                return Set.of(item);
            }
        });

        ItemCooldownSnapshot snapshot = ItemUseCooldowns.snapshot(owner, item);
        assertFalse(snapshot.cooling());
        assertFalse(snapshot.useWindowActive());
        assertFalse(snapshot.visible());
        assertFalse(ItemUseCooldowns.isCooling(owner, item));
        assertTrue(ItemUseCooldowns.snapshots(owner).isEmpty());
        assertTrue(ItemUseCooldowns.selfSnapshots().isEmpty());
        assertTrue(ownerMaps("ACTIVE").isEmpty(), "snapshot must not create ACTIVE owner maps");
        assertTrue(ownerMaps("WINDOWS").isEmpty(), "snapshot must not create WINDOWS owner maps");
    }

    @Test
    void snapshotPrunesExpiredEntriesAndDropsEmptyOwnerMaps() {
        UUID owner = UUID.randomUUID();
        Item item = Items.GOLDEN_APPLE;
        Map<UUID, Map<Item, Object>> active = ownerMaps("ACTIVE");
        Map<UUID, Map<Item, Object>> windows = ownerMaps("WINDOWS");
        Map<Item, Object> activeEntries = new HashMap<>();
        activeEntries.put(item, expiredActive());
        active.put(owner, activeEntries);
        Map<Item, Object> windowEntries = new HashMap<>();
        windowEntries.put(item, expiredWindow());
        windows.put(owner, windowEntries);

        ItemCooldownSnapshot snapshot = ItemUseCooldowns.snapshot(owner, item);

        assertFalse(snapshot.cooling());
        assertFalse(snapshot.useWindowActive());
        assertTrue(active.isEmpty(), "expired active cooldown must remove the empty owner map");
        assertTrue(windows.isEmpty(), "expired use window must remove the empty owner map");
    }

    @Test
    void coolingCheckPrunesExpiredEntryAndDropsEmptyOwnerMap() {
        UUID owner = UUID.randomUUID();
        Item item = Items.GOLDEN_APPLE;
        Map<UUID, Map<Item, Object>> active = ownerMaps("ACTIVE");
        Map<Item, Object> entries = new HashMap<>();
        entries.put(item, expiredActive());
        active.put(owner, entries);

        assertFalse(ItemUseCooldowns.isCooling(owner, item));
        assertTrue(active.isEmpty());
    }

    @Test
    void tickRemovesExpiredEntriesAndEmptyOwnerMaps() {
        UUID expiredOwner = UUID.randomUUID();
        UUID liveOwner = UUID.randomUUID();
        Item item = Items.GOLDEN_APPLE;
        Item liveItem = Items.ENCHANTED_GOLDEN_APPLE;
        Map<UUID, Map<Item, Object>> active = ownerMaps("ACTIVE");
        Map<UUID, Map<Item, Object>> windows = ownerMaps("WINDOWS");

        Map<Item, Object> expiredActiveEntries = new HashMap<>();
        expiredActiveEntries.put(item, expiredActive());
        active.put(expiredOwner, expiredActiveEntries);
        Map<Item, Object> expiredWindowEntries = new HashMap<>();
        expiredWindowEntries.put(item, expiredWindow());
        windows.put(expiredOwner, expiredWindowEntries);

        ItemUseCooldowns.startCooldown(liveOwner, liveItem, 30);
        Map<Item, Object> liveExpiredWindow = new HashMap<>();
        liveExpiredWindow.put(liveItem, expiredWindow());
        windows.put(liveOwner, liveExpiredWindow);
        assertTrue(ItemUseCooldowns.isCooling(liveOwner, liveItem));
        assertTrue(windows.containsKey(liveOwner));

        ItemUseCooldowns.tick();

        assertFalse(active.containsKey(expiredOwner));
        assertFalse(windows.containsKey(expiredOwner));
        assertFalse(windows.containsKey(liveOwner), "expired window should be removed while live cooldown remains");
        assertTrue(active.containsKey(liveOwner));
        assertTrue(ItemUseCooldowns.isCooling(liveOwner, liveItem));

        Map<Item, Object> liveExpiredActive = new HashMap<>();
        liveExpiredActive.put(liveItem, expiredActive());
        active.put(liveOwner, liveExpiredActive);
        ItemUseCooldowns.tick();
        assertTrue(active.isEmpty(), "tick must drop owner maps after their last entry expires");
    }

    @Test
    void recordUseDoesNotLeaveEmptyOwnerMaps() {
        UUID owner = UUID.randomUUID();
        Item cooldownItem = Items.GOLDEN_APPLE;
        assertEquals(ItemUseCooldowns.RuleUseResult.STARTED_COOLDOWN,
                ItemUseCooldowns.recordUse(owner, cooldownItem, COOLDOWN_RULE));
        assertTrue(ownerMaps("WINDOWS").isEmpty(), "starting a cooldown must not create an empty WINDOWS owner map");
        assertTrue(ItemUseCooldowns.snapshot(owner, cooldownItem).cooling());

        UUID windowOwner = UUID.randomUUID();
        Item windowItem = Items.ENCHANTED_GOLDEN_APPLE;
        assertEquals(ItemUseCooldowns.RuleUseResult.RECORDED_WINDOW_USE,
                ItemUseCooldowns.recordUse(windowOwner, windowItem, WINDOW_RULE));
        assertTrue(ownerMaps("WINDOWS").containsKey(windowOwner));
        assertEquals(ItemUseCooldowns.RuleUseResult.RECORDED_WINDOW_USE,
                ItemUseCooldowns.recordUse(windowOwner, windowItem, WINDOW_RULE));
        assertFalse(ownerMaps("WINDOWS").containsKey(windowOwner),
                "consuming the last window use must drop the empty owner map");
    }

    @Test
    void clearAllClearsEveryOwner() {
        UUID opponent = UUID.randomUUID();
        Item item = Items.GOLDEN_APPLE;
        Item windowItem = Items.ENCHANTED_GOLDEN_APPLE;
        ItemUseCooldowns.startCooldown(ItemUseCooldowns.SELF_OWNER, item, 30);
        ItemUseCooldowns.startCooldown(opponent, item, 30);
        assertEquals(ItemUseCooldowns.RuleUseResult.RECORDED_WINDOW_USE,
                ItemUseCooldowns.recordUse(opponent, windowItem, WINDOW_RULE));
        assertEquals(2, ownerMaps("ACTIVE").size());
        assertTrue(ownerMaps("WINDOWS").containsKey(opponent));

        ItemUseCooldowns.clearAll();

        assertTrue(ownerMaps("ACTIVE").isEmpty());
        assertTrue(ownerMaps("WINDOWS").isEmpty());
        assertFalse(ItemUseCooldowns.selfSnapshot(item).cooling());
        assertFalse(ItemUseCooldowns.snapshot(opponent, item).cooling());
        assertFalse(ItemUseCooldowns.snapshot(opponent, windowItem).useWindowActive());
    }

    @Test
    void pvpStateResetClearsAllItemCooldownOwners() {
        UUID opponent = UUID.randomUUID();
        Item item = Items.GOLDEN_APPLE;
        Item windowItem = Items.ENCHANTED_GOLDEN_APPLE;
        ItemUseCooldowns.startCooldown(ItemUseCooldowns.SELF_OWNER, item, 30);
        ItemUseCooldowns.startCooldown(opponent, item, 30);
        assertEquals(ItemUseCooldowns.RuleUseResult.RECORDED_WINDOW_USE,
                ItemUseCooldowns.recordUse(opponent, windowItem, WINDOW_RULE));

        PvpState.reset();

        assertTrue(ownerMaps("ACTIVE").isEmpty(), "PvpState.reset must clear all owner cooldowns");
        assertTrue(ownerMaps("WINDOWS").isEmpty(), "PvpState.reset must clear all owner windows");
        assertFalse(ItemUseCooldowns.snapshot(opponent, item).cooling());
        assertFalse(ItemUseCooldowns.snapshot(opponent, windowItem).useWindowActive());
    }

    @SuppressWarnings("unchecked")
    private static Map<UUID, Map<Item, Object>> ownerMaps(String fieldName) {
        try {
            Field field = ItemUseCooldowns.class.getDeclaredField(fieldName);
            field.setAccessible(true);
            return (Map<UUID, Map<Item, Object>>) field.get(null);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Failed to read ItemUseCooldowns." + fieldName, e);
        }
    }

    private static Object expiredActive() {
        return newPrivateRecord(
                "combatant.client.util.pvp.ItemUseCooldowns$ActiveCooldown",
                new Class<?>[]{long.class, long.class},
                -1_000L, 30_000L);
    }

    private static Object expiredWindow() {
        return newPrivateRecord(
                "combatant.client.util.pvp.ItemUseCooldowns$UseWindow",
                new Class<?>[]{long.class, long.class, long.class, int.class, int.class},
                1L, 2L, 10_000L, 1, 2);
    }

    private static Object newPrivateRecord(String className, Class<?>[] parameterTypes, Object... args) {
        try {
            Constructor<?> constructor = Class.forName(className).getDeclaredConstructor(parameterTypes);
            constructor.setAccessible(true);
            return constructor.newInstance(args);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Failed to create " + className, e);
        }
    }
}
