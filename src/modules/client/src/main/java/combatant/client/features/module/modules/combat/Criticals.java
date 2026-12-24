/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.CommonSetting;
import java.util.List;

import combatant.client.util.combat.AttackUtil;
import combatant.client.util.combat.CombatAttackPlanner;
import combatant.client.util.combat.LethalStrikeCalculator;
import combatant.client.util.combat.SprintController;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.MovementInputEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.PlayerJumpEvent;
import combatant.client.events.impl.SprintControlEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.movement.Flight;
import combatant.client.util.time.TimerController;
import combatant.client.mixins.accessors.ServerboundMovePlayerPacketAccessor;
import combatant.client.util.click.ClickScheduler;
import combatant.client.util.click.AttackPressing;
import combatant.client.util.target.TargetManager;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationUtil;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.player.inventory.PacketWindow;
import net.minecraft.util.Mth;

import java.util.LinkedHashMap;
import java.util.Map;

@ModuleInfo(
        id = "criticals",
        displayName = "Criticals",
        category = ModuleCategory.COMBAT, subcategory = ModuleSubcategory.ATTACK,
        description = "module.criticals.description")
public final class Criticals extends Module {

    private static final float VANILLA_JUMP_MOTION = 0.42f;
    private static final double GRIM_MICRO_FALL_OFFSET = -1.0E-6;
    private static final double GRIM_APEX_MAX_ABS_DELTA_Y = 0.08;
    private static final int JUMP_CRIT_LEAD_TICKS = 4;
    private static final int VULCAN_297_JUMP_RECOVERY_TICKS = 8;
    private static final int VULCAN_297_LANDING_RECOVERY_TICKS = 2;
    private static final BooleanGroupValue.Member VULCAN_MAIN = BooleanGroupValue.Member.of("main", true);
    private static final BooleanGroupValue.Member VULCAN_EXEMPTS = BooleanGroupValue.Member.of("exempts", true);
    private static final BooleanGroupValue.Member EXEMPT_SLOW_FALLING = BooleanGroupValue.Member.of("slow_falling", true);
    private static final BooleanGroupValue.Member EXEMPT_LEVITATION = BooleanGroupValue.Member.of("levitation", true);
    private final Minecraft mc = Minecraft.getInstance();
    @SettingId private final EnumValue<Mode> mode =
            new EnumValue<>("mode", Mode.JUMP, Mode.values());
    @CommonSetting("combat.criticals") @SettingId("selection_mode") private final EnumValue<SelectionMode> selectionMode =
            new EnumValue<>("selection_mode", SelectionMode.SMART, SelectionMode.values());
    @CommonSetting("combat.when_sprinting") @SettingId("when_sprinting") private final BooleanValue whenSprinting =
            new BooleanValue("when_sprinting", false);
    @CommonSetting("combat.stop_sprinting") @SettingId("stop_sprinting_mode") private final EnumValue<StopSprintingMode> stopSprintingMode =
            new EnumValue<>("stop_sprinting_mode", StopSprintingMode.LEGIT, StopSprintingMode.values()).visibleWhen(whenSprinting::get);
    @SettingId("jump_height") private final NumberValue<Float> jumpHeight =
            new NumberValue<Float>("jump_height", 0.42f, 0.1f, 0.42f).visibleWhen(() -> mode.get() == Mode.JUMP);
    @CommonSetting({"combat.range", "target_range", "range"}) @SettingId("range") private final NumberValue<Float> jumpRange =
            new NumberValue<Float>("jump_range", 4.0f, 1.0f, 6.0f).visibleWhen(() -> mode.get() == Mode.JUMP
                    || mode.get() == Mode.NO_GROUND || mode.get() == Mode.GRIM_CATLEAN || usesSprintStopTargeting());
    @SettingId("optimize_for_cooldown") private final BooleanValue optimizeForCooldown =
            new BooleanValue("optimize_for_cooldown", true).visibleWhen(() -> mode.get() == Mode.JUMP);
    @SettingId("can_be_seen") private final BooleanValue canBeSeen =
            new BooleanValue("can_be_seen", true).visibleWhen(() -> mode.get() == Mode.JUMP || mode.get() == Mode.TIMER
                     || mode.get() == Mode.NO_GROUND || mode.get() == Mode.GRIM_CATLEAN || usesSprintStopTargeting());
    @SettingId("catlean_air_packet") private final BooleanValue catleanAirPacket =
            new BooleanValue("criticals_catlean_air_packet", true).visibleWhen(() -> mode.get() == Mode.GRIM_CATLEAN);
    @SettingId("catlean_smart_wait") private final BooleanValue catleanSmartWait =
            new BooleanValue("criticals_catlean_smart_wait", true).visibleWhen(() -> mode.get() == Mode.GRIM_CATLEAN);
    @SettingId("catlean_max_wait_ticks") private final NumberValue<Integer> catleanMaxWaitTicks =
            new NumberValue<Integer>("criticals_catlean_max_wait_ticks", 6, 1, 12).visibleWhen(() -> mode.get() == Mode.GRIM_CATLEAN);
    @SettingId("catlean_auto_jump") private final BooleanValue catleanAutoJump =
            new BooleanValue("criticals_catlean_auto_jump", false).visibleWhen(() -> mode.get() == Mode.GRIM_CATLEAN);
    @SettingId private final EnumValue<PacketMode> packetMode =
            new EnumValue<>("packet_mode", PacketMode.NO_CHEAT_PLUS, PacketMode.values()).visibleWhen(() -> mode.get() == Mode.PACKET);
    @SettingId private final EnumValue<PacketType> packetType =
            new EnumValue<>("packet_type", PacketType.FULL, PacketType.values()).visibleWhen(() -> mode.get() == Mode.PACKET);
    @SettingId("timer_speed") private final NumberValue<Float> timerSpeed =
            new NumberValue<Float>("timer_speed", 0.8f, 0.1f, 1.0f).visibleWhen(() -> mode.get() == Mode.TIMER);
    @SettingId("timer_range") private final NumberValue<Float> timerRange =
            new NumberValue<Float>("timer_range", 4.0f, 0.0f, 10.0f).visibleWhen(() -> mode.get() == Mode.TIMER);
    @SettingId("vulcan297_modes") private final BooleanGroupValue vulcan297Modes = new BooleanGroupValue("criticalsVulcan297Modes", List.of(VULCAN_MAIN, VULCAN_EXEMPTS)).visibleWhen(() -> mode.get() == Mode.VULCAN_297);
    @SettingId("vulcan297_exempts") private final BooleanGroupValue vulcan297Exempts = new BooleanGroupValue("criticalsVulcan297Exempts", vulcan297ExemptDefaults()).visibleWhen(() -> mode.get() == Mode.VULCAN_297 && vulcan297Modes.get(VULCAN_EXEMPTS));

