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

package combatant.client.features.module.modules.movement;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.CommonSetting;

import combatant.client.events.impl.*;
import combatant.client.util.screen.ClientScreen;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.Events;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.mixins.accessors.ClientboundAddEntityMotionPacketAccessor;
import combatant.client.mixins.accessors.ClientboundSetEntityMotionPacketAccessor;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationUtil;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.network.BacktrackController;
import combatant.client.util.network.BlinkManager;
import combatant.client.util.network.TransferOrigin;
import combatant.client.util.player.MovementUtil;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Velocity modes ported from LiquidBounce's ModuleVelocity.
 */
@ModuleInfo(
        id = "velocity",
        displayName = "Velocity",
        category = ModuleCategory.MOVEMENT, subcategory = ModuleSubcategory.RAGE,
        description = "module.velocity.description")
public final class Velocity extends Module {

    private static final double VULCAN_297_SAFE_HORIZONTAL_RATIO = 0.25;
    private static final double VULCAN_297_TINY_HORIZONTAL = 0.01;
    private static final double VULCAN_297_JUMP_LIKE_VERTICAL = 0.41999998688697815;
    private static final double VULCAN_297_PROTECTED_VERTICAL = 0.6;
    private static final int VULCAN_297_WIND_BURST_PENDING_TICKS = 8;
    private static final int VULCAN_297_WIND_BURST_PROTECT_TICKS = 12;
    private static final BooleanGroupValue.Member VULCAN_EXEMPT_LIQUID = BooleanGroupValue.Member.of("liquid", true);
    private static final BooleanGroupValue.Member VULCAN_EXEMPT_FROZEN = BooleanGroupValue.Member.of("frozen", true);
    private static final BooleanGroupValue.Member VULCAN_EXEMPT_FALL_DAMAGE = BooleanGroupValue.Member.of("fall_damage", true);
    private static final BooleanGroupValue.Member VULCAN_EXEMPT_WEB = BooleanGroupValue.Member.of("web", true);
    private static final BooleanGroupValue.Member VULCAN_EXEMPT_VOID = BooleanGroupValue.Member.of("void", true);
    private static final BooleanGroupValue.Member VULCAN_EXEMPT_SLOW_FALLING = BooleanGroupValue.Member.of("slow_falling", true);
    private static final BooleanGroupValue.Member VULCAN_EXEMPT_TRAPDOOR = BooleanGroupValue.Member.of("trapdoor", true);
    private static final BooleanGroupValue.Member VULCAN_EXEMPT_SOUL_SAND = BooleanGroupValue.Member.of("soul_sand", true);
    private static final BooleanGroupValue.Member VULCAN_EXEMPT_SLIME = BooleanGroupValue.Member.of("slime", true);
    private static final BooleanGroupValue.Member VULCAN_EXEMPT_FLIGHT = BooleanGroupValue.Member.of("flight", true);
    private static final BooleanGroupValue.Member VULCAN_EXEMPT_VEHICLE = BooleanGroupValue.Member.of("vehicle", true);
    private static final BooleanGroupValue.Member VULCAN_EXEMPT_ELYTRA = BooleanGroupValue.Member.of("elytra", true);
    private static final BooleanGroupValue.Member VULCAN_EXEMPT_FENCE = BooleanGroupValue.Member.of("fence", true);
    private static final BooleanGroupValue.Member VULCAN_EXEMPT_WALL = BooleanGroupValue.Member.of("wall", true);
    private static final BooleanGroupValue.Member VULCAN_EXEMPT_SWEET_BERRIES = BooleanGroupValue.Member.of("sweet_berries", true);
    private static final BooleanGroupValue.Member VULCAN_EXEMPT_NETHERITE_ARMOR = BooleanGroupValue.Member.of("netherite_armor", true);
    /*
     * The former base PacketEvent handler ran after every concrete PacketEvent subscriber.
     * -20003 stays below the lowest concrete handler priority (-20002, AttributeSwap) while
     * remaining above BlinkManager's relocated packet handlers (-20004).
     */
    private static final int PACKET_EVENT_PRIORITY = -20003;
    private final Minecraft mc = Minecraft.getInstance();
    @CommonSetting({"velocity_mode", "mode"}) @SettingId("velocity_mode") private final EnumValue<Mode> mode =
            new EnumValue<>("velocityMode", Mode.MODIFY, Mode.values());
    @SettingId("delay") private final NumberValue<Integer> delay = new NumberValue<Integer>("velocityDelay", 0, 0, 40).visibleWhen(this::supportsIncomingVelocity);
    @SettingId("pause_on_flag") private final NumberValue<Integer> pauseOnFlag = new NumberValue<Integer>("velocityPauseOnFlag", 0, 0, 20);
    @SettingId("modify_horizontal") private final NumberValue<Float> modifyHorizontal = new NumberValue<Float>("velocityModifyHorizontal", 0.0f, -1.0f, 1.0f).visibleWhen(() -> mode.get() == Mode.MODIFY);
    @SettingId("modify_vertical") private final NumberValue<Float> modifyVertical = new NumberValue<Float>("velocityModifyVertical", 0.0f, -1.0f, 1.0f).visibleWhen(() -> mode.get() == Mode.MODIFY);
    @SettingId("modify_motion_horizontal") private final NumberValue<Float> modifyMotionHorizontal = new NumberValue<Float>("velocityModifyMotionHorizontal", 0.0f, 0.0f, 1.0f).visibleWhen(() -> mode.get() == Mode.MODIFY);
    @SettingId("modify_motion_vertical") private final NumberValue<Float> modifyMotionVertical = new NumberValue<Float>("velocityModifyMotionVertical", 0.0f, 0.0f, 1.0f).visibleWhen(() -> mode.get() == Mode.MODIFY);
    @SettingId("modify_chance") private final NumberValue<Integer> modifyChance = new NumberValue<Integer>("velocityModifyChance", 100, 0, 100).visibleWhen(() -> mode.get() == Mode.MODIFY);
    @SettingId("modify_filter") private final EnumValue<Filter> modifyFilter = new EnumValue<>("velocityModifyFilter", Filter.ALWAYS, Filter.values()).visibleWhen(() -> mode.get() == Mode.MODIFY);
    @SettingId("modify_only_move") private final BooleanValue modifyOnlyMove = new BooleanValue("velocityModifyOnlyMove", false).visibleWhen(() -> mode.get() == Mode.MODIFY);
    @SettingId("modify_transaction_buffer") private final NumberValue<Integer> modifyTransactionBuffer = new NumberValue<Integer>("velocityModifyTransactionBuffer", 0, 0, 3).visibleWhen(() -> mode.get() == Mode.MODIFY);
    @SettingId("reversal_delay") private final NumberValue<Integer> reversalDelay = new NumberValue<Integer>("velocityReversalDelay", 2, 1, 5).visibleWhen(() -> mode.get() == Mode.REVERSAL);
    @SettingId("reversal_x_modifier") private final NumberValue<Float> reversalXModifier = new NumberValue<Float>("velocityReversalXModifier", 0.5f, 0.0f, 1.0f).visibleWhen(() -> mode.get() == Mode.REVERSAL);
    @SettingId("reversal_z_modifier") private final NumberValue<Float> reversalZModifier = new NumberValue<Float>("velocityReversalZModifier", 0.5f, 0.0f, 1.0f).visibleWhen(() -> mode.get() == Mode.REVERSAL);
    @SettingId("reversal_only_moving") private final BooleanValue reversalOnlyMoving = new BooleanValue("velocityReversalOnlyMoving", false).visibleWhen(() -> mode.get() == Mode.REVERSAL);
    @SettingId("strafe_delay") private final NumberValue<Integer> strafeDelay = new NumberValue<Integer>("velocityStrafeDelay", 2, 0, 10).visibleWhen(() -> mode.get() == Mode.STRAFE);
    @SettingId("strafe_strength") private final NumberValue<Float> strafeStrength = new NumberValue<Float>("velocityStrafeStrength", 1.0f, 0.1f, 2.0f).visibleWhen(() -> mode.get() == Mode.STRAFE);
    @SettingId("strafe_until_ground") private final BooleanValue strafeUntilGround = new BooleanValue("velocityStrafeUntilGround", false).visibleWhen(() -> mode.get() == Mode.STRAFE);
    @SettingId("jump_reset_chance") private final NumberValue<Float> jumpResetChance = new NumberValue<Float>("velocityJumpResetChance", 100.0f, 0.0f, 100.0f).visibleWhen(() -> mode.get() == Mode.JUMP_RESET);
    @SettingId("jump_reset_by_hits") private final BooleanValue jumpResetByHits = new BooleanValue("velocityJumpResetByHits", false).visibleWhen(() -> mode.get() == Mode.JUMP_RESET);
    @SettingId("jump_reset_hits") private final NumberValue<Integer> jumpResetHits = new NumberValue<Integer>("velocityJumpResetHits", 2, 0, 10).visibleWhen(() -> mode.get() == Mode.JUMP_RESET);
    @SettingId("jump_reset_by_delay") private final BooleanValue jumpResetByDelay = new BooleanValue("velocityJumpResetByDelay", true).visibleWhen(() -> mode.get() == Mode.JUMP_RESET);
    @SettingId("jump_reset_ticks") private final NumberValue<Integer> jumpResetTicks = new NumberValue<Integer>("velocityJumpResetTicks", 2, 0, 20).visibleWhen(() -> mode.get() == Mode.JUMP_RESET);
    @SettingId("lag_time") private final NumberValue<Integer> lagTime = new NumberValue<Integer>("velocityLagTime", 5, 1, 20).visibleWhen(() -> mode.get() == Mode.LAG);
    @SettingId("lag_jump_reset") private final BooleanValue lagJumpReset = new BooleanValue("velocityLagJumpReset", false).visibleWhen(() -> mode.get() == Mode.LAG);
    @SettingId("dexland_h_reduce") private final NumberValue<Float> dexlandHReduce = new NumberValue<Float>("velocityDexlandHReduce", 0.3f, 0.0f, 1.0f).visibleWhen(() -> mode.get() == Mode.DEXLAND);
    @SettingId("dexland_attacks_to_work") private final NumberValue<Integer> dexlandAttacksToWork = new NumberValue<Integer>("velocityDexlandAttacksToWork", 4, 1, 10).visibleWhen(() -> mode.get() == Mode.DEXLAND);
    @SettingId("aac_reduce") private final NumberValue<Float> aacReduce = new NumberValue<Float>("velocityAACReduce", 0.62f, 0.0f, 1.0f).visibleWhen(() -> mode.get() == Mode.AAC_442);
    @SettingId("intave_reduce_on_attack") private final BooleanValue intaveReduceOnAttack = new BooleanValue("velocityIntaveReduceOnAttack", true).visibleWhen(() -> mode.get() == Mode.INTAVE);
    @SettingId("intave_reduce_factor") private final NumberValue<Float> intaveReduceFactor = new NumberValue<Float>("velocityIntaveReduceFactor", 0.6f, 0.6f, 1.0f).visibleWhen(() -> mode.get() == Mode.INTAVE);
    @SettingId("intave_hurt_time_min") private final NumberValue<Integer> intaveHurtTimeMin = new NumberValue<Integer>("velocityIntaveHurtTimeMin", 5, 1, 10).visibleWhen(() -> mode.get() == Mode.INTAVE);
    @SettingId("intave_hurt_time_max") private final NumberValue<Integer> intaveHurtTimeMax = new NumberValue<Integer>("velocityIntaveHurtTimeMax", 7, 1, 10).visibleWhen(() -> mode.get() == Mode.INTAVE);
    @SettingId("intave_last_attack_time") private final NumberValue<Integer> intaveLastAttackTime = new NumberValue<Integer>("velocityIntaveLastAttackTime", 2000, 1, 10000).visibleWhen(() -> mode.get() == Mode.INTAVE);
    @SettingId("intave_jump_reset") private final BooleanValue intaveJumpReset = new BooleanValue("velocityIntaveJumpReset", true).visibleWhen(() -> mode.get() == Mode.INTAVE);
    @SettingId("intave_jump_chance") private final NumberValue<Float> intaveJumpChance = new NumberValue<Float>("velocityIntaveJumpChance", 50.0f, 0.0f, 100.0f).visibleWhen(() -> mode.get() == Mode.INTAVE);
    @SettingId("intave_randomize") private final BooleanValue intaveRandomize = new BooleanValue("velocityIntaveRandomize", false).visibleWhen(() -> mode.get() == Mode.INTAVE);
    @SettingId("intave_random_delay_ticks") private final NumberValue<Integer> intaveRandomDelayTicks = new NumberValue<Integer>("velocityIntaveRandomDelayTicks", 5, 0, 10).visibleWhen(() -> mode.get() == Mode.INTAVE);
    @SettingId("vulcan297_exempt_ratio") private final NumberValue<Float> vulcan297ExemptRatio = new NumberValue<Float>("velocityVulcan297ExemptRatio", 0.0f, 0.0f, 1.0f).visibleWhen(this::isVulcan297Mode);
    @SettingId("vulcan297_exempts") private final BooleanGroupValue vulcan297Exempts = new BooleanGroupValue("velocityVulcan297Exempts", vulcan297ExemptDefaults()).visibleWhen(this::isVulcan297Mode);
    private final DelayedMotion delayedPackets = new DelayedMotion();
    private Connection delayedConnection;
    private int pause;
    private int transactionBuffer;
    private boolean reversalHandlingVelocity;
    private int reversalVelocityTicks;
    private int strafeTicks = -1;
    private boolean strafeApplyUntilGround;
    private int jumpLimitUntilJump;
    private boolean jumpResetFallDamage;
    private boolean lagShouldLag;
    private int lagTicks;
    private int lagShouldJumpTicks;
    private boolean hypixelAbsorbedVelocity;
    private long dexlandLastAttackTime;
    private int dexlandCount;
    private boolean grim2371CancelNextVelocity;
    private boolean grim2371Delay;
    private boolean grim2371NeedClick;
    private boolean grim2371WaitForPing;
    private boolean grim2371WaitForUpdate;
    private boolean grim2371ShouldSkip;
    private BlockHitResult grim2371HitResult;
    private int grim2371FreezeTicks;
    private boolean grim2344CanCancel;
    private long intaveLastAttack;
    private boolean intaveFallDamage;
    private int intaveCurrentDelay;
    private int intaveDelayCounter;
    private int vulcan297WindBurstPendingTicks;
    private int vulcan297WindBurstProtectTicks;
    private int grim2371DelayTicks;
    private static final int GRIM_2371_MAX_DELAY_TICKS = 5;

