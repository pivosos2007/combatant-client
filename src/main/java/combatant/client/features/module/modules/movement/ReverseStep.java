/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;
import combatant.client.config.SettingId;
import java.util.List;
import combatant.client.config.values.BooleanGroupValue;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.PlayerJumpEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@ModuleInfo(
        id = "reversestep",
        displayName = "ReverseStep",
        category = ModuleCategory.MOVEMENT, subcategory = ModuleSubcategory.RAGE,
        description = "module.reversestep.description")
public final class ReverseStep extends Module {

    private static final Set<Block> UNWANTED_BLOCKS = Set.of(
            Blocks.WATER,
            Blocks.COBWEB,
            Blocks.POWDER_SNOW,
            Blocks.HAY_BLOCK,
            Blocks.SLIME_BLOCK
    );
    private static final double[] VULCAN_297_STEP_C_MOTION = {
            -0.5,
            -0.07850000262260437,
            -0.15530000627040863,
            -0.2305999994277954,
            -0.3043999969959259,
            -0.376800000667572,
            -0.44749999046325684,
            -0.5170999765396118,
            -0.5860000252723694,
            -0.6520000100135803,
            -0.7171000242233276,
            -0.7811999917030334,
            -0.843999981880188,
            -0.9054999947547913,
            -0.9657999873161316,
            -1.024899959564209,
            -1.082800030708313,
            -1.1395000219345093,
            -1.195099949836731,
            -1.2496000528335571,
            -1.3029999732971191,
            -1.3559999465942383,
            -1.406999945640564,
            -1.4570000171661377,
            -1.5069999694824219,
            -1.5549999475479126
    };
    private static final double VULCAN_297_GROUND_SEARCH_DISTANCE = 50.0;
    private static final double VULCAN_297_MIN_FALLING_MOTION = -0.01;
    private static final double VULCAN_297_EXTERNAL_UPWARD_MOTION = 0.02;
    private static final double VULCAN_297_SHORT_DROP_DISTANCE = 1.25;
    private static final double VULCAN_297_SHORT_DROP_MOTION = -0.49;
    private static final double VULCAN_297_FLIGHT_F_DECAY = 0.04;
    private static final double VULCAN_297_FLIGHT_F_SHORT_DROP_COST = 1.0;
    private static final double VULCAN_297_FLIGHT_F_AGGRESSIVE_LIMIT = 1.6;
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_CREATIVE = BooleanGroupValue.Member.of("creative", true);
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_FLIGHT = BooleanGroupValue.Member.of("flight", true);
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_GLIDING = BooleanGroupValue.Member.of("gliding", true);
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_EXPLOSION = BooleanGroupValue.Member.of("explosion", true);
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_LIQUID = BooleanGroupValue.Member.of("liquid", true);
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_VEHICLE = BooleanGroupValue.Member.of("vehicle", true);
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_RIPTIDE = BooleanGroupValue.Member.of("riptide", true);
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_SLEEPING = BooleanGroupValue.Member.of("sleeping", true);
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_VELOCITY = BooleanGroupValue.Member.of("velocity", true);
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_SLIME = BooleanGroupValue.Member.of("slime", true);
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_ENDER_PEARL = BooleanGroupValue.Member.of("ender_pearl", true);
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_ANVIL = BooleanGroupValue.Member.of("anvil", true);
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_END_ROD = BooleanGroupValue.Member.of("end_rod", true);
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_CHAIN = BooleanGroupValue.Member.of("chain", true);
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_DRIPSTONE = BooleanGroupValue.Member.of("dripstone", true);
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_JUMP_BOOST = BooleanGroupValue.Member.of("jump_boost", true);
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_CLIMBABLE = BooleanGroupValue.Member.of("climbable", true);
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_SCAFFOLDING = BooleanGroupValue.Member.of("scaffolding", true);
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_POWDER_SNOW = BooleanGroupValue.Member.of("powder_snow", true);
    private static final BooleanGroupValue.Member STEP_C_EXEMPT_SNOW = BooleanGroupValue.Member.of("snow", true);
    private final Minecraft mc = Minecraft.getInstance();
    @SettingId("mode") private final EnumValue<Mode> mode = new EnumValue<>("reverseStepMode", Mode.INSTANT, Mode.values());
    @SettingId("maximum_fall_distance") private final NumberValue<Float> maximumFallDistance =
            new NumberValue<Float>("reverseStepMaximumFallDistance", 1.0f, 1.0f, 50.0f);
    @SettingId("ticks") private final NumberValue<Integer> instantTicks =
            new NumberValue<Integer>("reverseStepInstantTicks", 20, 1, 40).visibleWhen(() -> mode.get() == Mode.INSTANT);
    @SettingId("simulate_falling") private final BooleanValue simulateFalling =
            new BooleanValue("reverseStepSimulateFalling", false).visibleWhen(() -> mode.get() == Mode.INSTANT);
    @SettingId("factor") private final NumberValue<Float> acceleratorFactor =
            new NumberValue<Float>("reverseStepAcceleratorFactor", 1.0f, 0.1f, 5.0f).visibleWhen(() -> mode.get() == Mode.ACCELERATOR);
    @SettingId("motion") private final NumberValue<Float> strictMotion =
            new NumberValue<Float>("reverseStepStrictMotion", 1.0f, 0.1f, 5.0f).visibleWhen(() -> mode.get() == Mode.STRICT);
    @SettingId("vulcan297_motion") private final NumberValue<Float> vulcan297Motion =
            new NumberValue<Float>("reverseStepVulcan297Motion", 0.65f, 0.08f, 1.55f).visibleWhen(() -> mode.get() == Mode.VULCAN_297);
    @SettingId("vulcan297_exempt_motion") private final NumberValue<Float> vulcan297ExemptMotion =
            new NumberValue<Float>("reverseStepVulcan297ExemptMotion", 1.0f, 0.08f, 2.0f).visibleWhen(() -> mode.get() == Mode.VULCAN_297);
    @SettingId("vulcan297_stepc_margin") private final NumberValue<Float> vulcan297StepCMargin =
            new NumberValue<Float>("reverseStepVulcan297StepCMargin", 0.004f, 0.0f, 0.05f).visibleWhen(() -> mode.get() == Mode.VULCAN_297);
    @SettingId("vulcan297_stepc_exempts") private final BooleanGroupValue vulcan297StepCExempts =
            new BooleanGroupValue("reverseStepVulcan297StepCExempts", vulcan297StepCExemptDefaults()).visibleWhen(() -> mode.get() == Mode.VULCAN_297);
    private boolean initiatedJump;
    private int vulcan297FallTicks;
    private boolean vulcan297Jumped;
    private boolean vulcan297GroundSeen;
    private boolean vulcan297ExternalAirState;
    private int vulcan297AirTicks;
    private double vulcan297FlightFRisk;

