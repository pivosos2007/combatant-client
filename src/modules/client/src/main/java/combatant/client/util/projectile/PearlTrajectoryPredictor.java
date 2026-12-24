/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.projectile;

import combatant.client.mixins.accessors.ProjectileStateAccessor;
import combatant.client.util.world.observation.ClientWorldView;
import combatant.client.util.world.observation.WorldCollisionQueries;
import combatant.client.util.world.observation.WorldCollisionQueries.TravelMedium;
import combatant.client.util.world.observation.WorldObservationStamp;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.List;

import static combatant.client.util.projectile.ProjectileTrajectory.*;

/** Owner-thread dry pearl predictor. Both sources use the same tick kernel and collision policy.
 * Entity targets are observed at their current bounds, not predicted future poses.
 */
public final class PearlTrajectoryPredictor {
    private static final double GRAVITY = 0.03;
    private static final double AIR_DRAG = 0.99f;
    private static final double THROW_ORIGIN_OFFSET = 0.1f;
    private static final double FLUID_BOX_EPSILON = 0.001;

    private PearlTrajectoryPredictor() { }

    public static ProjectileTrajectory observed(ThrownEnderpearl pearl, int horizon) {
        if (!(pearl.level() instanceof ClientLevel level)) throw new IllegalArgumentException("Not a client projectile");
        ClientWorldView view = ClientWorldView.of(level);
        if (pearl.isRemoved()) throw new IllegalArgumentException("Removed projectile");
        Source source = new Source(Origin.OBSERVED, view.identity(pearl), TrajectoryType.ENDER_PEARL,
                pearl.position(), new Vec3(pearl.xo, pearl.yo, pearl.zo), pearl.getDeltaMovement(),
                pearl.getBoundingBox(), pearl.tickCount, pearl.getGravity());
        boolean leftOwner = ((ProjectileStateAccessor) pearl).combatant$leftOwner();
        TravelMedium observedMedium = pearl.isInWater() ? TravelMedium.WATER
                : pearl.isInLava() ? TravelMedium.LAVA : TravelMedium.DRY;
        return simulate(level, view, source, pearl, pearl.getOwner(), leftOwner, observedMedium, pearl.noPhysics, horizon);
    }

