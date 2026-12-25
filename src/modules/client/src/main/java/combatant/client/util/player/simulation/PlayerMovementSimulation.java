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

package combatant.client.util.player.simulation;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import combatant.client.util.world.observation.WorldBlockQueries;
import combatant.client.util.entity.simulation.ActorPredictionSeries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import combatant.client.mixins.accessors.EntityInvoker;
import combatant.client.util.player.ElytraFlightPhysics;
import combatant.client.util.player.MovementUtil;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.features.MovementCorrection;

abstract class PlayerMovementSimulation implements ActorPredictionSeries.Stepper<PlayerSimulationCache.SimulatedPlayerSnapshot> {
    private final PlayerActorState source;
    private final PlayerActorState.Profile profile;
    private final PlayerSimulationWorld world;
    private final SimulatedInput input;
    private final double forcedJumpMotion;
    private final float yaw;
    private final float pitch;
    private final boolean sprinting;
    private Vec3 pos;
    private Vec3 velocity;
    private AABB boundingBox;
    private boolean onGround;
    private boolean jumping;
    private boolean gliding;
    private double fallDistance;
    private boolean horizontalCollision;
    private boolean clipLedged;
    private boolean touchingWater;
    private boolean submergedInWater;
    private boolean swimming;
    private double waterHeight;
    private double lavaHeight;
    private int jumpingCooldown;
    private PlayerActorState.GroundSupport support;

    PlayerMovementSimulation(PlayerActorState source, PlayerSimulationWorld world, SimulatedInput input,
                             double forcedJumpMotion) {
        this.source = source;
        this.profile = source.profile();
        this.world = world;
        this.forcedJumpMotion = forcedJumpMotion;
        var motion = source.motion();
        this.pos = motion.position();
        this.velocity = motion.velocity();
        this.boundingBox = motion.bounds();
        Rotation simulatedRotation = resolveSimulationRotation();
        this.yaw = simulatedRotation.yaw();
        this.pitch = simulatedRotation.pitch();
        this.sprinting = profile.sprinting();
        this.onGround = motion.onGround();
        this.fallDistance = motion.fallDistance();
        this.gliding = motion.gliding();
        this.swimming = motion.swimming();
        this.touchingWater = motion.touchingWater();
        this.submergedInWater = motion.submergedInWater();
        this.waterHeight = motion.waterHeight();
        this.lavaHeight = motion.lavaHeight();
        this.horizontalCollision = motion.horizontalCollision();
        this.clipLedged = motion.clipLedged();
        this.jumpingCooldown = motion.jumpCooldown();
        this.support = motion.support();
        this.input = input;
    }

    private Rotation resolveSimulationRotation() {
        if (!(this instanceof LocalPlayerSimulation)) {
            return MovementUtil.resolveMovementRotation(null, MovementCorrection.OFF,
                    profile.yaw(), profile.pitch());
        }
        var target = RotationManager.INSTANCE.getActiveRotationTarget();
        return MovementUtil.resolveMovementRotation(
                RotationManager.INSTANCE.getCurrentRotation(),
                target != null ? target.movementCorrection : MovementCorrection.OFF,
                profile.yaw(),
                profile.pitch()
        );
    }

    PlayerActorState source() {
        return source;
    }

    @Override
    public boolean current() {
        return world.current(source);
    }

    @Override
    public boolean scopeCurrent() {
        return world.scopeCurrent(source);
    }

    @Override
    public WorldBlockQueries.RegionDependencies dependencies() {
        return world.dependencies();
    }