    private static List<BooleanGroupValue.Member> vulcan297StepCExemptDefaults() {
        return List.of(STEP_C_EXEMPT_CREATIVE, STEP_C_EXEMPT_FLIGHT, STEP_C_EXEMPT_GLIDING, STEP_C_EXEMPT_EXPLOSION, STEP_C_EXEMPT_LIQUID, STEP_C_EXEMPT_VEHICLE, STEP_C_EXEMPT_RIPTIDE, STEP_C_EXEMPT_SLEEPING, STEP_C_EXEMPT_VELOCITY, STEP_C_EXEMPT_SLIME, STEP_C_EXEMPT_ENDER_PEARL, STEP_C_EXEMPT_ANVIL, STEP_C_EXEMPT_END_ROD, STEP_C_EXEMPT_CHAIN, STEP_C_EXEMPT_DRIPSTONE, STEP_C_EXEMPT_JUMP_BOOST, STEP_C_EXEMPT_CLIMBABLE, STEP_C_EXEMPT_SCAFFOLDING, STEP_C_EXEMPT_POWDER_SNOW, STEP_C_EXEMPT_SNOW);
    }

    @Override
    public void onDisable() {
        initiatedJump = false;
        vulcan297FallTicks = 0;
        vulcan297Jumped = false;
        vulcan297GroundSeen = false;
        vulcan297ExternalAirState = false;
        vulcan297AirTicks = 0;
        vulcan297FlightFRisk = 0.0;
    }

    @EventHandler
    private void onPlayerJump(PlayerJumpEvent event) {
        if (!isEnabled()) {
            return;
        }

        if (mode.get() == Mode.VULCAN_297) {
            vulcan297Jumped = true;
            vulcan297FallTicks = 0;
        } else {
            initiatedJump = true;
        }
    }

