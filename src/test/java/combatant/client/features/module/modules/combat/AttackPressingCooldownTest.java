/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;

import combatant.client.util.click.AttackPressing;
import net.minecraft.SharedConstants;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AttackPressingCooldownTest {
    private static final Unsafe UNSAFE = loadUnsafe();

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void bareHandUsesHandAttackSpeedCooldown() {
        TestPlayer player = allocate(TestPlayer.class);
        player.equip(ItemStack.EMPTY, 5.0f);
        player.setTicker(5);
        assertTrue(ready(player, null));
        player.resetAttackStrengthTicker();
        assertEquals(5, ticksUntilReady(player, null));
    }

    @Test
    void swordUsesSwordAttackSpeedCooldown() {
        TestPlayer player = allocate(TestPlayer.class);
        player.equip(stack(Items.DIAMOND_SWORD), 12.5f);
        player.setTicker(11);
        assertTrue(ready(player, null));
        player.resetAttackStrengthTicker();
        assertEquals(11, ticksUntilReady(player, null));
    }

    @Test
    void handAttacksWaitForTheTargetHurtWindow() {
        TestPlayer player = allocate(TestPlayer.class);
        player.equip(ItemStack.EMPTY, 5.0f);
        TestTarget target = allocate(TestTarget.class);

        assertEquals(List.of(5, 15, 25), attackTicks(player, target, 25));
    }

    @Test
    void swordAttacksKeepTheirOwnInterval() {
        TestPlayer player = allocate(TestPlayer.class);
        player.equip(stack(Items.DIAMOND_SWORD), 12.5f);
        TestTarget target = allocate(TestTarget.class);

        assertEquals(List.of(11, 22, 33), attackTicks(player, target, 33));
    }

    @Test
    void chargedHandWaitsWhileTargetHurtWindowIsOpen() {
        TestPlayer player = allocate(TestPlayer.class);
        player.equip(ItemStack.EMPTY, 5.0f);
        player.setTicker(5);
        TestTarget target = allocate(TestTarget.class);
        target.hurtTime = 2;

        assertFalse(ready(player, target));
        target.hurtTime = 1;
        assertTrue(ready(player, target), "the final hurt tick clears on the next combat tick");
    }

    @Test
    void lookaheadReadinessStillRespectsTheHurtWindow() {
        TestPlayer player = allocate(TestPlayer.class);
        player.equip(ItemStack.EMPTY, 5.0f);
        player.setTicker(10);
        TestTarget target = allocate(TestTarget.class);

        target.hurtTime = 7;
        assertFalse(AttackPressing.INSTANCE.getStrikeReadiness(player, target, 5).canStrike());
        target.hurtTime = 6;
        assertTrue(AttackPressing.INSTANCE.getStrikeReadiness(player, target, 5).canStrike());
    }

    @Test
    void foodUsesFastCooldownAndWaitsForHurtWindow() {
        TestPlayer player = allocate(TestPlayer.class);
        player.equip(stack(Items.APPLE), 5.0f);
        TestTarget target = allocate(TestTarget.class);
        target.hurtTime = 2;
        player.setTicker(5);

        assertFalse(ready(player, target));
        target.hurtTime = 1;
        assertTrue(ready(player, target));
        player.resetAttackStrengthTicker();
        assertEquals(5, ticksUntilReady(player, null));
    }

    @Test
    void toolUsesItsOwnDelayAndWaitsForHurtWindow() {
        TestPlayer player = allocate(TestPlayer.class);
        player.equip(stack(Items.DIAMOND_PICKAXE), 20.0f);
        TestTarget target = allocate(TestTarget.class);
        target.hurtTime = 2;
        player.setTicker(18);

        assertFalse(ready(player, target));
        target.hurtTime = 1;
        assertTrue(ready(player, target));
        player.resetAttackStrengthTicker();
        assertEquals(18, ticksUntilReady(player, null));
    }

    @Test
    void legacyProtocolIgnoresModernCooldownAndHurtGate() {
        TestPlayer player = allocate(TestPlayer.class);
        player.equip(ItemStack.EMPTY, 5.0f);
        TestTarget target = allocate(TestTarget.class);
        target.hurtTime = 10;

        assertTrue(AttackPressing.INSTANCE.isCooldownComplete(player, target, true, 0));
        assertTrue(AttackPressing.INSTANCE.willCooldownComplete(player, target, true, 0));
        assertFalse(AttackPressing.INSTANCE.isCooldownComplete(player, target, false, 0));
    }

    @Test
    void changingItemResetsTheCooldownBeforeCombatHooksEvaluate() {
        TestPlayer player = allocate(TestPlayer.class);
        player.equip(ItemStack.EMPTY, 5.0f);
        player.setTicker(5);
        assertTrue(ready(player, null));

        player.setTicker(5);
        player.equip(stack(Items.DIAMOND_SWORD), 12.5f);
        assertFalse(ready(player, null), "switching to a sword must not reuse the old charged ticker");
        assertEquals(0, player.ticker());
        assertFalse(AttackPressing.isChargedAt(player, 0));
        assertEquals(11, ticksUntilReady(player, null));

        player.setTicker(11);
        player.equip(ItemStack.EMPTY, 5.0f);
        assertFalse(ready(player, null), "switching from a sword to an empty hand must restart the hand cooldown");
        assertEquals(0, player.ticker());
        assertEquals(5, ticksUntilReady(player, null));
    }

    @Test
    void changingBetweenStacksOfTheSameItemKeepsCooldown() {
        TestPlayer player = allocate(TestPlayer.class);
        player.equip(stack(Items.DIAMOND_SWORD), 12.5f);
        player.setTicker(5);
        assertFalse(ready(player, null));
        player.equip(stack(Items.DIAMOND_SWORD), 12.5f);
        assertFalse(ready(player, null));
        assertEquals(5, player.ticker());
        assertFalse(AttackPressing.isChargedAt(player, 0));
        assertEquals(5, player.ticker());
    }

    private static List<Integer> attackTicks(TestPlayer player, TestTarget target, int duration) {
        List<Integer> ticks = new ArrayList<>();
        int pendingHurt = 0;
        for (int tick = 1; tick <= duration; tick++) {
            if (pendingHurt > 0) {
                target.hurtTime = pendingHurt;
                pendingHurt = 0;
            }
            player.advanceTicker();
            boolean ready = false;
            if (AttackPressing.isChargedAt(player, 0) || target.hurtTime > 1) {
                ready = AttackPressing.INSTANCE.isCooldownComplete(player, target, false, 0);
            }
            if (ready) {
                ticks.add(tick);
                player.resetAttackStrengthTicker();
                pendingHurt = 10;
            }
            if (target.hurtTime > 0) {
                target.hurtTime--;
            }
        }
        return ticks;
    }

    private static ItemStack stack(Item item) {
        return new ItemStack(Holder.direct(item, DataComponentMap.EMPTY));
    }

    private static boolean ready(TestPlayer player, TestTarget target) {
        return AttackPressing.INSTANCE.getStrikeReadiness(player, target, 0).canStrike();
    }

    private static int ticksUntilReady(TestPlayer player, TestTarget target) {
        for (int ticks = 1; ticks <= 30; ticks++) {
            if (target != null && target.hurtTime > 0) {
                target.hurtTime--;
            }
            player.advanceTicker();
            if (ready(player, target)) {
                return ticks;
            }
        }
        return -1;
    }

    private static Unsafe loadUnsafe() {
        try {
            Field field = Unsafe.class.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            return (Unsafe) field.get(null);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static <T> T allocate(Class<T> type) {
        try {
            return type.cast(UNSAFE.allocateInstance(type));
        } catch (InstantiationException e) {
            throw new AssertionError(e);
        }
    }

    private static final class TestPlayer extends LocalPlayer {
        private ItemStack hand = ItemStack.EMPTY;
        private float attackDelay = 5.0f;

        private TestPlayer() {
            super(null, null, null, null, null, null, false, null, null);
        }

        @Override
        public float getCurrentItemAttackStrengthDelay() {
            return attackDelay;
        }

        @Override
        public ItemStack getMainHandItem() {
            return hand;
        }

        void equip(ItemStack stack, float delay) {
            hand = stack;
            attackDelay = delay;
        }

        void setTicker(int value) {
            attackStrengthTicker = value;
        }

        int ticker() {
            return attackStrengthTicker;
        }

        void advanceTicker() {
            attackStrengthTicker++;
        }
    }

    private static final class TestTarget extends LivingEntity {
        private TestTarget() {
            super(null, null);
        }

        @Override
        public HumanoidArm getMainArm() {
            return HumanoidArm.RIGHT;
        }

        @Override
        public boolean isAlive() {
            return true;
        }

        @Override
        public boolean isAttackable() {
            return true;
        }

        @Override
        public boolean isInvulnerable() {
            return false;
        }
    }
}