    @Override
    public void tick() {
        clipLedged = false;

        updateWaterState();
        updateSubmergedInWaterState();
        updateSwimming();
        applyBubbleColumnEffects();

        if (jumpingCooldown > 0) {
            jumpingCooldown--;
        }

        jumping = input.jump();

        boolean stopHorizontal = velocity.horizontalDistanceSqr() < 9.0E-6;
        double vx = stopHorizontal ? 0.0 : velocity.x;
        double vy = Math.abs(velocity.y) < 0.003 ? 0.0 : velocity.y;
        double vz = stopHorizontal ? 0.0 : velocity.z;
        velocity = new Vec3(vx, vy, vz);

        if (jumping && shouldSwimInFluids()) {
            double fluidHeight = isInLava() ? lavaHeight : waterHeight;
            boolean inWater = touchingWater && fluidHeight > 0.0;
            double swimHeight = getSwimHeight();

            if (!inWater || onGround && !(fluidHeight > swimHeight)) {
                if (!isInLava() || onGround && !(fluidHeight > swimHeight)) {
                    if ((onGround || inWater && fluidHeight <= swimHeight) && jumpingCooldown == 0) {
                        jump();
                        jumpingCooldown = 10;
                    }
                } else {
                    swimUpward();
                }
            } else {
                swimUpward();
            }
        } else {
            jumpingCooldown = 0;
        }

        // LivingEntity.aiStep resets fall distance for these effects, not the ground contact flag.
        if (profile.slowFalling() || profile.levitationAmplifier() >= 0) {
            fallDistance = 0.0;
        }

        travel(new Vec3(input.movementSideways() * 0.98f, 0.0, input.movementForward() * 0.98f));
    }

    private void jump() {
        double jumpVelocity = Double.isFinite(forcedJumpMotion) ? forcedJumpMotion
                : (float) profile.jumpStrength() * (float) getJumpVelocityMultiplier()
                        + (float) profile.jumpBoost();
        if (jumpVelocity <= 1.0E-5) {
            return;
        }

        velocity = new Vec3(velocity.x, Math.max(jumpVelocity, velocity.y), velocity.z);

        if (sprinting) {
            float yawRadians = yaw * Mth.DEG_TO_RAD;
            velocity = velocity.add(-Mth.sin(yawRadians) * 0.2, 0.0, Mth.cos(yawRadians) * 0.2);
        }
    }

    private double getJumpVelocityMultiplier() {
        BlockPos feetPos = BlockPos.containing(pos);
        float feet = world.block(feetPos).getBlock().getJumpFactor();
        float floor = world.block(getVelocityAffectingPos()).getBlock().getJumpFactor();
        return feet == 1.0f ? floor : feet;
    }

    private void travel(Vec3 movementInput) {
        if (swimming && !profile.passenger()) {
            double lookY = getRotationVector().y;
            double climb = lookY < -0.2 ? 0.085 : 0.06;
            BlockPos fluidPos = BlockPos.containing(pos.x, pos.y + 0.9, pos.z);
            if (lookY <= 0.0 || jumping || !world.fluid(fluidPos).isEmpty()) {
                velocity = velocity.add(0.0, (lookY - velocity.y) * climb, 0.0);
            }
        }

        if ((touchingWater || isInLava()) && shouldSwimInFluids()) {
            travelInFluid(movementInput);
            return;
        }

        if (shouldUseRemoteFlightPhysics()) {
            travelRemoteFlight(movementInput);
            return;
        }

        if (gliding) {
            travelGliding(movementInput);
            return;
        }

        travelMidAir(movementInput);
    }

    protected boolean shouldUseRemoteFlightPhysics() {
        return false;
    }

    protected boolean shouldHoldVerticalMotion() {
        return false;
    }

    RemotePlayerObservation.MotionKind motionKind() {
        return RemotePlayerObservation.MotionKind.NORMAL;
    }

    private void travelRemoteFlight(Vec3 movementInput) {
        updateVelocity(0.045f, movementInput);

        if (shouldHoldVerticalMotion() && Math.abs(velocity.y) < 0.12) {
            velocity = new Vec3(velocity.x, 0.0, velocity.z);
        }

        move(velocity);

        double yDrag = shouldHoldVerticalMotion() ? 0.35 : 0.91;
        velocity = velocity.multiply(0.91, yDrag, 0.91);

        if (shouldHoldVerticalMotion() && Math.abs(velocity.y) < 0.015) {
            velocity = new Vec3(velocity.x, 0.0, velocity.z);
        }

        fallDistance = 0.0;
        setSimulatedOnGround(false);
    }