    @EventHandler
    private void onGameTick(GameTickEvent event) {
        if (!isEnabled() || mc.player == null || mc.level == null) return;

        LocalPlayer player = mc.player;
        decayVulcan297Risk();
        if (player.onGround()) {
            initiatedJump = false;
            vulcan297FallTicks = 0;
            vulcan297Jumped = false;
            vulcan297GroundSeen = mode.get() == Mode.VULCAN_297;
            vulcan297ExternalAirState = false;
            vulcan297AirTicks = 0;
            return;
        }

        if (mode.get() == Mode.VULCAN_297) {
            if (vulcan297AirTicks == 0) {
                vulcan297ExternalAirState = !vulcan297GroundSeen
                        || vulcan297Jumped
                        || player.hurtTime > 0
                        || player.getDeltaMovement().y > VULCAN_297_EXTERNAL_UPWARD_MOTION;
            } else if (player.hurtTime > 0 || player.getDeltaMovement().y > VULCAN_297_EXTERNAL_UPWARD_MOTION) {
                vulcan297ExternalAirState = true;
            }

            vulcan297AirTicks++;

            if (vulcan297ExternalAirState) {
                vulcan297FallTicks = 0;
                return;
            }
        } else {
            vulcan297GroundSeen = false;
            vulcan297ExternalAirState = false;
            vulcan297AirTicks = 0;

            if (player.getDeltaMovement().y > 0.08) {
                initiatedJump = true;
            }

            if (initiatedJump) {
                return;
            }
            if (isFallingTooFar(player) || unwantedBlocksBelow(player)) {
                return;
            }
        }

        switch (mode.get()) {
            case INSTANT -> handleInstant(player);
            case STRICT -> {
                Vec3 velocity = player.getDeltaMovement();
                player.setDeltaMovement(velocity.x, -strictMotion.get(), velocity.z);
            }
            case ACCELERATOR -> {
                Vec3 velocity = player.getDeltaMovement();
                if (velocity.y < 0.0) {
                    player.setDeltaMovement(velocity.x, velocity.y * acceleratorFactor.get(), velocity.z);
                }
            }
            case VULCAN_297 -> handleVulcan297(player);
        }
    }

    private void handleInstant(LocalPlayer player) {
        BlockHitResult ground = raycastGround(player, maximumFallDistance.get());
        if (ground == null || ground.getType() != HitResult.Type.BLOCK || startsInsideGround(ground)) return;

        double targetY = ground.getLocation().y;
        if (targetY >= player.getY()) return;

        if (simulateFalling.get() && mc.getConnection() != null) {
            double startY = player.getY();
            int ticks = Math.max(1, instantTicks.get());
            for (int i = 1; i <= ticks; i++) {
                double progress = i / (double) ticks;
                double y = startY + (targetY - startY) * progress;
                mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(
                        player.getX(),
                        y,
                        player.getZ(),
                        i == ticks,
                        player.horizontalCollision
                ));
            }
        }