    private static List<BooleanGroupValue.Member> vulcan297ExemptDefaults() {
        return List.of(VULCAN_EXEMPT_LIQUID, VULCAN_EXEMPT_FROZEN, VULCAN_EXEMPT_FALL_DAMAGE, VULCAN_EXEMPT_WEB, VULCAN_EXEMPT_VOID, VULCAN_EXEMPT_SLOW_FALLING, VULCAN_EXEMPT_TRAPDOOR, VULCAN_EXEMPT_SOUL_SAND, VULCAN_EXEMPT_SLIME, VULCAN_EXEMPT_FLIGHT, VULCAN_EXEMPT_VEHICLE, VULCAN_EXEMPT_ELYTRA, VULCAN_EXEMPT_FENCE, VULCAN_EXEMPT_WALL, VULCAN_EXEMPT_SWEET_BERRIES, VULCAN_EXEMPT_NETHERITE_ARMOR);
    }

    /** True while this module is actively holding incoming packets in the shared BlinkManager queue. */
    public boolean isHoldingIncoming() {
        return isEnabled() && (lagShouldLag || (grim2371Delay && !grim2371WaitForUpdate));
    }

    @Override
    public void onEnable() {
        resetState();
    }

    @Override
    public void onDisable() {
        boolean wasHoldingIncoming = lagShouldLag || (grim2371Delay && !grim2371WaitForUpdate);
        if (wasHoldingIncoming && !BacktrackController.INSTANCE.isHoldingIncoming()) {
            BlinkManager.INSTANCE.flush(TransferOrigin.INCOMING);
        }
        drainDelayedPackets(true);
        resetState();
    }