    private void travelMidAir(Vec3 movementInput) {
        float slipperiness = onGround ? modifiedFriction(
                world.block(getVelocityAffectingPos()).getBlock().getFriction(), profile.frictionModifier()) : 1.0f;
        float friction = slipperiness * modifiedFriction(0.91f, profile.airDragModifier());

        Vec3 movedVelocity = applyMovementInput(movementInput, slipperiness);
        double y = movedVelocity.y;
        if (profile.levitationAmplifier() >= 0) {
            y += (0.05 * (profile.levitationAmplifier() + 1) - movedVelocity.y) * 0.2;
        } else {
            y -= getEffectiveGravity();
        }

        if (profile.discardFriction()) {
            velocity = new Vec3(movedVelocity.x, y, movedVelocity.z);
        } else {
            velocity = new Vec3(movedVelocity.x * friction, y * modifiedFriction(0.98f, profile.airDragModifier()), movedVelocity.z * friction);
        }
    }

    private void travelInFluid(Vec3 movementInput) {
        boolean falling = velocity.y <= 0.0;
        double y = pos.y;
        double gravity = getEffectiveGravity();

        if (touchingWater) {
            travelInWater(movementInput, gravity, falling, y);
        } else {
            travelInLava(movementInput, gravity, falling, y);
        }
    }

    private void travelGliding(Vec3 movementInput) {
        if (isClimbing()) {
            travelMidAir(movementInput);
            gliding = false;
            return;
        }

        velocity = calcGlidingVelocity(velocity);
        move(velocity);
    }

    private Vec3 calcGlidingVelocity(Vec3 oldVelocity) {
        return ElytraFlightPhysics.glide(oldVelocity, getRotationVector(), pitch, getEffectiveGravity());
    }

    private void travelInWater(Vec3 movementInput, double gravity, boolean falling, double y) {
        float movementMultiplier = sprinting ? 0.9f : 0.8f;
        float acceleration = 0.02f;
        float waterEfficiency = profile.waterEfficiency();
        if (!onGround) {
            waterEfficiency *= 0.5f;
        }

        if (waterEfficiency > 0.0f) {
            movementMultiplier += (0.54600006f - movementMultiplier) * waterEfficiency;
            acceleration += (profile.speed() - acceleration) * waterEfficiency;
        }

        if (profile.dolphinsGrace()) {
            movementMultiplier = 0.96f;
        }

        updateVelocity(acceleration, movementInput);
        move(velocity);

        Vec3 movedVelocity = velocity;
        if (horizontalCollision && isClimbing()) {
            movedVelocity = new Vec3(movedVelocity.x, 0.2, movedVelocity.z);
        }

        movedVelocity = movedVelocity.multiply(movementMultiplier, 0.8f, movementMultiplier);
        velocity = applyFluidMovingSpeed(gravity, falling, movedVelocity);
        resetVerticalVelocityInFluid(y);
    }

    private void travelInLava(Vec3 movementInput, double gravity, boolean falling, double y) {
        updateVelocity(0.02f, movementInput);
        move(velocity);
        if (lavaHeight <= getSwimHeight()) {
            velocity = velocity.multiply(0.5, 0.8f, 0.5);
            velocity = applyFluidMovingSpeed(gravity, falling, velocity);
        } else {
            velocity = velocity.scale(0.5);
        }

        if (gravity != 0.0) {
            velocity = velocity.add(0.0, -gravity / 4.0, 0.0);
        }

        resetVerticalVelocityInFluid(y);
    }

    private static float modifiedFriction(float base, float modifier) {
        return Math.clamp(1.0f - (1.0f - base) * modifier, 0.0f, 1.0f);
    }

    private float getMovementSpeed(float slipperiness) {
        if (onGround) {
            return slipperiness > 0.6 ? profile.speed() * (0.21600002f / (slipperiness * slipperiness * slipperiness))
                    : profile.speed();
        }

        return sprinting ? 0.025999999f : 0.02f;
    }

    private void updateVelocity(float speed, Vec3 movementInput) {
        Vec3 added = EntityInvoker.combatant$movementInputToVelocity(movementInput, speed, yaw);
        velocity = velocity.add(added);
    }

