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
import net.minecraft.util.Util;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ItemUseCooldownsTickTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    @SuppressWarnings("unchecked")
    void tickPrunesExpiredCooldownsAndEmptyOwnerBucketsWhileKeepingLiveEntries() throws Exception {
        ItemUseCooldowns.clearAll();
        try {
            UUID expiredOwner = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
            UUID liveOwner = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
            long now = Util.getMillis();

            ItemUseCooldowns.startCooldown(liveOwner, Items.ENDER_PEARL, 60);
            ItemUseCooldowns.recordUse(liveOwner, Items.GOLDEN_APPLE,
                    new ItemCooldownRulesValue.Rule(true, 10, 3, 60,
                            ItemCooldownRulesValue.Scope.ALWAYS,
                            ItemCooldownRulesValue.Trigger.CONSUME_FINISH,
                            ItemCooldownRulesValue.UseBlockMode.NONE));

            Field activeField = ItemUseCooldowns.class.getDeclaredField("ACTIVE");
            activeField.setAccessible(true);
            Map<UUID, Map<Object, Object>> active = (Map<UUID, Map<Object, Object>>) activeField.get(null);

            Class<?> activeRecord = Class.forName(ItemUseCooldowns.class.getName() + "$ActiveCooldown");
            Constructor<?> activeCtor = activeRecord.getDeclaredConstructor(long.class, long.class);
            activeCtor.setAccessible(true);
            active.computeIfAbsent(expiredOwner, ignored -> new HashMap<>())
                    .put(Items.ENDER_PEARL, activeCtor.newInstance(now - 5L, 1000L));

            Field windowsField = ItemUseCooldowns.class.getDeclaredField("WINDOWS");
            windowsField.setAccessible(true);
            Map<UUID, Map<Object, Object>> windows = (Map<UUID, Map<Object, Object>>) windowsField.get(null);

            Class<?> windowRecord = Class.forName(ItemUseCooldowns.class.getName() + "$UseWindow");
            Constructor<?> windowCtor = windowRecord.getDeclaredConstructor(
                    long.class, long.class, long.class, int.class, int.class);
            windowCtor.setAccessible(true);
            windows.computeIfAbsent(expiredOwner, ignored -> new HashMap<>())
                    .put(Items.GOLDEN_APPLE, windowCtor.newInstance(now - 1000L, now - 5L, 995L, 1, 3));

            ItemUseCooldowns.tick();

            assertFalse(active.containsKey(expiredOwner));
            assertFalse(windows.containsKey(expiredOwner));
            assertTrue(ItemUseCooldowns.isCooling(liveOwner, Items.ENDER_PEARL));
            assertTrue(windows.containsKey(liveOwner));
        } finally {
            ItemUseCooldowns.clearAll();
        }
    }
}