    @EventHandler(priority = Integer.MAX_VALUE)
    private void onWorldChange(WorldChangeEvent event) {
        resetState();
    }

    @EventHandler(priority = PACKET_EVENT_PRIORITY)
    private void onPacketSend(PacketEvent.Send event) {
        onPacketEvent(event);
    }

    @EventHandler(priority = PACKET_EVENT_PRIORITY)
    private void onPacketReceive(PacketEvent.Receive event) {
        onPacketEvent(event);
    }

    @EventHandler(priority = PACKET_EVENT_PRIORITY)
    private void onPacketSendPost(PacketEvent.SendPost event) {
        if (!isEnabled() || pause > 0 || player() == null) return;
        if (mode.get() == Mode.VULCAN_297 && event.getPacket() instanceof ServerboundPunchPacket
                && isVulcan297MaceSwing(player())) {
            armVulcan297MaceVelocityWindow();
        }
    }

    @EventHandler(priority = PACKET_EVENT_PRIORITY)
    private void onPacketReceivePost(PacketEvent.ReceivePost event) {
        // Strafe needs the velocity vanilla actually installed. All packet mutation,
        // cancellation and transaction accounting belongs to the pre-event only.
        if (!isEnabled() || pause > 0 || mode.get() != Mode.STRAFE
                || !isLocalPlayerVelocity(event.getPacket())) return;
        strafeTicks = strafeDelay.get();
        if (strafeTicks == 0) {
            strafeTicks = -1;
            applyStrafe(player());
        }
    }

    private void onPacketEvent(PacketEvent event) {
        if (event.isCancelled() || !isEnabled() || player() == null) return;

        Packet<?> packet = event.getPacket();
        if (packet instanceof ClientboundRespawnPacket) {
            // Same-dimension respawn can replace the player without replacing the level.
            resetState();
            return;
        }
        if (packet instanceof ClientboundPlayerPositionPacket) {
            // A relative correction may depend on the preceding motion. Deliver it in order
            // without arming another response, then abandon all pre-correction state.
            pause = 1;
            try {
                drainDelayedPackets(true);
            } finally {
                resetState();
                pause = pauseOnFlag.get();
            }
            return;
        }
        if (pause > 0) return;
        if (event.isOriginal() && event instanceof PacketEvent.Receive && isLocalPlayerVelocity(packet)) {
            Connection current = mc.getConnection() != null ? mc.getConnection().getConnection() : null;
            if (current != delayedConnection) {
                delayedPackets.clear();
                delayedConnection = null;
            }
            int ticks = supportsIncomingVelocity() ? delay.get() : 0;
            if (current != null && (ticks > 0 || !delayedPackets.isEmpty())) {
                delayedConnection = current;
                delayedPackets.add(packet, ticks);
                event.cancel();
                return;
            }
        }

        switch (mode.get()) {
            case MODIFY -> handleModify(event, packet);
            case REVERSAL -> handleReversal(event, packet);
            case JUMP_RESET -> handleJumpResetPacket(packet);
            case LAG -> handleLagPacket(packet);
            case HYPIXEL -> handleHypixel(event, packet);
            case BLOCKSMC -> handleBlocksMc(event, packet);
            case GRIM_2371 -> handleGrim2371Packet(event, packet);
            case GRIM_2344 -> handleGrim2344(event, packet);
            case INTAVE -> handleIntavePacket(packet);
            case VULCAN_297 -> handleVulcan297(event, packet);
            default -> {
            }
        }

    }

    @EventHandler
    private void onBlinkPacket(BlinkPacketEvent event) {
        if (!isEnabled() || player() == null) return;

        if (mode.get() == Mode.LAG
                && lagShouldLag
                && event.getOrigin() == TransferOrigin.INCOMING
                && !(event.getPacket() instanceof ClientboundPingPacket)
                && !(event.getPacket() instanceof ClientboundKeepAlivePacket)) {
            event.setAction(BlinkManager.Action.QUEUE);
            return;
        }

        if (mode.get() == Mode.GRIM_2371
                && !grim2371WaitForUpdate
                && grim2371Delay
                && event.getOrigin() == TransferOrigin.INCOMING
                && !(event.getPacket() instanceof ClientboundPingPacket)
                && !(event.getPacket() instanceof ClientboundKeepAlivePacket)) {
            event.setAction(BlinkManager.Action.QUEUE);
        }
    }