    private Vec3 applyMovementInput(Vec3 movementInput, float slipperiness) {
        updateVelocity(getMovementSpeed(slipperiness), movementInput);
        velocity = applyClimbingSpeed(velocity);
        velocity = applyWebSpeed(velocity);
        move(adjustMovementForSneaking(velocity));
        Vec3 movedVelocity = velocity;
        if ((horizontalCollision || jumping) && isClimbing()) {
            movedVelocity = new Vec3(movedVelocity.x, 0.2, movedVelocity.z);
        }
        return movedVelocity;
    }

    private Vec3 adjustMovementForSneaking(Vec3 movement) {
        if (profile.flying() || movement.y > 0.0 || !shouldConsiderLedgeClipping()) {
            return movement;
        }

        double x = movement.x;
        double z = movement.z;
        while (x != 0.0 && world.canFallAtLeast(boundingBox, x, 0.0, profile.stepHeight())) {
            if (x < 0.05 && x >= -0.05) {
                x = 0.0;
            } else if (x > 0.0) {
                x -= 0.05;
            } else {
                x += 0.05;
            }
        }

        while (z != 0.0 && world.canFallAtLeast(boundingBox, 0.0, z, profile.stepHeight())) {
            if (z < 0.05 && z >= -0.05) {
                z = 0.0;
            } else if (z > 0.0) {
                z -= 0.05;
            } else {
                z += 0.05;
            }
        }

        while (x != 0.0 && z != 0.0 && world.canFallAtLeast(boundingBox, x, z, profile.stepHeight())) {
            if (x < 0.05 && x >= -0.05) {
                x = 0.0;
            } else if (x > 0.0) {
                x -= 0.05;
            } else {
                x += 0.05;
            }

            if (z < 0.05 && z >= -0.05) {
                z = 0.0;
            } else if (z > 0.0) {
                z -= 0.05;
            } else {
                z += 0.05;
            }
        }

        if (movement.x != x || movement.z != z) {
            clipLedged = true;
        }

        if (shouldClipAtLedge()) {
            return new Vec3(x, movement.y, z);
        }

        return movement;
    }

    private boolean shouldClipAtLedge() {
        return input.sneak();
    }

    private boolean shouldConsiderLedgeClipping() {
        return onGround || fallDistance < profile.stepHeight() && !world.canFallAtLeast(
                boundingBox, 0.0, 0.0, profile.stepHeight() - fallDistance);
    }

    private Vec3 applyClimbingSpeed(Vec3 motion) {
        if (!isClimbing()) {
            return motion;
        }

        double x = Math.clamp(motion.x, -0.15f, 0.15f);
        double z = Math.clamp(motion.z, -0.15f, 0.15f);
        double y = Math.max(motion.y, -0.15f);
        if (y < 0.0 && profile.sneaking()) {
            y = 0.0;
        }
        return new Vec3(x, y, z);
    }

    private void move(Vec3 movement) {
        Vec3 adjusted = movement.lengthSqr() == 0.0
                ? movement
                : world.resolve(boundingBox, movement, onGround, profile.stepHeight());

        if (adjusted.lengthSqr() > 1.0E-7 || movement.lengthSqr() - adjusted.lengthSqr() < 1.0E-7) {
            pos = pos.add(adjusted);
            boundingBox = profile.poseBoundsAtOrigin().move(pos);
        }

        boolean xCollision = movement.x != adjusted.x;
        boolean yCollision = movement.y != adjusted.y;
        boolean zCollision = movement.z != adjusted.z;
        horizontalCollision = xCollision || zCollision;
        onGround = yCollision && movement.y < 0.0;
        updateSupportingBlock(adjusted);
        if (onGround) {
            fallDistance = 0.0;
        } else if (adjusted.y < 0.0) {
            fallDistance -= adjusted.y;
        }

        if (xCollision || zCollision || yCollision) {
            velocity = new Vec3(
                    xCollision ? 0.0 : velocity.x,
                    yCollision ? 0.0 : velocity.y,
                    zCollision ? 0.0 : velocity.z
            );
        }

        float velocityMultiplier = getVelocityMultiplier();
        velocity = new Vec3(velocity.x * velocityMultiplier, velocity.y, velocity.z * velocityMultiplier);
    }