    /** Nominal throw at the supplied physical tick rotation, without RNG or construction of an Entity. */
    public static ProjectileTrajectory nominal(Player shooter, float yaw, float pitch, int horizon) {
        if (!(shooter.level() instanceof ClientLevel level)) throw new IllegalArgumentException("Not a client player");
        ClientWorldView view = ClientWorldView.of(level);
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) throw new IllegalArgumentException("Invalid launch rotation");
        Vec3 position = new Vec3(shooter.getX(), shooter.getEyeY() - THROW_ORIGIN_OFFSET, shooter.getZ());
        float yawRadians = yaw * ((float) Math.PI / 180.0f);
        float pitchRadians = pitch * ((float) Math.PI / 180.0f);
        Vec3 velocity = new Vec3(-Mth.sin(yawRadians) * Mth.cos(pitchRadians), -Mth.sin(pitchRadians),
                Mth.cos(yawRadians) * Mth.cos(pitchRadians)).normalize().scale(EnderpearlItem.PROJECTILE_SHOOT_POWER);
        Vec3 movement = shooter.getKnownMovement();
        velocity = velocity.add(movement.x, shooter.onGround() ? 0.0 : movement.y, movement.z);
        AABB bounds = EntityTypes.ENDER_PEARL.getDimensions().makeBoundingBox(position);
        Source source = new Source(Origin.NOMINAL_LAUNCH, view.identity(shooter), TrajectoryType.ENDER_PEARL,
                position, position, velocity, bounds, 0, GRAVITY);
        return simulate(level, view, source, null, shooter, false, TravelMedium.DRY, false, horizon);
    }

    private static ProjectileTrajectory simulate(ClientLevel level, ClientWorldView view, Source source,
                                                 ThrownEnderpearl observed, Entity owner, boolean leftOwner,
                                                 TravelMedium initialMedium, boolean noPhysics, int horizon) {
        if (horizon < 0) throw new IllegalArgumentException("Negative prediction horizon");
        WorldObservationStamp stamp = view.observation();
        WorldCollisionQueries queries = view.collisions();
        Vec3 position = source.position(), velocity = source.velocity();
        AABB bounds = source.bounds();
        List<Sample> samples = new ArrayList<>();
        samples.add(new Sample(0.0, position, velocity, initialMedium));
        if (noPhysics || !Double.isFinite(source.gravity())) {
            return result(stamp, source, samples, Termination.UNSUPPORTED_STATE, initialMedium, null);
        }
        if (initialMedium != TravelMedium.DRY) {
            return result(stamp, source, samples, Termination.UNSUPPORTED_MEDIUM, initialMedium, null);
        }
        for (int tick = 0; tick < horizon; tick++) {
            var step = ProjectileFlightStep.throwable(velocity, AIR_DRAG, source.gravity());
            Vec3 end = position.add(step.displacement());
            CollisionContext context = observed == null ? CollisionContext.positionContext(position.y)
                    : CollisionContext.withPosition(observed, position.y);
            var block = queries.ray(position, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, context, true);
            if (block.status() == WorldCollisionQueries.Status.UNKNOWN) {
                return result(stamp, source, samples, Termination.UNKNOWN_WORLD, TravelMedium.UNKNOWN, null);
            }
            boolean blockHit = block.status() == WorldCollisionQueries.Status.HIT;
            Vec3 terminal = blockHit ? block.position() : end;
            AABB candidates = bounds.expandTowards(step.displacement()).inflate(1.0);
            final boolean canHitOwner = leftOwner;
            // The vanilla float-margin overload is the actual ThrowableProjectile hit-test path.
            float margin = (float) Math.max(0.0, Math.min(0.3f, ((long) source.ageTicks() + tick - 2L) / 20.0f));
            var entity = ProjectileUtil.getEntityHitResult(level, observed, position, terminal, candidates,
                    target -> !target.isRemoved() && target.canBeHitByProjectile()
                            && (owner == null || canHitOwner || !owner.isPassengerOfSameVehicle(target)), margin);
            if (entity != null) terminal = entity.getLocation();
            Vec3 travel = terminal.subtract(position);
            TravelMedium medium = queries.travelMedium(bounds.deflate(FLUID_BOX_EPSILON), travel);
            if (medium != TravelMedium.DRY) {
                return result(stamp, source, samples, medium == TravelMedium.UNKNOWN ? Termination.UNKNOWN_WORLD
                        : Termination.UNSUPPORTED_MEDIUM, medium, null);
            }
            if (entity != null || blockHit) {
                double full = step.displacement().lengthSqr();
                double fraction = full == 0.0 ? 0.0 : Math.clamp(travel.dot(step.displacement()) / full, 0.0, 1.0);
                double time = tick + fraction;
                samples.add(new Sample(time, terminal, step.nextVelocity(), TravelMedium.DRY));
                Impact impact = entity != null
                        ? new Impact(time, terminal, null, null, view.identity(entity.getEntity()), false)
                        : new Impact(time, terminal, block.face(), block.block(), null, block.border());
                return result(stamp, source, samples, entity != null ? Termination.HIT_ENTITY : Termination.HIT_BLOCK,
                        TravelMedium.DRY, impact);
            }
            position = end;
            velocity = step.nextVelocity();
            bounds = bounds.move(step.displacement());
            samples.add(new Sample(tick + 1.0, position, velocity, TravelMedium.DRY));
            if (!leftOwner) leftOwner = outsideOwner(owner, bounds.expandTowards(velocity).inflate(1.0));
        }
        return result(stamp, source, samples, Termination.HORIZON, TravelMedium.DRY, null);
    }

    private static boolean outsideOwner(Entity owner, AABB bounds) {
        return owner == null || owner.getRootVehicle().getSelfAndPassengers().filter(EntitySelector.CAN_BE_PICKED)
                .noneMatch(entity -> bounds.intersects(entity.getBoundingBox()));
    }

    private static ProjectileTrajectory result(WorldObservationStamp stamp, Source source, List<Sample> samples,
                                               Termination termination, TravelMedium medium, Impact impact) {
        return new ProjectileTrajectory(stamp, source, samples, termination, medium, impact);
    }
}