    private static List<BooleanGroupValue.Member> vulcan297ExemptDefaults() {
        return List.of(EXEMPT_SLOW_FALLING, EXEMPT_LEVITATION);
    }

    private Mode killAuraModeOverride;
    private SelectionMode killAuraSelectionOverride;
    private boolean adjustNextJump;
    private int lastJumpInputAge = -1;
    private int lastPreparedAttackAge = -1;
    private int lastPreparedTargetId = Integer.MIN_VALUE;
    private int vulcan297JumpRecoveryTicks;
    private int vulcan297LandingRecoveryTicks;
    private boolean vulcan297WasAirborne;
    private int lineOfSightAge = -1;
    private int lineOfSightTargetId = Integer.MIN_VALUE;
    private boolean lineOfSightResult;
    private int catleanWaitTicks;
    private int catleanWaitTargetId = Integer.MIN_VALUE;
    private int catleanLastWaitTick = Integer.MIN_VALUE;
    private boolean catleanLastWaitReleased;
    private int lastGrimMicroFallTick = Integer.MIN_VALUE;

    @Override
    public void onEnable() {
        lineOfSightAge = -1;
        adjustNextJump = false;
        lastJumpInputAge = -1;
        resetVulcan297State();
        resetCatleanWaitState();
        resetPreparedAttack();
        lastGrimMicroFallTick = Integer.MIN_VALUE;
        TimerController.clear(Criticals.class);
    }

    @Override
    public void onDisable() {
        lineOfSightAge = -1;
        adjustNextJump = false;
        lastJumpInputAge = -1;
        resetVulcan297State();
        resetCatleanWaitState();
        resetPreparedAttack();
        lastGrimMicroFallTick = Integer.MIN_VALUE;
        TimerController.clear(Criticals.class);
    }

    public void setKillAuraOverrides(Mode modeOverride, SelectionMode selectionOverride) {
        killAuraModeOverride = modeOverride;
        killAuraSelectionOverride = selectionOverride;
    }

    public void clearKillAuraOverrides() {
        killAuraModeOverride = null;
        killAuraSelectionOverride = null;
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;

        if (getMode() == Mode.TIMER) {
            LocalPlayer player = currentPlayer();
            Entity target = getTargetInRange(timerRange.get());
            if (player != null && target != null && !player.onGround()
                    && player.getDeltaMovement().y <= 0.0
                    && allowsCriticalHit(false)) {
                TimerController.requestTimerSpeed(timerSpeed.get(),
                        TimerController.IMPORTANT_FOR_USAGE_1, Criticals.class, 2);
            } else {
                TimerController.clear(Criticals.class);
            }
        } else {
            TimerController.clear(Criticals.class);
        }

        updateVulcan297State(currentPlayer());
        if (getMode() != Mode.GRIM_CATLEAN) {
            resetCatleanWaitState();
        } else {
            LocalPlayer player = currentPlayer();
            if (player == null || !player.isAlive()) {
                resetCatleanWaitState();
            }
        }
    }

    @EventHandler
    private void onMovementInput(MovementInputEvent event) {
        if (!isEnabled()) return;
        Mode active = getMode();
        if (active != Mode.JUMP && active != Mode.TIMER && active != Mode.NO_GROUND && active != Mode.GRIM_CATLEAN) return;

        LocalPlayer player = currentPlayer();
        if (player == null) return;
        float range = naturalCriticalRange();
        Entity target = getTargetInRange(range);
        KillAura aura = Modules.get(KillAura.class);
        if (aura != null && aura.usesSmartCriticalTiming() && aura.getCurrentTarget() != null) {
            // Smart KillAura controls jump selection; Criticals still records the resulting jump input.
            if (event.isJump()) lastJumpInputAge = player.tickCount;
            return;
        }

        if (player.onGround() && !event.isJump() && target != null
                && shouldAutoPrepareNaturalCrit(target, range)
                && (active != Mode.GRIM_CATLEAN || catleanAutoJump.get())) {
            event.setJump(true);
            if (active == Mode.JUMP) adjustNextJump = true;
        }

        if (event.isJump()) lastJumpInputAge = player.tickCount;
    }

    @EventHandler
    private void onPlayerJump(PlayerJumpEvent event) {
        if (isEnabled() && getMode() == Mode.VULCAN_297) {
            vulcan297JumpRecoveryTicks = VULCAN_297_JUMP_RECOVERY_TICKS;
            vulcan297LandingRecoveryTicks = VULCAN_297_LANDING_RECOVERY_TICKS;
            vulcan297WasAirborne = true;
            return;
        }

        if (!isEnabled() || getMode() != Mode.JUMP) return;

        if (adjustNextJump && Math.abs(event.getMotion() - VANILLA_JUMP_MOTION) < 1.0E-4f) {
            event.setMotion(jumpHeight.get());
        }
        adjustNextJump = false;
    }