    @EventHandler
    private void onTick(GameTickEvent event) {
        if (!isEnabled()) return;

        if (pause > 0) pause--;
        delayedPackets.tick();
        drainDelayedPackets(false);

        LocalPlayer player = player();
        if (player == null) return;

        switch (mode.get()) {
            case REVERSAL -> tickReversal(player);
            case STRAFE -> tickStrafe(player);
            case LAG -> tickLag(player);
            case HYPIXEL -> {
                if (player.onGround()) hypixelAbsorbedVelocity = false;
            }
            case HYLEX -> tickHylex(player);
            case GRIM_2371 -> tickGrim2371(player);
            case AAC_442 -> {
                if (player.hurtTime > 0 && !player.onGround()) {
                    multiplyHorizontal(player, aacReduce.get());
                }
            }
            default -> {
            }
        }

        if (vulcan297WindBurstProtectTicks > 0) {
            vulcan297WindBurstProtectTicks--;
        }
        if (vulcan297WindBurstPendingTicks > 0) {
            vulcan297WindBurstPendingTicks--;
        }
    }

    @EventHandler
    private void onMovementInput(MovementInputEvent event) {
        if (!isEnabled() || player() == null) return;

        if (mode.get() == Mode.JUMP_RESET) {
            handleJumpResetInput(event, player());
        } else if (mode.get() == Mode.LAG) {
            if (lagJumpReset.get() && lagShouldJumpTicks > 0 && player().onGround() && player().isSprinting()) {
                event.setJump(true);
                lagShouldJumpTicks = 0;
            }
        } else if (mode.get() == Mode.INTAVE) {
            handleIntaveJumpReset(event, player());
        }
    }

    @EventHandler
    private void onMove(PlayerMoveEvent event) {
        if (!isEnabled() || mode.get() != Mode.STRAFE || !strafeApplyUntilGround || player() == null) return;

        if (player().onGround()) {
            strafeApplyUntilGround = false;
            return;
        }

        event.setMovement(withStrafe(event.getMovement(), strafeStrength.get()));
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (!isEnabled() || player() == null) return;

        if (mode.get() == Mode.DEXLAND) {
            long now = System.currentTimeMillis();
            if (player().hurtTime > 0
                    && ++dexlandCount % dexlandAttacksToWork.get() == 0
                    && now - dexlandLastAttackTime <= 8000L) {
                multiplyHorizontal(player(), dexlandHReduce.get());
            }
            dexlandLastAttackTime = now;
        } else if (mode.get() == Mode.HYLEX) {
            handleHylexAttack(player());
        } else if (mode.get() == Mode.INTAVE && intaveReduceOnAttack.get()) {
            long now = System.currentTimeMillis();
            int min = Math.min(intaveHurtTimeMin.get(), intaveHurtTimeMax.get());
            int max = Math.max(intaveHurtTimeMin.get(), intaveHurtTimeMax.get());
            if (player().hurtTime >= min && player().hurtTime <= max && now - intaveLastAttack <= intaveLastAttackTime.get()) {
                multiplyHorizontal(player(), intaveReduceFactor.get());
            }
            intaveLastAttack = now;
        } else if (mode.get() == Mode.VULCAN_297 && isVulcan297WindBurstMaceAttack(event, player())) {
            armVulcan297MaceVelocityWindow();
        }
    }

    private void handleModify(PacketEvent event, Packet<?> packet) {
        if (packet instanceof ClientboundSetEntityMotionPacket velocity && velocity.id() == player().getId()) {
            if (!shouldModifyVelocity()) return;

            if (modifyHorizontal.get() == 0.0f && modifyVertical.get() == 0.0f) {
                event.cancel();
                return;
            }

            Vec3 packetVelocity = velocity.movement();
            Vec3 currentVelocity = player().getDeltaMovement();
            ((ClientboundSetEntityMotionPacketAccessor) (Object) velocity).combatant$setVelocity(
                    modifyVelocityVector(packetVelocity, currentVelocity));
            transactionBuffer += modifyTransactionBuffer.get();
            return;
        }

        if (packet instanceof ClientboundAddEntityMotionPacket motion && motion.id() == player().getId()) {
            if (!shouldModifyVelocity()) return;

            Vec3 impulse = motion.impulse();
            if (impulse == null) return;
            if (modifyHorizontal.get() == 0.0f && modifyVertical.get() == 0.0f) {
                ((ClientboundAddEntityMotionPacketAccessor) (Object) motion).combatant$setImpulse(Vec3.ZERO);
                transactionBuffer += modifyTransactionBuffer.get();
                return;
            }
            ((ClientboundAddEntityMotionPacketAccessor) (Object) motion).combatant$setImpulse(
                    modifyVelocityVector(impulse, player().getDeltaMovement()));
            transactionBuffer += modifyTransactionBuffer.get();
            return;
        }

        if (packet instanceof ServerboundPongPacket && transactionBuffer > 0) {
            event.cancel();
            transactionBuffer--;
        }
    }

    private boolean shouldModifyVelocity() {
        if (modifyChance.get() != 100 && ThreadLocalRandom.current().nextInt(100) > modifyChance.get()) return false;
        if (modifyOnlyMove.get() && !isMoving()) return false;

        return switch (modifyFilter.get()) {
            case ALWAYS -> true;
            case ON_GROUND -> player().onGround();
            case IN_AIR -> !player().onGround();
        };
    }

    private Vec3 modifyVelocityVector(Vec3 packetVelocity, Vec3 currentVelocity) {
        return modifyVelocityVector(packetVelocity, currentVelocity,
                modifyHorizontal.get(), modifyVertical.get(),
                modifyMotionHorizontal.get(), modifyMotionVertical.get());
    }

    static Vec3 modifyVelocityVector(Vec3 packetVelocity, Vec3 currentVelocity,
                                     double horizontal, double vertical,
                                     double motionHorizontal, double motionVertical) {
        double x = horizontal != 0.0
                ? packetVelocity.x * horizontal
                : currentVelocity.x * motionHorizontal;
        double y = vertical != 0.0
                ? packetVelocity.y * vertical
                : currentVelocity.y * motionVertical;
        double z = horizontal != 0.0
                ? packetVelocity.z * horizontal
                : currentVelocity.z * motionHorizontal;
        return new Vec3(x, y, z);
    }

    private void handleReversal(PacketEvent event, Packet<?> packet) {
        if (!isLocalPlayerVelocity(packet)) return;
        if (reversalOnlyMoving.get() && !isMoving()) return;

        reversalVelocityTicks = 0;
        reversalHandlingVelocity = true;
    }

    private void tickReversal(LocalPlayer player) {
        if (!reversalHandlingVelocity) return;

        Vec3 velocity = player.getDeltaMovement();
        if (velocity.lengthSqr() == 0.0) {
            reversalHandlingVelocity = false;
            reversalVelocityTicks = 0;
            return;
        }

        if (reversalVelocityTicks++ >= reversalDelay.get()) {
            player.setDeltaMovement(
                    velocity.x * -reversalXModifier.get(),
                    velocity.y,
                    velocity.z * -reversalZModifier.get()
            );
            reversalHandlingVelocity = false;
            reversalVelocityTicks = 0;
        }
    }

