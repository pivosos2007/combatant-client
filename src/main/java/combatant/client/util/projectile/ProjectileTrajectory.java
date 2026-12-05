/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.projectile;

import combatant.client.util.world.observation.WorldCollisionQueries.TravelMedium;
import combatant.client.util.world.observation.WorldEntitySnapshot.EntityIdentity;
import combatant.client.util.world.observation.WorldObservationStamp;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Detached trajectory in discrete physics time. Non-impact termination never carries an impact. */
public record ProjectileTrajectory(WorldObservationStamp observation, Source source, List<Sample> samples,
                                   Termination termination, TravelMedium terminalMedium, Impact impact) {
    public ProjectileTrajectory {
        samples = List.copyOf(samples);
    }

    public enum Origin { OBSERVED, NOMINAL_LAUNCH }
    public enum Confidence { OBSERVED_STATE_ESTIMATE, NOMINAL_ZERO_SPREAD }

    /** Neither mode predicts future target movement or server corrections. */
    public Confidence confidence() {
        return source.origin() == Origin.OBSERVED ? Confidence.OBSERVED_STATE_ESTIMATE : Confidence.NOMINAL_ZERO_SPREAD;
    }
    public enum Termination { HIT_BLOCK, HIT_ENTITY, HORIZON, UNKNOWN_WORLD, UNSUPPORTED_MEDIUM, UNSUPPORTED_STATE }

    /** Velocity is blocks/tick. The source actor is the projectile for OBSERVED and the shooter for NOMINAL_LAUNCH. */
    public record Source(Origin origin, EntityIdentity actor, TrajectoryType type, Vec3 position,
                         Vec3 previousPosition, Vec3 velocity, AABB bounds, int ageTicks, double gravity) { }

    public record Sample(double elapsedTicks, Vec3 position, Vec3 velocity, TravelMedium medium) { }

    public record Impact(double elapsedTicks, Vec3 position, Direction face, BlockPos block,
                         EntityIdentity entity, boolean worldBorder) { }
}