    @EventHandler
    private void onSprintControl(SprintControlEvent event) {
        if (!shouldStopSprintingNow()) return;

        StopSprintingMode stopMode = stopSprintingMode.get();
        if (stopMode == StopSprintingMode.LEGIT) {
            if (event.getSource() == SprintControlEvent.Source.MOVEMENT_TICK
                    || event.getSource() == SprintControlEvent.Source.INPUT) {
                event.setSprint(false);
            }
        } else if (stopMode == StopSprintingMode.ON_NETWORK) {
            if (event.getSource() == SprintControlEvent.Source.NETWORK
                    || event.getSource() == SprintControlEvent.Source.INPUT) {
                event.setSprint(false);
            }
        }
    }

    public boolean isCriticalHit(Entity target) {
        return isCriticalHitInternal(target, false);
    }

    private boolean isCriticalHitInternal(Entity target, boolean ignoreEnabledState) {
        if (!ignoreEnabledState && !isEnabled()) return true;
        boolean ignoreSprint = shouldAttemptCritWhileSprinting();
        return switch (getSelectionMode()) {
            case IGNORE -> true;
            case SMART -> switch (getMode()) {
                case PACKET, VULCAN_297 -> canDoModeCriticalHit(ignoreSprint);
                case JUMP, TIMER, NO_GROUND, GRIM_CATLEAN -> !shouldWaitForCrit(target, true);
                case OFF -> true;
            };
            case ALWAYS -> switch (getMode()) {
                case PACKET, VULCAN_297 -> canDoModeCriticalHit(ignoreSprint);
                case JUMP, TIMER, NO_GROUND -> wouldDoCriticalHit(ignoreSprint);
                case GRIM_CATLEAN -> wouldDoCatleanCriticalHit(ignoreSprint);
                case OFF -> true;
            };
        };
    }

    public boolean shouldStopSprinting(ClickScheduler clicker, Entity target) {
        if (!shouldStopSprintingBase()) return false;
        if (getSelectionMode() == SelectionMode.IGNORE) return false;

        LocalPlayer player = currentPlayer();
        if (player == null) return false;
        if (target == null) return false;
        if (!canAttemptCriticalAttack(target)) return false;
        if (usesNaturalCriticalState() && player.onGround()) return false;

        return clicker != null && clicker.willClickAt(1);
    }

    public boolean shouldStopSprintingOnAttack(ClickScheduler clicker, Entity target) {
        return shouldStopSprinting(clicker, target)
                && stopSprintingMode.get() == StopSprintingMode.ON_ATTACK;
    }

    public boolean shouldAttack(Entity target) {
        return shouldAttack(null, target);
    }

    public boolean shouldAttack(ClickScheduler clicker, Entity target) {
        return shouldAttackInternal(clicker, target, false);
    }

    private boolean shouldAttackInternal(ClickScheduler clicker,
                                         Entity target,
                                         boolean ignoreEnabledState) {
        if (target == null) return false;
        LocalPlayer player = currentPlayer();
        if (player == null) return false;

        if (usesNaturalCriticalState() && getSelectionMode() != SelectionMode.IGNORE && canUseJumpCriticalState(target)) {
            if (player.onGround()) return false;
            if (player.getDeltaMovement().y > 0.0) return false;
            boolean catleanApex = getMode() == Mode.GRIM_CATLEAN && catleanAirPacket.get() && player.fallDistance == 0.0;
            if (!catleanApex && clicker != null && !clicker.willClickAt(2) && player.fallDistance <= 0.0) return false;
        }

        return isCriticalHitInternal(target, ignoreEnabledState);
    }

    /** Evaluates an attack with an optional selection override without changing the configured selection. */
    public boolean shouldAttackForKillAura(ClickScheduler clicker,
                                           Entity target,
                                           SelectionMode selectionOverride,
                                           boolean ignoreSprintAfterReset) {
        return canAttackForKillAura(clicker, target, selectionOverride, ignoreSprintAfterReset,
                canPredictNaturalCrit(target), null, true);
    }

    public boolean shouldAttackForKillAura(ClickScheduler clicker,
                                           Entity target,
                                           SelectionMode selectionOverride,
                                           boolean ignoreSprintAfterReset,
                                           boolean canPlanNaturalCrit,
                                           CombatAttackPlanner.Plan smartPlan) {
        return canAttackForKillAura(clicker, target, selectionOverride, ignoreSprintAfterReset,
                canPlanNaturalCrit, smartPlan, true);
    }

    public boolean canAttackForKillAura(ClickScheduler clicker,
                                        Entity target,
                                        SelectionMode selectionOverride,
                                        boolean ignoreSprintAfterReset,
                                        boolean canPlanNaturalCrit,
                                        CombatAttackPlanner.Plan smartPlan,
                                        boolean advanceWaitState) {
        if (!isEnabled()) return true;
        if (target == null) return false;
        LocalPlayer player = currentPlayer();
        if (player == null) return false;

        SelectionMode selection = selectionOverride != null ? selectionOverride : selectionMode.get();
        if (selection == SelectionMode.IGNORE) {
            if (advanceWaitState) resetCatleanWaitState();
            return true;
        }

        boolean ignoreSprint = ignoreSprintAfterReset || shouldAttemptCritWhileSprinting();
        if (getMode() == Mode.GRIM_CATLEAN) {
            return evaluateGrimCatleanKillAuraStrike(
                    player, target, selection, ignoreSprint, canPlanNaturalCrit, smartPlan, advanceWaitState);
        }

        if (selection == SelectionMode.SMART && canPlanNaturalCrit && smartPlan != null) {
            return smartPlan.attackNow();
        }

        if (canUseKillAuraJumpCriticalState(target)) {
            if (selection == SelectionMode.ALWAYS) return isNaturalCriticalReady(ignoreSprint);
            if (selection == SelectionMode.SMART) {
                if (player.onGround()) {
                    // A pending jump does not satisfy a ground-level critical attempt.
                    if (getMode() != Mode.JUMP || hasJumpIntent(player) || shouldForceJumpCrit(target)) {
                        return false;
                    }
                }
                if (player.getDeltaMovement().y > 0.0) return false;
                if (shouldHoldKillAuraForNaturalCrit(player, ignoreSprint)) {
                    return isNaturalCriticalReady(ignoreSprint);
                }
            }
        }

        return switch (selection) {
            case SMART -> getMode() == Mode.JUMP || getMode() == Mode.TIMER || getMode() == Mode.NO_GROUND
                    ? !shouldWaitForCrit(target, true) : true;
            case ALWAYS -> usesNaturalCriticalState()
                    ? isNaturalCriticalReady(ignoreSprint) : canDoModeCriticalHit(ignoreSprint);
            case IGNORE -> true;
        };
    }