    private void tickStrafe(LocalPlayer player) {
        if (strafeTicks < 0) return;

        if (strafeTicks-- <= 0) {
            applyStrafe(player);
            strafeTicks = -1;
        }
    }

    private void applyStrafe(LocalPlayer player) {
        if (player == null) return;

        player.setDeltaMovement(withStrafe(player.getDeltaMovement(), strafeStrength.get()));
        if (strafeUntilGround.get()) {
            strafeApplyUntilGround = true;
        }
    }

    private Vec3 withStrafe(Vec3 currentVelocity, double strength) {
        return MovementUtil.withStrafe(
                currentVelocity,
                movementInput(),
                movementYaw(),
                horizontalSpeed(currentVelocity) * strength,
                1.0
        );
    }

    private void handleJumpResetPacket(Packet<?> packet) {
        if (packet instanceof ClientboundSetEntityMotionPacket(int id, Vec3 v) && id == player().getId()) {
            jumpResetFallDamage = v.x == 0.0 && v.z == 0.0 && v.y < 0.0;
        }
    }

    private void handleJumpResetInput(MovementInputEvent event, LocalPlayer player) {
        if (player.hurtTime != 9
                || !player.onGround()
                || !player.isSprinting()
                || jumpResetFallDamage
                || !jumpResetCooldownOver()
                || !rollChance(jumpResetChance.get())) {
            updateJumpResetLimit(player);
            return;
        }

        event.setJump(true);
        jumpLimitUntilJump = 0;
    }

    private boolean jumpResetCooldownOver() {
        if (jumpResetByHits.get()) return jumpLimitUntilJump >= jumpResetHits.get();
        if (jumpResetByDelay.get()) return jumpLimitUntilJump >= jumpResetTicks.get();
        return true;
    }

    private void updateJumpResetLimit(LocalPlayer player) {
        if (jumpResetByHits.get()) {
            if (player.hurtTime == 9) jumpLimitUntilJump++;
        } else {
            jumpLimitUntilJump++;
        }
    }

    private void handleLagPacket(Packet<?> packet) {
        if (packet instanceof ClientboundSetEntityMotionPacket velocity && velocity.id() == player().getId()) {
            lagShouldLag = true;
            lagTicks = lagTime.get();
        }
    }

    private void tickLag(LocalPlayer player) {
        if (lagShouldLag && --lagTicks <= 0) {
            lagShouldLag = false;
            lagTicks = 0;
            BlinkManager.INSTANCE.flush(TransferOrigin.INCOMING);
            lagShouldJumpTicks = 2;
        }
        if (lagShouldJumpTicks > 0) {
            lagShouldJumpTicks--;
        }
    }

    private void handleHypixel(PacketEvent event, Packet<?> packet) {
        if (!(packet instanceof ClientboundSetEntityMotionPacket velocity) || velocity.id() != player().getId()) return;

        if (!player().onGround() && !hypixelAbsorbedVelocity) {
            event.cancel();
            hypixelAbsorbedVelocity = true;
            return;
        }

        Vec3 current = player().getDeltaMovement();
        Vec3 packetVelocity = velocity.movement();
        ((ClientboundSetEntityMotionPacketAccessor) (Object) velocity).combatant$setVelocity(new Vec3(current.x, packetVelocity.y, current.z));
    }

    private void handleBlocksMc(PacketEvent event, Packet<?> packet) {
        if (!isLocalPlayerVelocity(packet)) return;

        event.cancel();
        for (Input flicker : sneakFlickerSequence(localInputSnapshot())) {
            sendInput(flicker);
        }
    }

    static Input[] sneakFlickerSequence(Input current) {
        Input base = current != null
                ? current
                : new Input(false, false, false, false, false, false, false);
        Input toggled = new Input(
                base.forward(),
                base.backward(),
                base.left(),
                base.right(),
                base.jump(),
                !base.shift(),
                base.sprint()
        );
        return new Input[]{toggled, base};
    }

    private void handleHylexAttack(LocalPlayer player) {
        if (!isMoving() || !player.isSprinting()) return;

        switch (player.hurtTime) {
            case 9 -> multiplyHorizontal(player, 0.8);
            case 8 -> multiplyHorizontal(player, 0.11);
            case 7 -> multiplyHorizontal(player, 0.4);
            case 4 -> multiplyHorizontal(player, 0.37);
            default -> {
            }
        }
    }

    private void tickHylex(LocalPlayer player) {
        if (player.hurtTime > 5 && player.onGround()) {
            player.jumpFromGround();
        }
    }

    private void handleGrim2371Packet(PacketEvent event, Packet<?> packet) {
        if (event.isCancelled()) return;
        if (packet instanceof ServerboundAttackPacket || packet instanceof ServerboundInteractPacket || packet instanceof ServerboundUseItemOnPacket) {
            grim2371ShouldSkip = true;
        } else if (packet instanceof ServerboundMovePlayerPacket move && move.hasPosition() && grim2371WaitForUpdate) {
            event.cancel();
            return;
        } else if (packet instanceof ServerboundPongPacket && grim2371WaitForPing) {
            grim2371WaitForUpdate = false;
            grim2371WaitForPing = false;
        }

        if (packet instanceof ClientboundBlockUpdatePacket block
                && grim2371WaitForUpdate
                && block.getPos().equals(player().blockPosition())) {
            grim2371WaitForPing = true;
            grim2371NeedClick = false;
        }

        if (event.isCancelled() || grim2371WaitForUpdate || grim2371Delay) return;

        if (isLocalPlayerDamage(packet)) {
            grim2371CancelNextVelocity = true;
        } else if (grim2371CancelNextVelocity && isLocalPlayerVelocity(packet)) {
            event.cancel();
            grim2371Delay = true;
            grim2371CancelNextVelocity = false;
            grim2371NeedClick = true;
        }
    }

    private void tickGrim2371(LocalPlayer player) {
        if (grim2371NeedClick && !grim2371ShouldSkip && !player.isUsingItem()) {
            grim2371HitResult = traceDownToPlayerBlock(player);
        }

        if (grim2371HitResult != null) {
            grim2371Delay = false;
            grim2371DelayTicks = 0;
            BlinkManager.INSTANCE.flush(TransferOrigin.INCOMING);

            if (mc.gameMode != null) {
                BlockInteractionPipeline.INSTANCE.useOnBlock(
                        this,
                        player,
                        InteractionHand.MAIN_HAND,
                        -1,
                        0,
                        grim2371HitResult,
                        true
                );
            }

            sendGrim2371Rotation(player);
            grim2371FreezeTicks = 0;
            grim2371WaitForUpdate = true;
            grim2371HitResult = null;
            grim2371NeedClick = false;
        } else if (grim2371Delay) {
            if (++grim2371DelayTicks > GRIM_2371_MAX_DELAY_TICKS) {
                grim2371Delay = false;
                grim2371DelayTicks = 0;
                grim2371NeedClick = false;
                BlinkManager.INSTANCE.flush(TransferOrigin.INCOMING);
            }
        } else {
            grim2371DelayTicks = 0;
        }

        if (grim2371WaitForUpdate && ++grim2371FreezeTicks > 20) {
            grim2371WaitForUpdate = false;
            grim2371WaitForPing = false;
            grim2371NeedClick = false;
        }

        grim2371ShouldSkip = false;
    }

