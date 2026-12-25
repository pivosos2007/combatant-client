/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player.simulation;

import combatant.client.util.player.effect.StatusEffectAccess;
import combatant.client.mixins.accessors.LivingEntityAccessor;
import combatant.client.mixins.accessors.EntityAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.client.player.LocalPlayer;
import combatant.client.util.world.observation.ClientWorldView;
import combatant.client.util.world.observation.WorldEntitySnapshot.EntityIdentity;
import combatant.client.util.world.observation.WorldObservationStamp;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Detached inputs to one prediction observation. Attributes, effects and pose are held constant over the horizon. */
public record PlayerActorState(WorldObservationStamp observation, EntityIdentity identity, int actorAge,
                               Pose pose, Motion motion, Profile profile) {

    /** Positions and bounds are in world blocks; velocity is in blocks/tick. */
    public record Motion(Vec3 position, Vec3 velocity, AABB bounds, double fallDistance,
                         boolean onGround, boolean gliding, boolean swimming, boolean touchingWater,
                         boolean submergedInWater, double waterHeight, double lavaHeight,
                         boolean horizontalCollision, boolean clipLedged, int jumpCooldown,
                         GroundSupport support) { }

    /** Null block means no selected support; noBlocks retains vanilla's previous search state. */
    public record GroundSupport(BlockPos block, boolean noBlocks) {
        public static final GroundSupport AIRBORNE = new GroundSupport(null, false);
        public GroundSupport {
            if (block != null) block = block.immutable();
        }
    }

    public record Profile(AABB poseBoundsAtOrigin, float eyeHeight, float yaw, float pitch,
                          float speed, double gravity, double jumpStrength, double jumpBoost,
                          float stepHeight, float frictionModifier, float airDragModifier,
                          float waterEfficiency, boolean sprinting, boolean flying, boolean spectator,
                          boolean passenger, boolean sneaking, boolean discardFriction,
                          boolean slowFalling, int levitationAmplifier, boolean dolphinsGrace,
                          boolean weaving) { }

    /** Local velocity is a physics state; remote position deltas remain an observed-motion estimate. */
    static Vec3 observedVelocity(Player player) {
        return player instanceof LocalPlayer ? player.getDeltaMovement()
                : player.position().subtract(player.xo, player.yo, player.zo);
    }

    static int jumpCooldown(Player player) {
        return ((LivingEntityAccessor) player).combatant$getJumpingCooldown();
    }

    /** Base vanilla profile only: do not invoke module step decisions from hypothetical simulation. */
    static float stepHeight(Player player) {
        float height = (float) player.getAttributeValue(Attributes.STEP_HEIGHT);
        return player.getControllingPassenger() instanceof Player ? Math.max(height, 1.0f) : height;
    }

    static PlayerActorState capture(Player player, ClientWorldView view) {
        var observation = view.observation();
        var identity = view.identity(player);
        var pose = player.getPose();
        return new PlayerActorState(observation, identity, player.tickCount, pose,
                captureMotion(player), captureProfile(player, pose));
    }

    boolean matches(Player player, ClientWorldView view) {
        return view.isObservationCurrent(observation) && !player.isRemoved()
                && player.tickCount == actorAge && player.getPose() == pose
                && captureMotion(player).equals(motion) && captureProfile(player, pose).equals(profile);
    }

    static Motion captureMotion(Player player) {
        return new Motion(player.position(), observedVelocity(player),
                player.getBoundingBox(), player.fallDistance, player.onGround(), player.isFallFlying(),
                player.isSwimming(), player.isInWater(), player.isUnderWater(), player.getFluidHeight(FluidTags.WATER), player.getFluidHeight(FluidTags.LAVA),
                player.horizontalCollision, false, jumpCooldown(player),
                new GroundSupport(player.mainSupportingBlockPos.orElse(null),
                        ((EntityAccessor) player).combatant$onGroundNoBlocks()));
    }

    static Profile captureProfile(Player player, Pose pose) {
        var levitation = StatusEffectAccess.get(player, MobEffects.LEVITATION);
        return new Profile(player.getDimensions(pose).makeBoundingBox(Vec3.ZERO),
                player.getEyeHeight(pose), player.getYRot(), player.getXRot(), player.getSpeed(),
                player.getGravity(), player.getAttributeValue(Attributes.JUMP_STRENGTH),
                player.getJumpBoostPower(), stepHeight(player),
                (float) player.getAttributeValue(Attributes.FRICTION_MODIFIER),
                (float) player.getAttributeValue(Attributes.AIR_DRAG_MODIFIER),
                (float) player.getAttributeValue(Attributes.WATER_MOVEMENT_EFFICIENCY),
                player.isSprinting(), player.getAbilities().flying, player.isSpectator(), player.isPassenger(),
                player.isShiftKeyDown(), player.shouldDiscardFriction(),
                StatusEffectAccess.has(player, MobEffects.SLOW_FALLING),
                levitation == null ? -1 : levitation.getAmplifier(),
                StatusEffectAccess.has(player, MobEffects.DOLPHINS_GRACE),
                StatusEffectAccess.has(player, MobEffects.WEAVING));
    }
}
