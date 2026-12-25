/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.entity.LivingEntity;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.combat.AttributeSwap;
import combatant.client.features.module.modules.movement.Sprint;
import combatant.client.mixins.accessors.LocalPlayerAccessor;
import combatant.client.util.click.AttackPressing;
import combatant.client.util.click.ClickScheduler;

import java.util.function.BooleanSupplier;

/** Coordinates attack readiness, sprint resets and strike execution for combat modules. */
public final class CombatStrikeController {

    public static final CombatStrikeController INSTANCE = new CombatStrikeController();

    private LocalPlayer lastAttacker;
    private int lastModernAttackAge = -1;
    // Minimum ticks before retrying a finisher after target-health feedback changes.
    private static final int FINISHER_RETRY_TICKS = 4;
    private LocalPlayer lastFinisherAttacker;
    private LivingEntity lastFinisherTarget;
    private int lastFinisherAttackAge = -1;
    private float lastFinisherTargetHealth;

    private enum StrikeDecision { NONE, NORMAL, FINISHER }

    private CombatStrikeController() {
    }

    public boolean isAttackReady(LocalPlayer player,
                                 LivingEntity target,
                                 boolean legacyProtocol,
                                 BooleanSupplier criticalGate) {
        if (player == null || target == null) {
            return false;
        }
        if (criticalGate != null && !criticalGate.getAsBoolean()) {
            return false;
        }
        return resolveStrike(player, target, legacyProtocol) != StrikeDecision.NONE;
    }

    public boolean tryAttack(Minecraft mc,
                             LivingEntity target,
                             boolean legacyProtocol,
                             int clickCount,
                             SprintResetMode sprintMode,
                             boolean allowSprintReset,
                             BooleanSupplier criticalGate) {
        if (mc == null || mc.player == null || target == null || clickCount <= 0) {
            return false;
        }

        StrikeDecision decision = resolveStrike(mc.player, target, legacyProtocol);
        if (decision == StrikeDecision.NONE) {
            return false;
        }

        // Check critical readiness before modifying the sprint state.
        if (criticalGate != null && !criticalGate.getAsBoolean()) {
            return false;
        }

        SprintResetMode resolvedMode = resolveSprintResetMode(sprintMode);
        boolean shouldReset = allowSprintReset
                && resolvedMode != SprintResetMode.NONE
                && shouldResetSprintForAttack(mc);
        boolean stoppedServerSprint = false;
        if (shouldReset) {
            if (resolvedMode == SprintResetMode.PACKET) {
                stoppedServerSprint = AttackUtil.sendStopSprintingIfNeeded(mc, mc.player);
            } else if (!prepareSprintForAttack(mc, target, resolvedMode)) {
                return false;
            }
        }

        boolean attacked = executeAttacksInternal(mc, target, clickCount, legacyProtocol, false);
        if (attacked && !legacyProtocol) {
            lastAttacker = mc.player;
            lastModernAttackAge = mc.player.tickCount;
            if (decision == StrikeDecision.FINISHER) {
                lastFinisherAttacker = mc.player;
                lastFinisherTarget = target;
                lastFinisherAttackAge = mc.player.tickCount;
                lastFinisherTargetHealth = target.getHealth() + target.getAbsorptionAmount();
            }
        }
        if (shouldReset) {
            boolean shouldRestore = resolvedMode == SprintResetMode.PACKET
                    ? stoppedServerSprint && attacked
                    : true;
            restoreSprintAfterAttack(mc, resolvedMode, shouldRestore);
        }
        return attacked;
    }

    private StrikeDecision resolveStrike(LocalPlayer player, LivingEntity target, boolean legacyProtocol) {
        if (player == null || target == null || !target.isAlive() || target.isRemoved()) {
            return StrikeDecision.NONE;
        }
        if (legacyProtocol) return StrikeDecision.NORMAL;

        // Modern-protocol strikes are limited to one attack per player tick across modules.
        if (lastAttacker == player && lastModernAttackAge == player.tickCount) {
            return StrikeDecision.NONE;
        }

        if (!AttackPressing.INSTANCE.canHitTarget(target)) {
            return StrikeDecision.NONE;
        }
        AttackPressing.StrikeReadiness readiness = AttackPressing.INSTANCE.getStrikeReadiness(
                player, target, 0);

        if (readiness == AttackPressing.StrikeReadiness.WAIT) {
            return AttributeSwap.shouldBypassAuraCooldownFor(player, target)
                    ? StrikeDecision.NORMAL : StrikeDecision.NONE;
        }
        if (readiness != AttackPressing.StrikeReadiness.FINISHER) {
            return StrikeDecision.NORMAL;
        }

        // Retry a finisher only after target health changes and the minimum interval elapses.
        if (lastFinisherAttacker == player && lastFinisherTarget == target && lastFinisherAttackAge >= 0) {
            float health = target.getHealth() + target.getAbsorptionAmount();
            if (Math.abs(health - lastFinisherTargetHealth) < 0.01f
                    || player.tickCount - lastFinisherAttackAge < FINISHER_RETRY_TICKS) {
                return StrikeDecision.NONE;
            }
        }
        return StrikeDecision.FINISHER;
    }

