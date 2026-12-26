/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.click;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import combatant.client.util.combat.LethalStrikeCalculator;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.PacketEvent;
import combatant.client.util.player.inventory.InventorySwap;

import java.lang.ref.WeakReference;

/**
 * Shared modern attack gate logic.
 * Tracks outgoing swing/slot packets and exposes a single readiness check.
 */
public final class AttackPressing {

    public static final AttackPressing INSTANCE = new AttackPressing();
    private static final float READY_COOLDOWN_PROGRESS = 0.9F;
    private static final float SMASH_COOLDOWN_PROGRESS = 0.9F;
    private static final int HURT_WINDOW_LOOKAHEAD_TICKS = 1;

    public enum StrikeReadiness {
        WAIT, FULL, SMASH, FINISHER;

        public boolean canStrike() {
            return this != WAIT;
        }
    }
    private long lastClickTime = System.currentTimeMillis();
    private int clickCount = 0;
    private WeakReference<Player> observedPlayer = new WeakReference<>(null);
    private Item observedMainHandItem;

    private AttackPressing() {
    }

    public boolean isCooldownComplete(LocalPlayer player, boolean legacyProtocol, int ticks) {
        return isCooldownComplete(player, null, legacyProtocol, ticks);
    }

    public boolean isCooldownComplete(LocalPlayer player, LivingEntity target, boolean legacyProtocol, int ticks) {
        if (player == null) return false;
        if (legacyProtocol) return true;

        return getStrikeReadiness(player, target, Math.max(0, ticks)).canStrike();
    }

    public boolean willCooldownComplete(LocalPlayer player, boolean legacyProtocol, int ticks) {
        return willCooldownComplete(player, null, legacyProtocol, ticks);
    }

    public boolean willCooldownComplete(LocalPlayer player, LivingEntity target, boolean legacyProtocol, int ticks) {
        if (player == null) return false;
        if (legacyProtocol) return true;
        return getStrikeReadiness(player, target, Math.max(0, ticks)).canStrike();
    }

    public boolean canHitTarget(LivingEntity target) {
        return target == null || (target.isAlive()
                && !target.isRemoved()
                && target.isAttackable()
                && !target.isInvulnerable());
    }

    // Player.attack samples charge at 0.5 and requires strictly more than 0.9.
    public static float cooldownSample(int ticksUntilAttack) {
        return Math.max(0, ticksUntilAttack) + 0.5f;
    }

    public static boolean isCharged(float strength) {
        return strength > READY_COOLDOWN_PROGRESS;
    }

    public static boolean isChargedAt(Player player, int ticksUntilAttack) {
        if (player == null) return false;
        INSTANCE.observeMainHand(player);
        return isCharged(player.getAttackStrengthScale(cooldownSample(ticksUntilAttack)));
    }

    /**
     * The same readiness classification is used by planning and execution.
     * A low-health finisher may be earlier than a fully charged attack, but
     * only if the predicted NON-critical damage is already lethal.
     */
    public StrikeReadiness getStrikeReadiness(LocalPlayer player, LivingEntity target, int lookaheadTicks) {
        if (player == null || !canHitTarget(target)) return StrikeReadiness.WAIT;
        observeMainHand(player);

        int safeTicks = Math.max(0, lookaheadTicks);
        float strength = player.getAttackStrengthScale(cooldownSample(safeTicks));
        // The strike reaches the server on a later combat tick, so one remaining hurt tick clears in time.
        boolean hurtWindowOpen = target != null
                && target.hurtTime - HURT_WINDOW_LOOKAHEAD_TICKS > safeTicks;
        // Equal follow-up damage is discarded while the target's hurt window is open.
        // Fast items recharge inside that window, so hold the swing until it closes.
        if (isCharged(strength) && !hurtWindowOpen) {
            return StrikeReadiness.FULL;
        }

        if (player.getMainHandItem().is(Items.MACE)
                && MaceItem.canSmashAttack(player)
                && player.getDeltaMovement().y < 0.0
                && strength >= SMASH_COOLDOWN_PROGRESS) {
            return StrikeReadiness.SMASH;
        }

        // Without server lastHurt, a finisher must not assume its entire damage will be applied.
        if (!hurtWindowOpen && target != null
                && LethalStrikeCalculator.canKillNow(player, target, safeTicks, false)) {
            return StrikeReadiness.FINISHER;
        }
        return StrikeReadiness.WAIT;
    }

    // Combat hooks run before Player.tick notices a main-hand item change; mirror that reset before gating.
    private void observeMainHand(Player player) {
        ItemStack mainHand = player.getMainHandItem();
        Item currentItem = mainHand == null || mainHand.isEmpty() ? Items.AIR : mainHand.getItem();
        Player previous = observedPlayer.get();
        if (previous == player) {
            if (observedMainHandItem != null && observedMainHandItem != currentItem) {
                player.resetAttackStrengthTicker();
            }
        } else {
            observedPlayer = new WeakReference<>(player);
        }
        observedMainHandItem = currentItem;
    }

    public StrikeReadiness getStrikeReadinessAtAttack(LocalPlayer player, LivingEntity target, int ticksUntilAttack) {
        return getStrikeReadiness(player, target, ticksUntilAttack);
    }

    public long lastClickPassed() {
        return System.currentTimeMillis() - lastClickTime;
    }

    public int clickCount() {
        return clickCount;
    }

    public void recalculate() {
        lastClickTime = System.currentTimeMillis();
        clickCount++;
    }

    @EventHandler
    private void onPacketSend(PacketEvent.Send event) {
        if (InventorySwap.INSTANCE.isInternalSwap()) {
            return;
        }

        if (event.getPacket() instanceof ServerboundPunchPacket
                || event.getPacket() instanceof ServerboundSetCarriedItemPacket) {
            recalculate();
        }
    }
}
