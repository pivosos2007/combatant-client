/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on LiquidBounce
 * (https://github.com/CCBlueX/LiquidBounce).
 * Copyright (c) 2015-2026 CCBlueX.
 *
 * LiquidBounce portions are licensed under GPLv3-or-later.
 * Combatant modifications are licensed under GPLv3.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.util.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import combatant.client.events.Events;
import combatant.client.events.impl.AttackEntityEvent;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.combat.AttributeSwap;
import combatant.client.features.module.modules.combat.Criticals;
import combatant.client.features.module.modules.combat.Hitbox;
import combatant.client.features.module.modules.combat.RubberHand;
import combatant.client.features.module.modules.misc.HitSounds;
import combatant.client.features.module.modules.visuals.HitEffect;
import combatant.client.mixins.accessors.LocalPlayerAccessor;
import combatant.client.mixins.accessors.MultiPlayerGameModeAccessor;
import combatant.client.util.item.FoodUtil;
import combatant.client.util.player.ResetAttackCooldown;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.target.TargetHitFlashTracker;
import combatant.client.util.target.TargetManager;

/**
 * Coordinates attack submission with active item use, critical-hit handling,
 * sprint policy and attribute-swap requests. Attacks can be rejected while the
 * player uses an item; normal and keep-sprint paths use different packet
 * and local-event handling.
 */
public enum AttackUtil {
    ;

    public static boolean attack(Minecraft mc, LivingEntity target) {
        return attack(mc, target, null, null, false, true, false, false);
    }

    public static boolean attack(Minecraft mc, LivingEntity target, Float yaw, Float pitch, boolean silent) {
        return attack(mc, target, yaw, pitch, silent, true, false, false);
    }

    public static boolean attack(Minecraft mc,
                                 LivingEntity target,
                                 Float yaw,
                                 Float pitch,
                                 boolean silent,
                                 boolean sendRotationPacket) {
        return attack(mc, target, yaw, pitch, silent, sendRotationPacket, false);
    }

    public static boolean attack(Minecraft mc,
                                 LivingEntity target,
                                 Float yaw,
                                 Float pitch,
                                 boolean silent,
                                 boolean sendRotationPacket,
                                 boolean keepSprint) {
        if (mc == null || mc.player == null || mc.gameMode == null || target == null) {
            return false;
        }

        LocalPlayer player = mc.player;

        boolean usingItem = player.isUsingItem();

        if (usingItem) {
            RubberHand rh = Modules.get(RubberHand.class);
            boolean rhEnabled = rh != null && rh.isEnabled();
            boolean allowFood = rhEnabled && rh.canAttackWhileEating();
            boolean allowShield = rhEnabled && rh.canAttackWhileShield();

            boolean usingShield =
                    player.getUseItem().is(Items.SHIELD) ||
                            player.getOffhandItem().is(Items.SHIELD);
            boolean usingFood = FoodUtil.isFood(player.getUseItem());

            if (!canAttackWhileUsingItem(usingFood, usingShield, rhEnabled, allowFood, allowShield)) {
                return false;
            }

            if (usingFood) {
                return performAttack(mc, player, target, true);
            }

            boolean usePressed = mc.options.keyUse.isDown();
            player.releaseUsingItem();
            mc.options.keyUse.setDown(false);
            boolean result = performAttack(mc, player, target, keepSprint);
            if (usePressed) {
                mc.options.keyUse.setDown(true);
            }
            return result;
        }

        AttributeSwap.QueueResult attributeSwapResult = AttributeSwap.queueAttackResult(target, keepSprint);
        if (attributeSwapResult == AttributeSwap.QueueResult.HANDLE) {
            return true;
        }
        if (attributeSwapResult == AttributeSwap.QueueResult.SUPPRESS) {
            return false;
        }

        return performAttack(mc, player, target, keepSprint);
    }

    /**
     * Pure multi-action policy: attacking while actively using an item is only legal
     * when RubberHand explicitly permits and handles release for that item category.
     */
    public static boolean canAttackWhileUsingItem(boolean usingFood,
                                                  boolean usingShield,
                                                  boolean rubberHandEnabled,
                                                  boolean allowFood,
                                                  boolean allowShield) {
        if (usingFood) {
            return rubberHandEnabled && allowFood;
        }
        if (usingShield) {
            return rubberHandEnabled && allowShield;
        }
        return false;
    }

    public static boolean attack(Minecraft mc,
                                 LivingEntity target,
                                 Float yaw,
                                 Float pitch,
                                 boolean silent,
                                 boolean sendRotationPacket,
                                 boolean resetSprint,
                                 boolean resumeSprint) {
        return attack(mc, target, yaw, pitch, silent, sendRotationPacket, false);
    }

    private static boolean performAttack(Minecraft mc,
                                         LocalPlayer player,
                                         LivingEntity target,
                                         boolean keepSprint) {
        if (!InventorySwap.INSTANCE.attackSlotReady()) return false;
        Criticals criticals = Modules.get(Criticals.class);
        if (criticals != null && criticals.isEnabled()) {
            criticals.beforeAttack(mc, player, target);
        }

        if (keepSprint) {
            if (!performKeepSprintAttack(mc, player, target)) {
                return false;
            }
        } else {
            mc.gameMode.attack(player, target);
        }

        swingMainHand(player);
        return true;
    }

    /**
     * Attack, miss and mining swing as vanilla 26.3 performs it: {@code LivingEntity.swing} only animates
     * locally, and the server learns about the arm swing from {@link ServerboundPunchPacket}. Skipping the
     * packet makes every attack look swing-less (Grim PacketOrderB, Vulcan BadPackets "No Swing").
     */
    public static void swingMainHand(LocalPlayer player) {
        if (player == null) return;
        player.swing(InteractionHand.MAIN_HAND, player.getItemInHand(InteractionHand.MAIN_HAND).getAttackAnimation(), false);
        if (player.connection != null) player.connection.send(ServerboundPunchPacket.INSTANCE);
    }

    public static boolean attackCurrentItem(Minecraft mc, LivingEntity target, boolean keepSprint) {
        if (mc == null || mc.player == null || mc.gameMode == null || target == null) {
            return false;
        }

        return performAttack(mc, mc.player, target, keepSprint);
    }

    private static boolean performKeepSprintAttack(Minecraft mc,
                                                   LocalPlayer player,
                                                   LivingEntity target) {
        if (mc.getConnection() == null) return false;
        if (mc.gameMode instanceof MultiPlayerGameModeAccessor accessor) {
            accessor.combatant$syncSelectedSlot();
        }

        notifyLocalAttack(target);
        mc.getConnection().send(new ServerboundAttackPacket(target.getId()));
        ResetAttackCooldown.resetAttackCooldown(player);
        return true;
    }

    private static void notifyLocalAttack(LivingEntity target) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && Events.BUS.hasListeners(AttackEntityEvent.class)) {
            Events.BUS.post(new AttackEntityEvent(player, target));
        }
        Hitbox hitbox = Modules.get(Hitbox.class);
        if (hitbox != null) {
            hitbox.markHit(target);
        }
        HitSounds hitSounds = Modules.get(HitSounds.class);
        if (hitSounds != null) {
            hitSounds.handleHit(target);
        }
        HitEffect hitEffect = Modules.get(HitEffect.class);
        if (hitEffect != null) {
            hitEffect.handleHit(target);
        }
        TargetHitFlashTracker.notifyHit(target);
        TargetManager.onAttack(target);
    }

    public static void sendRotationPacket(Minecraft mc,
                                          LocalPlayer player,
                                          float yaw,
                                          float pitch) {
        if (mc.getConnection() == null) return;
        mc.getConnection().send(new ServerboundMovePlayerPacket.PosRot(
                player.getX(),
                player.getY(),
                player.getZ(),
                yaw,
                pitch,
                player.onGround(),
                player.horizontalCollision
        ));
    }

    public static void setSprinting(Minecraft mc, LocalPlayer player, boolean sprinting) {
        if (player == null) return;
        if (player.isSprinting() != sprinting) {
            player.setSprinting(sprinting);
        }
        if (mc == null || mc.getConnection() == null) return;
        boolean wireSprinting = SprintController.INSTANCE.isWireServerSprinting();
        if (sprinting && !wireSprinting) {
            mc.getConnection().send(new ServerboundPlayerCommandPacket(
                    player,
                    ServerboundPlayerCommandPacket.Action.START_SPRINTING
            ));
            if (player instanceof LocalPlayerAccessor accessor) {
                accessor.combatant$setLastSprinting(true);
            }
        } else if (!sprinting && wireSprinting) {
            mc.getConnection().send(new ServerboundPlayerCommandPacket(
                    player,
                    ServerboundPlayerCommandPacket.Action.STOP_SPRINTING
            ));
            if (player instanceof LocalPlayerAccessor accessor) {
                accessor.combatant$setLastSprinting(false);
            }
        } else if (player instanceof LocalPlayerAccessor accessor) {
            accessor.combatant$setLastSprinting(wireSprinting);
        }
    }

    public static void sendStopSprinting(Minecraft mc, LocalPlayer player) {
        sendStopSprinting(mc, player, false);
    }

    public static void sendStopSprinting(Minecraft mc, LocalPlayer player, boolean force) {
        sendStopSprintingIfNeeded(mc, player);
    }

    public static boolean sendStopSprintingIfNeeded(Minecraft mc, LocalPlayer player) {
        if (player == null) return false;
        if (player instanceof LocalPlayerAccessor accessor) {
            accessor.combatant$setLastSprinting(false);
        }
        if (mc == null || mc.getConnection() == null) return false;
        if (!SprintController.INSTANCE.isWireServerSprinting()) return false;
        mc.getConnection().send(new ServerboundPlayerCommandPacket(
                player,
                ServerboundPlayerCommandPacket.Action.STOP_SPRINTING
        ));
        return true;
    }

}