    private void updateSupportingBlock(Vec3 displacement) {
        if (!onGround) {
            support = PlayerActorState.GroundSupport.AIRBORNE;
            return;
        }
        BlockPos block = world.supportingBlock(boundingBox, pos);
        if (block == null && !support.noBlocks()) {
            block = world.supportingBlock(boundingBox.move(-displacement.x, 0.0, -displacement.z), pos);
        }
        support = new PlayerActorState.GroundSupport(block, block == null);
    }

    private BlockPos getVelocityAffectingPos() {
        float offset = 0.500001f;
        BlockPos block = support.block();
        if (block == null) return BlockPos.containing(pos.x, pos.y - offset, pos.z);
        BlockState state = world.block(block);
        if (state.is(BlockTags.WALLS) || state.getBlock() instanceof FenceGateBlock) return block;
        return block.atY(Mth.floor(pos.y - offset));
    }

    private double getEffectiveGravity() {
        double gravity = profile.gravity();
        if (velocity.y <= 0.0 && profile.slowFalling()) {
            return Math.min(gravity, 0.01);
        }
        return gravity;
    }

    private boolean shouldSwimInFluids() {
        return !profile.flying();
    }

    private boolean isInLava() {
        return lavaHeight > 0.0;
    }

    private double getSwimHeight() {
        return profile.eyeHeight() < 0.4f ? 0.0 : 0.4;
    }

    private boolean isClimbing() {
        if (profile.flying() || profile.spectator()) {
            return false;
        }

        BlockPos blockPos = BlockPos.containing(pos);
        BlockState blockState = world.block(blockPos);
        if (gliding && blockState.is(BlockTags.CAN_GLIDE_THROUGH)) {
            return false;
        }
        if (blockState.is(BlockTags.CLIMBABLE)) {
            return true;
        }
        return blockState.getBlock() instanceof TrapDoorBlock && canEnterTrapdoor(blockPos, blockState);
    }

    private Vec3 applyWebSpeed(Vec3 motion) {
        BlockState state = world.block(BlockPos.containing(pos));
        if (!state.is(Blocks.COBWEB)) {
            return motion;
        }

        if (profile.weaving()) {
            return motion.multiply(0.5, 0.25, 0.5);
        }

        return motion.multiply(0.25, 0.05, 0.25);
    }

    private void swimUpward() {
        velocity = velocity.add(0.0, 0.04f, 0.0);
    }

    private Vec3 applyFluidMovingSpeed(double gravity, boolean falling, Vec3 motion) {
        if (gravity != 0.0 && !sprinting) {
            double y = falling && Math.abs(motion.y - 0.005) >= 0.003 && Math.abs(motion.y - gravity / 16.0) < 0.003
                    ? -0.003
                    : motion.y - gravity / 16.0;
            return new Vec3(motion.x, y, motion.z);
        }

        return motion;
    }

    private void resetVerticalVelocityInFluid(double y) {
        if (horizontalCollision && doesNotCollide(velocity.x, velocity.y + 0.6f - pos.y + y, velocity.z)) {
            velocity = new Vec3(velocity.x, 0.3f, velocity.z);
        }
    }

    private boolean doesNotCollide(double offsetX, double offsetY, double offsetZ) {
        AABB moved = boundingBox.move(offsetX, offsetY, offsetZ);
        return world.noCollision(moved) && !world.containsLiquidCells(moved);
    }

    private void updateWaterState() {
        var fluids = world.fluidMotion(boundingBox.deflate(0.001));
        waterHeight = fluids.water().height();
        lavaHeight = fluids.lava().height();
        touchingWater = fluids.water().present();
        if (fluids.water().present()) applyFluidFlow(fluids.water().meanFlow(), 0.014);
        if (fluids.lava().present()) applyFluidFlow(fluids.lava().meanFlow(), 0.0023333333333333335);
    }