    public int resolveClickCount(ClickScheduler clicker, boolean legacyProtocol) {
        if (!legacyProtocol) {
            return 1;
        }

        if (clicker == null) {
            return 0;
        }

        int clickCount = clicker.getClicksAt(0);
        if (clickCount <= 0) {
            return 0;
        }

        return clickCount;
    }

    public boolean prepareSprintForAttack(Minecraft mc,
                                          LivingEntity target,
                                          SprintResetMode mode) {
        if (mc == null || mc.player == null || target == null) {
            return true;
        }

        if (!shouldResetSprintForAttack(mc)) {
            return true;
        }

        return switch (mode) {
            case DEFAULT -> true;
            case LEGIT -> SprintController.INSTANCE.prepareLegitAttack(mc, mc.player, 2);
            case PACKET -> {
                AttackUtil.sendStopSprintingIfNeeded(mc, mc.player);
                yield true;
            }
            case NONE -> true;
        };
    }

    public boolean shouldResetSprintForAttack(Minecraft mc) {
        if (mc == null || mc.player == null) {
            return false;
        }

        if (mc.player.isInWater() || mc.player.isUnderWater() || mc.player.isSwimming()) {
            return false;
        }

        if (mc.player.isFallFlying()) {
            return false;
        }

        return SprintController.INSTANCE.isServerSprinting(mc.player) || mc.player.isSprinting();
    }

    public void restoreSprintAfterAttack(Minecraft mc, SprintResetMode mode, boolean shouldReset) {
        if (!shouldReset || mc == null || mc.player == null) {
            return;
        }

        switch (mode) {
            case DEFAULT, NONE -> {
            }
            case LEGIT -> {
                // LEGIT sprint restoration is handled through normal input after the temporary block expires.
            }
            case PACKET -> {
                if (mc.getConnection() != null
                        && !SprintController.INSTANCE.isWireServerSprinting()
                        && !SprintController.INSTANCE.isSprintBlocked()) {
                    mc.getConnection().send(
                            new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_SPRINTING)
                    );
                    if (mc.player instanceof LocalPlayerAccessor accessor) {
                        accessor.combatant$setLastSprinting(true);
                    }
                }
            }
        }
    }

    public SprintResetMode resolveSprintResetMode(SprintResetMode mode) {
        if (mode != SprintResetMode.DEFAULT) {
            return mode;
        }

        Sprint sprint = Modules.get(Sprint.class);
        if (sprint == null || !sprint.isEnabled()) {
            return SprintResetMode.LEGIT;
        }

        return sprint.resolveCombatResetMode();
    }

    public void executeAttacks(Minecraft mc, LivingEntity target, int clickCount, boolean legacyProtocol) {
        executeAttacksInternal(mc, target, clickCount, legacyProtocol, false);
    }

    public void executeAttacks(Minecraft mc,
                               LivingEntity target,
                               int clickCount,
                               boolean legacyProtocol,
                               boolean keepSprint) {
        executeAttacksInternal(mc, target, clickCount, legacyProtocol, keepSprint);
    }

    private boolean executeAttacksInternal(Minecraft mc,
                                           LivingEntity target,
                                           int clickCount,
                                           boolean legacyProtocol,
                                           boolean keepSprint) {
        if (mc == null || mc.player == null || target == null || clickCount <= 0) {
            return false;
        }

        boolean attacked = false;
        for (int i = 0; i < clickCount; i++) {
            if (!target.isAlive() || target.isRemoved()) {
                break;
            }

            attacked |= ProtocolAttackExecutor.attackOnce(mc, mc.player, target, legacyProtocol, keepSprint);
        }
        return attacked;
    }

    public enum SprintResetMode {
        DEFAULT,
        LEGIT,
        PACKET,
        NONE
    }
}