    private void handleGrim2344(PacketEvent event, Packet<?> packet) {
        if (isLocalPlayerDamage(packet)) {
            grim2344CanCancel = true;
        }

        if (isLocalPlayerVelocity(packet) && grim2344CanCancel) {
            event.cancel();
            sendFullMovePacket(player());
            sendStopDestroyBlock(player());
            grim2344CanCancel = false;
        }
    }

    private void handleIntavePacket(Packet<?> packet) {
        if (packet instanceof ClientboundSetEntityMotionPacket(int id, Vec3 v) && id == player().getId()) {
            intaveFallDamage = v.x == 0.0 && v.z == 0.0 && v.y < 0.0;
        }
    }

    private void handleIntaveJumpReset(MovementInputEvent event, LocalPlayer player) {
        if (!intaveJumpReset.get()) return;

        boolean shouldJump = rollChance(intaveJumpChance.get()) && player.hurtTime > 5 && !intaveFallDamage;
        boolean canJump = player.onGround() && !(ClientScreen.current() instanceof InventoryScreen);

        if (intaveRandomize.get()) {
            intaveDelayCounter++;
            if (intaveDelayCounter >= intaveCurrentDelay) {
                if (shouldJump && canJump) event.setJump(true);
                intaveDelayCounter = 0;
                intaveCurrentDelay = ThreadLocalRandom.current().nextInt(intaveRandomDelayTicks.get() + 1);
            }
        } else if (shouldJump && canJump) {
            event.setJump(true);
        }
    }

    private void handleVulcan297(PacketEvent event, Packet<?> packet) {
        LocalPlayer player = player();
        if (player == null) return;

        if (packet instanceof ClientboundSetEntityMotionPacket velocity && velocity.id() == player.getId()) {
            if (vulcan297WindBurstProtectTicks > 0) {
                return;
            }

            Vec3 modified = getVulcan297Velocity(player, velocity.movement());
            if (isZeroVelocity(modified)) {
                event.cancel();
                return;
            }

            ((ClientboundSetEntityMotionPacketAccessor) (Object) velocity).combatant$setVelocity(modified);
            return;
        }

        if (packet instanceof ClientboundAddEntityMotionPacket motion && motion.id() == player.getId()) {
            if (vulcan297WindBurstPendingTicks > 0) {
                vulcan297WindBurstPendingTicks = 0;
                vulcan297WindBurstProtectTicks = VULCAN_297_WIND_BURST_PROTECT_TICKS;
            }
        }
    }

    private void armVulcan297MaceVelocityWindow() {
        vulcan297WindBurstPendingTicks = Math.max(vulcan297WindBurstPendingTicks, VULCAN_297_WIND_BURST_PENDING_TICKS);
        vulcan297WindBurstProtectTicks = Math.max(vulcan297WindBurstProtectTicks, VULCAN_297_WIND_BURST_PROTECT_TICKS);
    }

    private boolean isVulcan297MaceSwing(LocalPlayer player) {
        ItemStack stack = player.getMainHandItem();
        return isVulcan297WindBurstMace(
                stack.is(Items.MACE),
                getEnchantmentLevel(Enchantments.WIND_BURST, stack),
                (float) player.fallDistance,
                player.isFallFlying()
        );
    }

    private boolean isVulcan297WindBurstMaceAttack(AttackEntityEvent event, LocalPlayer player) {
        if (event.getPlayer() != player) {
            return false;
        }

        ItemStack stack = player.getMainHandItem();
        return isVulcan297WindBurstMace(
                stack.is(Items.MACE),
                getEnchantmentLevel(Enchantments.WIND_BURST, stack),
                (float) player.fallDistance,
                player.isFallFlying()
        );
    }

    static boolean isVulcan297WindBurstMace(boolean mainHandMace, int windBurstLevel,
                                            float fallDistance, boolean fallFlying) {
        return mainHandMace && windBurstLevel > 0 && fallDistance >= 1.5f && !fallFlying;
    }

    private int getEnchantmentLevel(ResourceKey<Enchantment> key, ItemStack stack) {
        Holder<Enchantment> entry = getEnchantmentEntry(key);
        return entry == null ? 0 : EnchantmentHelper.getItemEnchantmentLevel(entry, stack);
    }

    private Holder<Enchantment> getEnchantmentEntry(ResourceKey<Enchantment> key) {
        if (mc.level == null) return null;
        Registry<Enchantment> registry = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        Enchantment enchantment = registry.getValue(key);
        return enchantment != null ? registry.wrapAsHolder(enchantment) : null;
    }

    private Vec3 getVulcan297Velocity(LocalPlayer player, Vec3 velocity) {
        double horizontal = horizontalSpeed(velocity);
        boolean typeAExempt = isVulcan297TypeAExempt(player);
        boolean typeBExempt = isVulcan297TypeBExempt(player);

        if (!typeAExempt && shouldPreserveVulcan297EntityImpulse(velocity)) {
            return velocity;
        }

        double exemptRatio = vulcan297ExemptRatio.get();
        double horizontalFactor = typeBExempt ? exemptRatio : VULCAN_297_SAFE_HORIZONTAL_RATIO;
        double verticalFactor = typeAExempt ? exemptRatio : velocity.y > 0.0 ? 1.0 : 0.0;

        if (!typeBExempt && horizontal < VULCAN_297_TINY_HORIZONTAL && velocity.y <= VULCAN_297_JUMP_LIKE_VERTICAL) {
            horizontalFactor = 0.0;
        }

        return applyVulcan297Budget(velocity, horizontalFactor, verticalFactor);
    }

    private Vec3 applyVulcan297Budget(Vec3 velocity, double horizontalFactor, double verticalFactor) {
        return new Vec3(
                velocity.x * horizontalFactor,
                velocity.y * verticalFactor,
                velocity.z * horizontalFactor
        );
    }

    private boolean shouldPreserveVulcan297EntityImpulse(Vec3 velocity) {
        double horizontal = horizontalSpeed(velocity);

        if (velocity.y >= VULCAN_297_PROTECTED_VERTICAL) {
            return true;
        }

        return velocity.y > VULCAN_297_JUMP_LIKE_VERTICAL && horizontal >= VULCAN_297_SAFE_HORIZONTAL_RATIO;
    }

    private boolean isVulcan297TypeAExempt(LocalPlayer player) {
        return isVulcan297SharedExempt(player)
                || getVulcan297BlockExempt(player);
    }

    private boolean isVulcan297TypeBExempt(LocalPlayer player) {
        return isVulcan297SharedExempt(player)
                || getVulcan297BlockExempt(player)
                || vulcan297Exempts.get(VULCAN_EXEMPT_NETHERITE_ARMOR) && hasVulcan297NetheriteArmor(player);
    }