    public boolean usesNaturalKillAuraCrit() {
        if (!isEnabled()) return true;
        if (getMode() == Mode.GRIM_CATLEAN) {
            return catleanSmartWait.get();
        }
        return usesNaturalCriticalState();
    }

    public boolean requestsAutoJump() {
        return isEnabled() && getMode() == Mode.GRIM_CATLEAN && catleanAutoJump.get();
    }

    public boolean usesApexAirPacketCrit() {
        return isEnabled() && getMode() == Mode.GRIM_CATLEAN && catleanAirPacket.get();
    }

    public boolean isWaitingForKillAuraCrit(Entity target) {
        if (!isEnabled() || getMode() != Mode.GRIM_CATLEAN || !catleanSmartWait.get() || target == null) {
            return false;
        }
        LocalPlayer player = currentPlayer();
        if (player == null) return false;
        return catleanWaitTargetId == target.getId()
                && catleanWaitTicks > 0
                && !catleanLastWaitReleased
                && player.tickCount - catleanLastWaitTick <= 1;
    }

    public boolean canPredictNaturalCrit(Entity target) {
        return target != null && allowsCriticalHit(true)
                && (!isEnabled() || canUseKillAuraJumpCriticalState(target));
    }

    /** Returns the jump velocity selected by Criticals, or {@code NaN} when no override applies. */
    public double getPlannedJumpMotion() {
        LocalPlayer player = currentPlayer();
        if (!isEnabled() || getMode() != Mode.JUMP || player == null) return Double.NaN;
        // The jump override applies only when jump-boost power is zero.
        if (Math.abs(player.getJumpBoostPower()) > 1.0E-4) return Double.NaN;
        return jumpHeight.get();
    }

    public void notifyKillAuraJump() {
        if (!isEnabled()) return;
        LocalPlayer player = currentPlayer();
        if (player != null) lastJumpInputAge = player.tickCount;
        if (getMode() == Mode.JUMP) adjustNextJump = true;
    }

    public boolean shouldControlTargetStrafeJump(Entity target) {
        if (!isEnabled() || target == null) {
            return false;
        }
        if (getSelectionMode() == SelectionMode.IGNORE) {
            return false;
        }
        return canUseJumpCriticalState(target);
    }

    public void beforeAttack(Minecraft mc, LocalPlayer player, Entity target) {
        if (mc == null || player == null || target == null || !isEnabled()) return;
        if (isAttackAlreadyPrepared(player, target)) return;
        markAttackPrepared(player, target);

        boolean stoppedAttackSprint = stopSprintingMode.get() == StopSprintingMode.ON_ATTACK
                && whenSprinting.get()
                && getSelectionMode() != SelectionMode.IGNORE
                && canAttemptCriticalAttack(target);
        if (stoppedAttackSprint) {
            AttackUtil.sendStopSprintingIfNeeded(mc, player);
        }

        boolean ignoreSprintInAttack = stoppedAttackSprint
                || shouldAttemptCritWhileSprinting()
                || !SprintController.INSTANCE.isWireServerSprinting();
        if (getMode() == Mode.PACKET && canDoCriticalHit(true, ignoreSprintInAttack)) {
            performPacketCritical(mc, player, target);
        } else if (getMode() == Mode.GRIM_CATLEAN && catleanAirPacket.get()
                && canDoCriticalHit(false, ignoreSprintInAttack)) {
            sendGrimAirborneMicroFall(mc, player);
        } else if (getMode() == Mode.VULCAN_297
                && canPerformVulcan297Critical(player)) {
            if (!canDoCriticalHit(true, true)) return;
            // Clear the server sprint state before submitting the critical packet sequence.
            if (SprintController.INSTANCE.isServerSprinting(player)) {
                AttackUtil.sendStopSprinting(mc, player);
            }
            if (!isVulcan297ExemptActive(player) || player.onGround()) {
                performVulcan297Critical(mc, player);
            }
        }
    }

    public boolean shouldStopSprinting() {
        return shouldStopSprintingBase();
    }

    @EventHandler
    private void onPacketSend(PacketEvent.Send event) {
        if (!isEnabled()) return;

        if (getMode() == Mode.NO_GROUND && event.getPacket() instanceof ServerboundMovePlayerPacket move) {
            LocalPlayer player = currentPlayer();
            // A grounded packet matches client state; only a stale onGround=true packet sent while airborne is corrected.
            if (player != null && !player.onGround()) {
                ((ServerboundMovePlayerPacketAccessor) move).combatant$setOnGround(false);
            }
        }
    }

    private boolean shouldStopSprintingBase() {
        if (!isEnabled() || !whenSprinting.get()) return false;
        if (stopSprintingMode.get() == StopSprintingMode.NONE) return false;
        if (getSelectionMode() == SelectionMode.IGNORE) return false;
        return canAttemptCriticalAttack(getTargetInRange());
    }

    private boolean shouldStopSprintingNow() {
        if (!shouldStopSprintingBase()) return false;

        Entity target = getTargetInRange();
        if (target == null) return false;

        KillAura killAura = Modules.get(KillAura.class);
        if (killAura != null && killAura.isEnabled()) {
            return shouldStopSprinting(killAura.getClickScheduler(), target);
        }

        return false;
    }