        player.setPos(player.getX(), targetY, player.getZ());
    }

    private void handleVulcan297(LocalPlayer player) {
        Vec3 velocity = player.getDeltaMovement();
        if (velocity.y >= VULCAN_297_MIN_FALLING_MOTION) {
            vulcan297FallTicks = 0;
            return;
        }

        double searchDistance = Math.min(maximumFallDistance.get(), VULCAN_297_GROUND_SEARCH_DISTANCE);
        BlockHitResult ground = raycastGround(player, searchDistance);
        if (ground == null || ground.getType() != HitResult.Type.BLOCK || startsInsideGround(ground)) return;

        double targetY = ground.getLocation().y;
        double distanceToGround = player.getY() - targetY;
        if (distanceToGround <= 0.0 || distanceToGround > searchDistance) return;

        vulcan297FallTicks = Math.min(vulcan297FallTicks + 1, VULCAN_297_STEP_C_MOTION.length - 1);

        boolean exempt = isVulcan297StepCExempt(player, ground.getBlockPos());
        double totalDropDistance = player.fallDistance + distanceToGround;
        boolean shortDrop = totalDropDistance <= VULCAN_297_SHORT_DROP_DISTANCE;
        double targetMotion;

        if (exempt) {
            targetMotion = -vulcan297ExemptMotion.get();
        } else if (shortDrop && vulcan297FallTicks == 1 && canUseVulcan297AggressiveShortDrop()) {
            targetMotion = Math.max(-vulcan297Motion.get(), VULCAN_297_SHORT_DROP_MOTION);
            vulcan297FlightFRisk += VULCAN_297_FLIGHT_F_SHORT_DROP_COST;
        } else {
            targetMotion = Math.max(-vulcan297Motion.get(), vulcan297SafeStepCMotion());
        }

        if (velocity.y > targetMotion) {
            player.setDeltaMovement(velocity.x, targetMotion, velocity.z);
        }
    }

    private double vulcan297SafeStepCMotion() {
        int index = Math.max(1, Math.min(vulcan297FallTicks, VULCAN_297_STEP_C_MOTION.length - 1));
        return VULCAN_297_STEP_C_MOTION[index] + vulcan297StepCMargin.get();
    }

    private boolean canUseVulcan297AggressiveShortDrop() {
        return vulcan297FlightFRisk < VULCAN_297_FLIGHT_F_AGGRESSIVE_LIMIT;
    }

    private void decayVulcan297Risk() {
        if (vulcan297FlightFRisk > 0.0) {
            vulcan297FlightFRisk = Math.max(0.0, vulcan297FlightFRisk - VULCAN_297_FLIGHT_F_DECAY);
        }
    }

    private boolean isVulcan297StepCExempt(LocalPlayer player, BlockPos groundPos) {
        if (player == null || mc.level == null) return false;

        if (vulcan297StepCExempts.get(STEP_C_EXEMPT_CREATIVE) && player.getAbilities().instabuild) return true;
        if (vulcan297StepCExempts.get(STEP_C_EXEMPT_FLIGHT) && player.getAbilities().flying) return true;
        if (vulcan297StepCExempts.get(STEP_C_EXEMPT_GLIDING) && player.isFallFlying()) return true;
        if (vulcan297StepCExempts.get(STEP_C_EXEMPT_EXPLOSION) && player.hurtTime > 0) return true;
        if (vulcan297StepCExempts.get(STEP_C_EXEMPT_LIQUID) && (player.isInWater() || player.isInLava())) return true;
        if (vulcan297StepCExempts.get(STEP_C_EXEMPT_VEHICLE) && player.isPassenger()) return true;
        if (vulcan297StepCExempts.get(STEP_C_EXEMPT_RIPTIDE) && player.isAutoSpinAttack()) return true;
        if (vulcan297StepCExempts.get(STEP_C_EXEMPT_SLEEPING) && player.isSleeping()) return true;
        if (vulcan297StepCExempts.get(STEP_C_EXEMPT_VELOCITY) && player.hurtTime > 0) return true;
        if (vulcan297StepCExempts.get(STEP_C_EXEMPT_ENDER_PEARL) && player.tickCount < 100) return true;
        if (vulcan297StepCExempts.get(STEP_C_EXEMPT_JUMP_BOOST) && player.hasEffect(MobEffects.JUMP_BOOST)) return true;
        if (vulcan297StepCExempts.get(STEP_C_EXEMPT_CLIMBABLE) && player.onClimbable()) return true;

        BlockPos feet = player.blockPosition();
        return isVulcan297StepCExemptBlock(feet)
                || isVulcan297StepCExemptBlock(feet.below())
                || isVulcan297StepCExemptBlock(groundPos);
    }

    private boolean isVulcan297StepCExemptBlock(BlockPos pos) {
        if (mc.level == null) return false;

        Block block = mc.level.getBlockState(pos).getBlock();
        return vulcan297StepCExempts.get(STEP_C_EXEMPT_SLIME) && block == Blocks.SLIME_BLOCK
                || vulcan297StepCExempts.get(STEP_C_EXEMPT_ANVIL) && block == Blocks.ANVIL
                || vulcan297StepCExempts.get(STEP_C_EXEMPT_END_ROD) && block == Blocks.END_ROD
                || vulcan297StepCExempts.get(STEP_C_EXEMPT_CHAIN) && block == Blocks.IRON_CHAIN
                || vulcan297StepCExempts.get(STEP_C_EXEMPT_DRIPSTONE) && block == Blocks.POINTED_DRIPSTONE
                || vulcan297StepCExempts.get(STEP_C_EXEMPT_SCAFFOLDING) && block == Blocks.SCAFFOLDING
                || vulcan297StepCExempts.get(STEP_C_EXEMPT_POWDER_SNOW) && block == Blocks.POWDER_SNOW
                || vulcan297StepCExempts.get(STEP_C_EXEMPT_SNOW) && block == Blocks.SNOW;
    }

    private boolean isFallingTooFar(LocalPlayer player) {
        if (player.fallDistance > maximumFallDistance.get()) {
            return true;
        }

        AABB box = player.getBoundingBox().move(0.0, -maximumFallDistance.get(), 0.0);
        return !mc.level.getBlockCollisions(player, box).iterator().hasNext();
    }

    private boolean unwantedBlocksBelow(LocalPlayer player) {
        BlockHitResult hit = raycastGround(player, 20.0);
        if (hit == null || hit.getType() != HitResult.Type.BLOCK) {
            return false;
        }

        BlockPos pos = hit.getBlockPos();
        Block block = mc.level.getBlockState(pos).getBlock();
        return UNWANTED_BLOCKS.contains(block);
    }

    /**
     * A ray that starts on the top face of a full block counts as starting inside it and reports a point about a
     * millimetre below the feet. Treating that as ground to drop onto sinks a player whose onGround flag is briefly
     * false (after a teleport or a server setback) into the floor on every tick, so it never lands again.
     */
    private static boolean startsInsideGround(BlockHitResult hit) {
        return hit.isInside();
    }

    private BlockHitResult raycastGround(LocalPlayer player, double distance) {
        HitResult result = mc.level.clip(new ClipContext(
                player.position(),
                player.position().add(0.0, -distance, 0.0),
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.ANY,
                player
        ));

        return result instanceof BlockHitResult blockHit ? blockHit : null;
    }

    public enum Mode {
        INSTANT,
        STRICT,
        ACCELERATOR,
        VULCAN_297
    }
}