    private boolean isVulcan297SharedExempt(LocalPlayer player) {
        if (vulcan297Exempts.get(VULCAN_EXEMPT_VEHICLE) && player.isPassenger()) return true;
        if (vulcan297Exempts.get(VULCAN_EXEMPT_ELYTRA) && player.isFallFlying()) return true;
        if (vulcan297Exempts.get(VULCAN_EXEMPT_LIQUID) && (player.isInWater()
                || player.isUnderWater()
                || player.isInLava()
                || player.isSwimming())) {
            return true;
        }
        if (vulcan297Exempts.get(VULCAN_EXEMPT_FROZEN) && player.isFullyFrozen()) return true;
        if (vulcan297Exempts.get(VULCAN_EXEMPT_FLIGHT) && player.getAbilities().flying) return true;
        if (vulcan297Exempts.get(VULCAN_EXEMPT_FALL_DAMAGE) && player.fallDistance > 3.0f) return true;
        if (vulcan297Exempts.get(VULCAN_EXEMPT_VOID) && isBelowWorld(player)) return true;
        return vulcan297Exempts.get(VULCAN_EXEMPT_SLOW_FALLING) && player.hasEffect(MobEffects.SLOW_FALLING);
    }

    private boolean isBelowWorld(LocalPlayer player) {
        return mc.level != null && player.getY() < mc.level.getMinY();
    }

    private boolean getVulcan297BlockExempt(LocalPlayer player) {
        if (mc.level == null) {
            return false;
        }

        BlockPos feet = player.blockPosition();
        return isVulcan297ExemptBlock(mc.level.getBlockState(feet).getBlock())
                || isVulcan297ExemptBlock(mc.level.getBlockState(feet.below()).getBlock());
    }

    private boolean isVulcan297ExemptBlock(Block block) {
        return vulcan297Exempts.get(VULCAN_EXEMPT_WEB) && (block == Blocks.COBWEB || block == Blocks.POWDER_SNOW)
                || vulcan297Exempts.get(VULCAN_EXEMPT_SOUL_SAND) && block == Blocks.SOUL_SAND
                || vulcan297Exempts.get(VULCAN_EXEMPT_SLIME) && block == Blocks.SLIME_BLOCK
                || vulcan297Exempts.get(VULCAN_EXEMPT_SWEET_BERRIES) && block == Blocks.SWEET_BERRY_BUSH
                || vulcan297Exempts.get(VULCAN_EXEMPT_TRAPDOOR) && block instanceof TrapDoorBlock
                || vulcan297Exempts.get(VULCAN_EXEMPT_FENCE) && block instanceof FenceBlock
                || vulcan297Exempts.get(VULCAN_EXEMPT_WALL) && block instanceof WallBlock;
    }

    private boolean hasVulcan297NetheriteArmor(LocalPlayer player) {
        return isNetheriteArmor(player.getItemBySlot(EquipmentSlot.HEAD))
                || isNetheriteArmor(player.getItemBySlot(EquipmentSlot.CHEST))
                || isNetheriteArmor(player.getItemBySlot(EquipmentSlot.LEGS))
                || isNetheriteArmor(player.getItemBySlot(EquipmentSlot.FEET));
    }

    private boolean isNetheriteArmor(ItemStack stack) {
        return stack.is(Items.NETHERITE_HELMET)
                || stack.is(Items.NETHERITE_CHESTPLATE)
                || stack.is(Items.NETHERITE_LEGGINGS)
                || stack.is(Items.NETHERITE_BOOTS);
    }

    private boolean isZeroVelocity(Vec3 velocity) {
        return velocity.x == 0.0 && velocity.y == 0.0 && velocity.z == 0.0;
    }