    private void updateSubmergedInWaterState() {
        double eyeY = pos.y + profile.eyeHeight();
        BlockPos blockPos = BlockPos.containing(pos.x, eyeY, pos.z);
        FluidState fluidState = world.fluid(blockPos);
        double fluidY = blockPos.getY() + world.fluidHeight(blockPos, fluidState);
        submergedInWater = fluidState.is(FluidTags.WATER) && fluidY > eyeY;
    }

    private void updateSwimming() {
        if (profile.flying()) {
            swimming = false;
            return;
        }

        if (swimming) {
            swimming = sprinting && touchingWater && !profile.passenger();
        } else {
            FluidState state = world.fluid(BlockPos.containing(pos));
            swimming = sprinting && submergedInWater && !profile.passenger() && state.is(FluidTags.WATER);
        }
    }

    private void applyFluidFlow(Vec3 meanFlow, double speed) {
        Vec3 addedVelocity = meanFlow.scale(speed);
        if (Math.abs(velocity.x) < 0.003 && Math.abs(velocity.z) < 0.003 && addedVelocity.length() < 0.0045) {
            addedVelocity = addedVelocity.normalize().scale(0.0045);
        }
        if (addedVelocity.lengthSqr() > 0.0) {
            velocity = velocity.add(addedVelocity);
        }
    }

    private void applyBubbleColumnEffects() {
        BlockPos pos = BlockPos.containing(this.pos);
        BlockState state = world.block(pos);
        if (!state.is(Blocks.BUBBLE_COLUMN)) {
            return;
        }

        BlockState above = world.block(pos.above());
        boolean surface = world.shapeEmpty(pos.above(), above) && above.getFluidState().isEmpty();
        boolean drag = state.getValue(BubbleColumnBlock.DRAG_DOWN);

        double y;
        if (surface) {
            y = drag ? Math.max(-0.9, velocity.y - 0.03) : Math.min(1.8, velocity.y + 0.1);
        } else {
            y = drag ? Math.max(-0.3, velocity.y - 0.03) : Math.min(0.7, velocity.y + 0.06);
            onGround = true;
        }

        velocity = new Vec3(velocity.x, y, velocity.z);
    }

    private float getVelocityMultiplier() {
        if (profile.flying() || gliding) {
            return 1.0f;
        }

        BlockState state = world.block(BlockPos.containing(pos));
        float multiplier = state.getBlock().getSpeedFactor();
        if (!state.is(Blocks.WATER) && !state.is(Blocks.BUBBLE_COLUMN)) {
            if (multiplier == 1.0f) {
                multiplier = world.block(getVelocityAffectingPos()).getBlock().getSpeedFactor();
            }
        }
        return multiplier;
    }

    private boolean canEnterTrapdoor(BlockPos pos, BlockState state) {
        if (!(Boolean) state.getValue(TrapDoorBlock.OPEN)) {
            return false;
        }

        BlockState belowState = world.block(pos.below());
        return belowState.is(Blocks.LADDER) && belowState.getValue(LadderBlock.FACING) == state.getValue(TrapDoorBlock.FACING);
    }

    private Vec3 getRotationVector() {
        return Vec3.directionFromRotation(pitch, yaw);
    }

    protected void setSimulatedVelocity(Vec3 velocity) {
        this.velocity = velocity;
    }

    protected void setSimulatedFallDistance(double fallDistance) {
        this.fallDistance = fallDistance;
    }

    protected void setSimulatedOnGround(boolean onGround) {
        this.onGround = onGround;
        if (!onGround) support = PlayerActorState.GroundSupport.AIRBORNE;
    }

    protected void setSimulatedGliding(boolean gliding) {
        this.gliding = gliding;
    }

    @Override
    public PlayerSimulationCache.SimulatedPlayerSnapshot snapshot() {
        return new PlayerSimulationCache.SimulatedPlayerSnapshot(motion());
    }

    PlayerActorState.Motion motion() {
        return new PlayerActorState.Motion(pos, velocity, boundingBox, fallDistance, onGround, gliding,
                swimming, touchingWater, submergedInWater, waterHeight, lavaHeight, horizontalCollision,
                clipLedged, jumpingCooldown, support);
    }
}