    public boolean allowsCriticalHit(boolean ignoreOnGround) {
        LocalPlayer player = currentPlayer();
        if (player == null) return false;

        Flight flight = Modules.get(Flight.class);
        if (flight != null && flight.isEnabled()) return false;
        if (player.isFallFlying()) return false;
        if (player.isInWater() || player.isUnderWater() || player.isInLava()) return false;
        if (player.isPassenger() || player.getVehicle() instanceof Boat) return false;
        if (player.onClimbable() || player.isNoGravity()) return false;
        if (player.getAbilities().flying) return false;
        if (player.isUsingItem()) return false;
        if (player.hasEffect(MobEffects.BLINDNESS)) return false;
        if ((player.hasEffect(MobEffects.LEVITATION) || player.hasEffect(MobEffects.SLOW_FALLING))
                && !isVulcan297ExemptActive(player)) return false;
        if (!ignoreOnGround && player.onGround()) return false;
        AABB box = player.getBoundingBox();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int minX = (int) Math.floor(box.minX);
        int maxX = (int) Math.floor(box.maxX);
        int minY = (int) Math.floor(box.minY);
        int maxY = (int) Math.floor(box.maxY);
        int minZ = (int) Math.floor(box.minZ);
        int maxZ = (int) Math.floor(box.maxZ);
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    pos.set(x, y, z);
                    BlockState state = player.level().getBlockState(pos);
                    if (state.is(Blocks.COBWEB)) return false;
                    FluidState fluid = player.level().getFluidState(pos);
                    if (fluid.is(FluidTags.WATER) || fluid.is(FluidTags.LAVA)) return false;
                }
            }
        }

        return true;
    }

    public boolean canDoCriticalHit(boolean ignoreOnGround, boolean ignoreSprint) {
        LocalPlayer player = currentPlayer();
        if (player == null) return false;

        return allowsCriticalHit(ignoreOnGround)
                && AttackPressing.isChargedAt(player, 0)
                && (!player.isSprinting() || ignoreSprint);
    }

    private boolean canDoModeCriticalHit(boolean ignoreSprint) {
        if (!canDoCriticalHit(true, ignoreSprint)) return false;
        if (getMode() == Mode.VULCAN_297) {
            return canPerformVulcan297Critical(currentPlayer());
        }
        if (getMode() == Mode.PACKET && packetMode.get() == PacketMode.GRIM) {
            LocalPlayer player = currentPlayer();
            return isNaturalCriticalReady(ignoreSprint) || isCatleanApexReady(player, ignoreSprint);
        }
        return true;
    }

    public boolean wouldDoCriticalHit(boolean ignoreSprint) {
        LocalPlayer player = currentPlayer();
        if (player == null) return false;

        return isNaturalCriticalReady(ignoreSprint);
    }

    private boolean wouldDoCatleanCriticalHit(boolean ignoreSprint) {
        return isNaturalCriticalReady(ignoreSprint)
                || (catleanAirPacket.get() && isCatleanApexReady(currentPlayer(), ignoreSprint));
    }

    private boolean isNaturalCriticalReady(boolean ignoreSprint) {
        LocalPlayer player = currentPlayer();
        if (player == null) return false;

        return canDoCriticalHit(false, ignoreSprint)
                && player.fallDistance > 0.0f
                && player.getDeltaMovement().y <= 0.0;
    }

    private boolean isCatleanApexReady(LocalPlayer player, boolean ignoreSprint) {
        if (!canPerformGrimAirbornePacket(player)) return false;
        return AttackPressing.isChargedAt(player, 0)
                && (ignoreSprint || !player.isSprinting() || !SprintController.INSTANCE.isWireServerSprinting());
    }

    private boolean shouldHoldKillAuraForNaturalCrit(LocalPlayer player, boolean ignoreSprint) {
        if (player == null || player.onGround()) return false;
        return ignoreSprint || !player.isSprinting();
    }

    private boolean hasJumpIntent(LocalPlayer player) {
        if (player == null) return false;
        if (mc.options != null && mc.options.keyJump.isDown()) return true;
        return lastJumpInputAge >= 0 && player.tickCount - lastJumpInputAge <= 1;
    }

    public boolean shouldWaitForCrit(Entity target, boolean ignoreState) {
        LocalPlayer player = currentPlayer();
        if (player == null || target == null) return false;
        if (!ignoreState && (!isEnabled() || !usesNaturalCriticalState())) return false;
        if (player.isFallFlying()) return false;
        if (!allowsCriticalHit(false) || player.getDeltaMovement().y < -0.08) return false;
        if (player.fallDistance > 0.0f) return false;
        float range = naturalCriticalRange();
        if (player.distanceToSqr(target) > range * range) return false;

        if (getMode() == Mode.GRIM_CATLEAN) {
            if (!catleanSmartWait.get()) return false;
            if (catleanAirPacket.get() && player.getDeltaMovement().y <= 0.0) return false;
        }

        return player.getDeltaMovement().y > 0.0
                && AttackPressing.isChargedAt(player, 0);
    }

    private boolean shouldWaitForJump() {
        LocalPlayer player = currentPlayer();
        if (player == null || !allowsCriticalHit(true) || getMode() != Mode.JUMP) return false;
        return !AttackPressing.isChargedAt(player, 0);
    }

    private Entity getTargetInRange() {
        return getTargetInRange(jumpRange.get());
    }

    private Entity getTargetInRange(float rangeValue) {
        LocalPlayer player = currentPlayer();
        Entity target = getPreferredTarget();
        if (player == null || target == null || !target.isAlive()) return null;
        if (player.distanceToSqr(target) > rangeValue * rangeValue) return null;
        if (canBeSeen.get() && !hasCachedLineOfSight(player, target)) return null;
        return target;
    }

    /** Caches one target line-of-sight check per client tick. */
    private boolean hasCachedLineOfSight(LocalPlayer player, Entity target) {
        if (player.tickCount != lineOfSightAge || target.getId() != lineOfSightTargetId) {
            lineOfSightAge = player.tickCount;
            lineOfSightTargetId = target.getId();
            lineOfSightResult = player.hasLineOfSight(target);
        }
        return lineOfSightResult;
    }

    private boolean usesSprintStopTargeting() {
        return whenSprinting.get() && stopSprintingMode.get() != StopSprintingMode.NONE;
    }

    private LocalPlayer currentPlayer() {
        return mc != null ? mc.player : null;
    }

    private boolean usesNaturalCriticalState() {
        return getMode() == Mode.JUMP
                || getMode() == Mode.TIMER
                || getMode() == Mode.NO_GROUND
                || getMode() == Mode.GRIM_CATLEAN;
    }

    private boolean shouldForceJumpCrit(Entity target) {
        LocalPlayer player = currentPlayer();
        if (player == null || target == null) return false;
        if (!usesNaturalCriticalState()) return false;
        if (!allowsCriticalHit(true)) return false;
        float range = naturalCriticalRange();
        if (player.distanceToSqr(target) > range * range) return false;
        if (canBeSeen.get() && !hasCachedLineOfSight(player, target)) return false;
        return !optimizeForCooldown.get() || !shouldWaitForJump();
    }

    private boolean shouldAttemptCritWhileSprinting() {
        return isEnabled() && whenSprinting.get() && stopSprintingMode.get() == StopSprintingMode.NONE;
    }

    private boolean canAttemptCriticalAttack(Entity target) {
        if (target == null) return false;
        boolean ignoreSprint = shouldAttemptCritWhileSprinting();
        return switch (getMode()) {
            case PACKET -> packetMode.get() == PacketMode.GRIM
                    ? canDoModeCriticalHit(ignoreSprint)
                    : canDoCriticalHit(true, ignoreSprint);
            case VULCAN_297 -> canDoCriticalHit(true, ignoreSprint);
            case JUMP, TIMER, NO_GROUND, GRIM_CATLEAN -> getTargetInRange(naturalCriticalRange()) != null;
            case OFF -> false;
        };
    }

    private boolean canUseJumpCriticalState(Entity target) {
        LocalPlayer player = currentPlayer();
        if (player == null || target == null) return false;
        if (!usesNaturalCriticalState() || !allowsCriticalHit(true)) return false;
        float range = naturalCriticalRange();
        if (player.distanceToSqr(target) > range * range) return false;
        return !canBeSeen.get() || hasCachedLineOfSight(player, target);
    }

    private boolean canUseKillAuraJumpCriticalState(Entity target) {
        LocalPlayer player = currentPlayer();
        if (player == null || target == null) return false;
        if (!usesNaturalCriticalState() || !allowsCriticalHit(true)) return false;
        float range = naturalCriticalRange();
        if (player.distanceToSqr(target) > range * range) return false;
        return !canBeSeen.get() || hasCachedLineOfSight(player, target);
    }

    private float naturalCriticalRange() {
        return getMode() == Mode.TIMER ? timerRange.get() : jumpRange.get();
    }

    private boolean shouldAutoPrepareNaturalCrit(Entity target, float range) {
        LocalPlayer player = currentPlayer();
        if (player == null || target == null || !player.onGround() || !allowsCriticalHit(true)) return false;
        if (player.distanceToSqr(target) > range * range) return false;
        if (canBeSeen.get() && !hasCachedLineOfSight(player, target)) return false;
        if (getMode() == Mode.JUMP && optimizeForCooldown.get() && shouldWaitForJump()) return false;

        KillAura killAura = Modules.get(KillAura.class);
        if (killAura == null || !killAura.isEnabled()) return true;
        return killAura.willAttackInTicks(JUMP_CRIT_LEAD_TICKS);
    }

    private Mode getMode() {
        return killAuraModeOverride != null ? killAuraModeOverride : mode.get();
    }

    private SelectionMode getSelectionMode() {
        return killAuraSelectionOverride != null ? killAuraSelectionOverride : selectionMode.get();
    }

    private Entity getPreferredTarget() {
        KillAura killAura = Modules.get(KillAura.class);
        if (killAura != null && killAura.isEnabled() && killAura.getCurrentTarget() != null) {
            return killAura.getCurrentTarget();
        }
        return TargetManager.getTarget();
    }

    private void performPacketCritical(Minecraft mc, LocalPlayer player, Entity target) {
        if (mc.getConnection() == null) return;

        switch (packetMode.get()) {
            case VANILLA -> {
                sendCriticalPacket(player, 0.2, false);
                sendCriticalPacket(player, 0.01, false);
            }
            case NO_CHEAT_PLUS -> {
                sendCriticalPacket(player, 0.11, false);
                sendCriticalPacket(player, 0.1100013579, false);
                sendCriticalPacket(player, 0.0000013579, false);
            }
            case FALLING -> {
                sendCriticalPacket(player, 0.0625, false);
                sendCriticalPacket(player, 0.0625013579, false);
                sendCriticalPacket(player, 0.0000013579, false);
            }
            case LOW -> {
                sendCriticalPacket(player, 1.0E-9, false);
                sendCriticalPacket(player, 0.0, false);
            }
            case DOWN -> sendCriticalPacket(player, -1.0E-9, false);
            case GRIM -> sendGrimAirborneMicroFall(mc, player);
            case BLOCKSMC -> {
                if (player.tickCount % 4 == 0) {
                    sendCriticalPacket(player, 0.0011, true);
                    sendCriticalPacket(player, 0.0, false);
                }
            }
        }
    }

    private void performVulcan297Critical(Minecraft mc, LocalPlayer player) {
        if (mc.getConnection() == null) return;

        sendCriticalPacket(player, 0.021, false, PacketType.FULL);
        sendCriticalPacket(player, 0.011, false, PacketType.FULL);
    }

    private void updateVulcan297State(LocalPlayer player) {
        if (getMode() != Mode.VULCAN_297) {
            resetVulcan297State();
            return;
        }

        if (vulcan297JumpRecoveryTicks > 0) {
            vulcan297JumpRecoveryTicks--;
        }

        if (player == null) {
            resetVulcan297State();
            return;
        }

        if (!player.onGround()) {
            vulcan297WasAirborne = true;
            vulcan297LandingRecoveryTicks = VULCAN_297_LANDING_RECOVERY_TICKS;
            return;
        }

        if (vulcan297WasAirborne && vulcan297LandingRecoveryTicks > 0) {
            vulcan297LandingRecoveryTicks--;
            return;
        }

        vulcan297WasAirborne = false;
        vulcan297LandingRecoveryTicks = 0;
    }

    private boolean canPerformVulcan297Critical(LocalPlayer player) {
        if (player == null || vulcan297JumpRecoveryTicks > 0) return false;
        if (isVulcan297ExemptActive(player)) {
            if (player.onGround()) return vulcan297LandingRecoveryTicks <= 0;
            return player.fallDistance > 0.0f && player.getDeltaMovement().y < 0.0;
        }
        return vulcan297Modes.get(VULCAN_MAIN)
                && player.onGround() && vulcan297LandingRecoveryTicks <= 0;
    }

    private boolean isVulcan297ExemptActive(LocalPlayer player) {
        if (getMode() != Mode.VULCAN_297 || player == null
                || !vulcan297Modes.get(VULCAN_EXEMPTS)) return false;
        return (vulcan297Exempts.get(EXEMPT_SLOW_FALLING) && player.hasEffect(MobEffects.SLOW_FALLING))
                || (vulcan297Exempts.get(EXEMPT_LEVITATION) && player.hasEffect(MobEffects.LEVITATION));
    }

    private void sendCriticalPacket(LocalPlayer player, double yOffset, boolean onGround) {
        sendCriticalPacket(player, yOffset, onGround, packetType.get());
    }

    private void sendCriticalPacket(LocalPlayer player, double yOffset, boolean onGround, PacketType type) {
        if (mc == null || mc.getConnection() == null || player == null) return;

        Packet<?> packet = switch (type) {
            case POSITION -> new ServerboundMovePlayerPacket.Pos(
                    player.getX(),
                    player.getY() + yOffset,
                    player.getZ(),
                    onGround,
                    player.horizontalCollision
            );
            case FULL -> {
                Rotation sent = sentRotation(player);
                Rotation server = RotationManager.INSTANCE.getServerRotation();
                float serverYaw = (server != null && server != Rotation.ZERO) ? server.yaw() : sent.yaw();
                yield buildMicroFallPosRotPacket(
                        player.getX(),
                        player.getY() + yOffset,
                        player.getZ(),
                        sent.yaw(),
                        sent.pitch(),
                        serverYaw,
                        onGround,
                        player.horizontalCollision
                );
            }
        };

        mc.getConnection().send(packet);
    }

    static ServerboundMovePlayerPacket.PosRot buildGrimMicroFallPacket(
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            float serverYaw,
            boolean horizontalCollision) {
        return buildMicroFallPosRotPacket(
                x,
                y + GRIM_MICRO_FALL_OFFSET,
                z,
                yaw,
                pitch,
                serverYaw,
                false,
                horizontalCollision
        );
    }

    private static ServerboundMovePlayerPacket.PosRot buildMicroFallPosRotPacket(
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            float serverYaw,
            boolean onGround,
            boolean horizontalCollision) {
        float fixedYaw = RotationUtil.withFixedYaw(yaw, serverYaw);
        float clampedPitch = Math.clamp(pitch, -90.0f, 90.0f);
        return new ServerboundMovePlayerPacket.PosRot(
                x,
                y,
                z,
                fixedYaw,
                clampedPitch,
                onGround,
                horizontalCollision
        );
    }

    static boolean isGrimAirbornePacketEligible(boolean allowsEnvCritical,
                                                boolean onGround,
                                                double deltaY,
                                                double fallDistance) {
        return allowsEnvCritical
                && !onGround
                && deltaY <= 0.0
                && fallDistance == 0.0;
    }

    private boolean canPerformGrimAirbornePacket(LocalPlayer player) {
        if (player == null) return false;
        return isGrimAirbornePacketEligible(
                allowsCriticalHit(false),
                player.onGround(),
                player.getDeltaMovement().y,
                player.fallDistance
        );
    }

    boolean canSendGrimMicroFallNow(boolean postMovement, int tickCount, double deltaY) {
        return !postMovement
                && tickCount != lastGrimMicroFallTick
                && Double.isFinite(deltaY)
                && deltaY <= 0.0
                && Math.abs(deltaY) <= GRIM_APEX_MAX_ABS_DELTA_Y;
    }

    private boolean sendGrimAirborneMicroFall(Minecraft mc, LocalPlayer player) {
        if (mc == null || mc.getConnection() == null || !canPerformGrimAirbornePacket(player)) {
            return false;
        }
        if (!canSendGrimMicroFallNow(PacketWindow.INSTANCE.isPostMovement(), player.tickCount, player.getDeltaMovement().y)) {
            return false;
        }
        lastGrimMicroFallTick = player.tickCount;
        sendCriticalPacket(player, GRIM_MICRO_FALL_OFFSET, false, PacketType.FULL);
        return true;
    }

    private boolean evaluateGrimCatleanKillAuraStrike(LocalPlayer player,
                                                      Entity target,
                                                      SelectionMode selection,
                                                      boolean ignoreSprint,
                                                      boolean canPlanNaturalCrit,
                                                      CombatAttackPlanner.Plan smartPlan,
                                                      boolean advanceWaitState) {
        if (!allowsCriticalHit(true)) {
            if (advanceWaitState) resetCatleanWaitState();
            return true;
        }

        boolean naturalReady = isNaturalCriticalReady(ignoreSprint);
        boolean apexReady = catleanAirPacket.get() && isCatleanApexReady(player, ignoreSprint);
        if (naturalReady || apexReady) {
            if (advanceWaitState) resetCatleanWaitState();
            return true;
        }

        if (selection == SelectionMode.ALWAYS) {
            return false;
        }

        if (!catleanSmartWait.get()) {
            if (advanceWaitState) resetCatleanWaitState();
            return true;
        }

        if (target instanceof LivingEntity living) {
            AttackPressing.StrikeReadiness readiness = AttackPressing.INSTANCE.getStrikeReadiness(player, living, 0);
            if (readiness == AttackPressing.StrikeReadiness.SMASH
                    || readiness == AttackPressing.StrikeReadiness.FINISHER
                    || LethalStrikeCalculator.canKillNow(player, living, 0, false)) {
                if (advanceWaitState) resetCatleanWaitState();
                return true;
            }
            if (living instanceof Player targetPlayer && targetPlayer.isBlocking()) {
                if (advanceWaitState) resetCatleanWaitState();
                return true;
            }
            if (!readiness.canStrike()) {
                if (advanceWaitState) resetCatleanWaitState();
                return false;
            }
        }

        if (smartPlan != null && smartPlan.attackNow()) {
            if (advanceWaitState) resetCatleanWaitState();
            return true;
        }

        boolean shouldWait = shouldHoldCatleanStrike(player, target, canPlanNaturalCrit, smartPlan);
        if (!shouldWait) {
            if (advanceWaitState) resetCatleanWaitState();
            return true;
        }

        if (!advanceWaitState) {
            return isCatleanWaitCapReached(player.tickCount, target.getId(), catleanMaxWaitTicks.get());
        }
        return consumeCatleanWaitTick(player.tickCount, target.getId(), catleanMaxWaitTicks.get());
    }

    private boolean shouldHoldCatleanStrike(LocalPlayer player,
                                            Entity target,
                                            boolean canPlanNaturalCrit,
                                            CombatAttackPlanner.Plan smartPlan) {
        if (!player.onGround()) {
            if (canPlanNaturalCrit && smartPlan != null) {
                return smartPlan.critical() && smartPlan.attackTick() > 0;
            }
            return player.getDeltaMovement().y > 0.0
                    || (!catleanAirPacket.get() && player.fallDistance <= 0.0 && player.getDeltaMovement().y > -0.08);
        }

        boolean jumpActive = hasJumpIntent(player) || catleanAutoJump.get()
                || (smartPlan != null && smartPlan.startJump());
        if (!jumpActive || !canUseKillAuraJumpCriticalState(target)) {
            return false;
        }
        if (canPlanNaturalCrit && smartPlan != null) {
            return smartPlan.critical() && smartPlan.attackTick() > 0;
        }
        return true;
    }

    boolean isCatleanWaitCapReached(int tick, int targetId, int maxWaitTicks) {
        int safeMax = Math.max(1, maxWaitTicks);
        if (catleanWaitTargetId != targetId || tick < catleanLastWaitTick) {
            return false;
        }
        if (catleanLastWaitTick == tick) {
            return catleanLastWaitReleased;
        }
        return catleanLastWaitTick == tick - 1 && catleanWaitTicks >= safeMax;
    }

    boolean consumeCatleanWaitTick(int tick, int targetId, int maxWaitTicks) {
        int safeMax = Math.max(1, maxWaitTicks);
        if (catleanWaitTargetId != targetId || tick < catleanLastWaitTick) {
            catleanWaitTargetId = targetId;
            catleanWaitTicks = 0;
            catleanLastWaitTick = Integer.MIN_VALUE;
            catleanLastWaitReleased = false;
        }
        if (catleanLastWaitTick == tick) {
            return catleanLastWaitReleased;
        }
        if (catleanLastWaitTick != tick - 1) {
            catleanWaitTicks = 0;
        }
        catleanLastWaitTick = tick;
        if (catleanWaitTicks >= safeMax) {
            catleanWaitTicks = 0;
            catleanLastWaitReleased = true;
            return true;
        }
        catleanWaitTicks++;
        catleanLastWaitReleased = false;
        return false;
    }

    private void resetCatleanWaitState() {
        catleanWaitTicks = 0;
        catleanWaitTargetId = Integer.MIN_VALUE;
        catleanLastWaitTick = Integer.MIN_VALUE;
        catleanLastWaitReleased = false;
    }

    private Rotation sentRotation(LocalPlayer player) {
        Rotation current = RotationManager.INSTANCE.getCurrentRotation();
        if (current != null) return current;
        Rotation server = RotationManager.INSTANCE.getServerRotation();
        if (server != null && server != Rotation.ZERO) return server;
        return new Rotation(player.getYRot(), player.getXRot(), true);
    }

    private boolean isAttackAlreadyPrepared(LocalPlayer player, Entity target) {
        return player.tickCount == lastPreparedAttackAge && target.getId() == lastPreparedTargetId;
    }

    private void markAttackPrepared(LocalPlayer player, Entity target) {
        lastPreparedAttackAge = player.tickCount;
        lastPreparedTargetId = target.getId();
    }

    private void resetPreparedAttack() {
        lastPreparedAttackAge = -1;
        lastPreparedTargetId = Integer.MIN_VALUE;
    }

    private void resetVulcan297State() {
        vulcan297JumpRecoveryTicks = 0;
        vulcan297LandingRecoveryTicks = 0;
        vulcan297WasAirborne = false;
    }

    public enum Mode implements EnumValue.AliasProvider {
        OFF,
        JUMP,
        PACKET,
        NO_GROUND,
        TIMER,
        VULCAN_297,
        GRIM_CATLEAN {
            @Override
            public List<String> aliases() {
                return List.of("catlean", "thunderhack");
            }
        }
    }

    public enum SelectionMode {
        SMART,
        IGNORE,
        ALWAYS
    }

    public enum StopSprintingMode {
        NONE,
        LEGIT,
        ON_NETWORK,
        ON_ATTACK
    }

    public enum PacketMode {
        VANILLA,
        NO_CHEAT_PLUS,
        FALLING,
        LOW,
        DOWN,
        GRIM,
        BLOCKSMC
    }

    public enum PacketType {
        POSITION,
        FULL
    }

}