    private void drainDelayedPackets(boolean flush) {
        if (delayedPackets.isEmpty()) return;
        Connection current = mc.getConnection() != null ? mc.getConnection().getConnection() : null;
        if (mc.player == null || mc.level == null || current == null || current != delayedConnection
                || !current.isConnected()) {
            delayedPackets.clear();
            delayedConnection = null;
            return;
        }
        Packet<?> packet;
        while ((packet = delayedPackets.poll(flush)) != null) {
            PacketEvent.Receive event = Events.BUS.post(new PacketEvent.Receive(packet, false));
            if (event.isCancelled()) continue;
            if (current != delayedConnection || mc.getConnection() == null
                    || mc.getConnection().getConnection() != current || !current.isConnected()) break;
            handleIncomingPacket(packet, current.getPacketListener());
        }
        if (delayedPackets.isEmpty()) delayedConnection = null;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void handleIncomingPacket(Packet<?> packet, PacketListener listener) {
        if (listener != null) {
            ((Packet) packet).handle(listener);
            Events.BUS.post(new PacketEvent.ReceivePost(packet, false));
        }
    }

    private boolean supportsIncomingVelocity() {
        return mode.get() != Mode.DEXLAND
                && mode.get() != Mode.HYLEX
                && mode.get() != Mode.AAC_442
                && mode.get() != Mode.INTAVE
                && mode.get() != Mode.VULCAN_297;
    }

    private boolean isVulcan297Mode() {
        return mode.get() == Mode.VULCAN_297;
    }

    private boolean isLocalPlayerVelocity(Packet<?> packet) {
        LocalPlayer player = player();
        if (player == null) return false;
        if (packet instanceof ClientboundSetEntityMotionPacket velocity) {
            return velocity.id() == player.getId();
        }
        return packet instanceof ClientboundAddEntityMotionPacket motion && motion.id() == player.getId();
    }

    private boolean isLocalPlayerDamage(Packet<?> packet) {
        return packet instanceof ClientboundDamageEventPacket damage && player() != null && damage.entityId() == player().getId();
    }

    private LocalPlayer player() {
        return mc.player;
    }

    private boolean isMoving() {
        return MovementUtil.isMoving();
    }

    private Vec3 movementInput() {
        if (player() == null || player().input == null) return Vec3.ZERO;
        var input = player().input.getMoveVector();
        return new Vec3(input.x, 0.0, input.y);
    }

    private float movementYaw() {
        Rotation rotation = RotationManager.INSTANCE.getMovementRotation();
        return rotation != null ? rotation.yaw() : player().getYRot();
    }

    private double horizontalSpeed(Vec3 velocity) {
        return Math.hypot(velocity.x, velocity.z);
    }

    private void multiplyHorizontal(LocalPlayer player, double factor) {
        Vec3 velocity = player.getDeltaMovement();
        player.setDeltaMovement(velocity.x * factor, velocity.y, velocity.z * factor);
    }

    private boolean rollChance(float chance) {
        return chance >= 100.0f || ThreadLocalRandom.current().nextDouble(100.0) < chance;
    }

    private Input localInputSnapshot() {
        LocalPlayer player = player();
        return player != null && player.input != null && player.input.keyPresses != null
                ? player.input.keyPresses
                : new Input(false, false, false, false, false, false, false);
    }

    private void sendInput(Input input) {
        if (mc.getConnection() == null || input == null) return;
        mc.getConnection().send(new ServerboundPlayerInputPacket(input));
    }

    static float resolveServerSpoofYaw(float fallbackYaw, Rotation server) {
        if (server != null && server != Rotation.ZERO && Float.isFinite(server.yaw())) {
            return server.yaw();
        }
        return Float.isFinite(fallbackYaw) ? fallbackYaw : 0.0f;
    }

    static float[] resolvePacketRotation(float fallbackYaw, float fallbackPitch,
                                         Rotation current, Rotation server) {
        float safeFallbackYaw = Float.isFinite(fallbackYaw) ? fallbackYaw : 0.0f;
        float safeFallbackPitch = Float.isFinite(fallbackPitch)
                ? Math.clamp(fallbackPitch, -90.0f, 90.0f)
                : 0.0f;
        float referenceYaw = server != null && server != Rotation.ZERO && Float.isFinite(server.yaw())
                ? server.yaw()
                : safeFallbackYaw;
        float yaw = current != null && Float.isFinite(current.yaw())
                ? RotationUtil.withFixedYaw(current.yaw(), referenceYaw)
                : safeFallbackYaw;
        float pitch = current != null && Float.isFinite(current.pitch())
                ? Math.clamp(current.pitch(), -90.0f, 90.0f)
                : safeFallbackPitch;
        if (!Float.isFinite(yaw)) {
            yaw = safeFallbackYaw;
        }
        return new float[]{yaw, pitch};
    }

    private BlockHitResult traceDownToPlayerBlock(LocalPlayer player) {
        Rotation server = RotationManager.INSTANCE.getServerRotation();
        float yaw = resolveServerSpoofYaw(player.getYRot(), server);
        Vec3 start = player.getEyePosition();
        Vec3 end = start.add(Vec3.directionFromRotation(90.0f, yaw).scale(4.5));
        HitResult hit = player.level().clip(new ClipContext(
                start,
                end,
                ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE,
                player
        ));
        if (!(hit instanceof BlockHitResult blockHit) || blockHit.getType() == HitResult.Type.MISS) return null;

        BlockPos playerBlock = player.blockPosition();
        return blockHit.getBlockPos().relative(blockHit.getDirection()).equals(playerBlock) ? blockHit : null;
    }

    private void sendGrim2371Rotation(LocalPlayer player) {
        if (mc.getConnection() == null) return;
        Rotation server = RotationManager.INSTANCE.getServerRotation();
        float yaw = resolveServerSpoofYaw(player.getYRot(), server);
        if (server == null || server == Rotation.ZERO || Mth.abs(server.pitch() - 90.0f) > 0.001f) {
            mc.getConnection().send(new ServerboundMovePlayerPacket.Rot(
                    yaw,
                    90.0f,
                    player.onGround(),
                    player.horizontalCollision
            ));
        } else {
            mc.getConnection().send(new ServerboundMovePlayerPacket.StatusOnly(
                    player.onGround(),
                    player.horizontalCollision
            ));
        }
    }

    private void sendFullMovePacket(LocalPlayer player) {
        if (mc.getConnection() == null || player == null) return;
        float[] rotation = resolvePacketRotation(
                player.getYRot(),
                player.getXRot(),
                RotationManager.INSTANCE.getCurrentRotation(),
                RotationManager.INSTANCE.getServerRotation()
        );
        if (RotationManager.INSTANCE.hasUseItemRotationLock(player)) {
            rotation[0] = RotationManager.INSTANCE.useItemLockYaw();
            rotation[1] = RotationManager.INSTANCE.useItemLockPitch();
        }
        mc.getConnection().send(new ServerboundMovePlayerPacket.PosRot(
                player.getX(),
                player.getY(),
                player.getZ(),
                rotation[0],
                rotation[1],
                player.onGround(),
                player.horizontalCollision
        ));
    }

    private void sendStopDestroyBlock(LocalPlayer player) {
        if (mc.getConnection() == null || player == null) return;
        mc.getConnection().send(new ServerboundPlayerActionPacket(
                ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK,
                player.blockPosition(),
                Direction.DOWN
        ));
    }

    private void resetState() {
        delayedPackets.clear();
        delayedConnection = null;
        pause = 0;
        transactionBuffer = 0;
        reversalHandlingVelocity = false;
        reversalVelocityTicks = 0;
        strafeTicks = -1;
        strafeApplyUntilGround = false;
        jumpLimitUntilJump = 0;
        jumpResetFallDamage = false;
        lagShouldLag = false;
        lagTicks = 0;
        lagShouldJumpTicks = 0;
        hypixelAbsorbedVelocity = false;
        dexlandLastAttackTime = 0L;
        dexlandCount = 0;
        grim2371CancelNextVelocity = false;
        grim2371Delay = false;
        grim2371DelayTicks = 0;
        grim2371NeedClick = false;
        grim2371WaitForPing = false;
        grim2371WaitForUpdate = false;
        grim2371ShouldSkip = false;
        grim2371HitResult = null;
        grim2371FreezeTicks = 0;
        grim2344CanCancel = false;
        intaveLastAttack = 0L;
        intaveFallDamage = false;
        intaveCurrentDelay = 0;
        intaveDelayCounter = 0;
        vulcan297WindBurstPendingTicks = 0;
        vulcan297WindBurstProtectTicks = 0;
    }

    @Getter
    @RequiredArgsConstructor
    public enum Mode implements EnumValue.IdProvider {
        MODIFY("modify"),
        REVERSAL("reversal"),
        STRAFE("strafe"),
        JUMP_RESET("jump_reset"),
        LAG("lag"),
        HYPIXEL("hypixel"),
        DEXLAND("dexland"),
        HYLEX("hylex"),
        BLOCKSMC("blocksmc"),
        GRIM_2371("grim_2371"),
        GRIM_2344("grim_2344_117"),
        AAC_442("aac_4_4_2"),
        INTAVE("intave"),
        VULCAN_297("vulcan_297");

        private final String id;
    @Override
    public String id() {
        return id;
    }
    }

    private enum Filter {
        ALWAYS,
        ON_GROUND,
        IN_AIR
    }

    // Only the head can become deliverable. Changing the delay cannot reorder SET and ADD.
    static final class DelayedMotion {
        private record Entry(Packet<?> packet, long dueTick) { }

        private final Queue<Entry> queue = new ArrayDeque<>();
        private long tick;

        void add(Packet<?> packet, int delay) {
            queue.add(new Entry(packet, tick + delay));
        }

        void tick() {
            tick++;
        }

        Packet<?> poll(boolean flush) {
            Entry head = queue.peek();
            if (head == null || (!flush && tick < head.dueTick())) return null;
            return queue.remove().packet();
        }

        boolean isEmpty() {
            return queue.isEmpty();
        }

        void clear() {
            queue.clear();
            tick = 0;
        }
    }
}
