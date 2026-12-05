/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player.simulation;

import combatant.client.util.world.observation.ClientWorldView;
import combatant.client.util.world.observation.WorldBlockQueries;
import combatant.client.util.world.observation.WorldCollisionQueries;
import combatant.client.util.world.observation.WorldCollisionQueries.UnknownReason;
import combatant.client.util.world.observation.WorldEnvironmentQueries;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Client-thread binding for contextual vanilla queries. The actor is borrowed only for collision context. */
final class PlayerSimulationWorld {
    private final Player actor;
    private final ClientLevel level;
    private final ClientWorldView view;
    private final WorldCollisionQueries collision;
    private final WorldEnvironmentQueries environment;
    private final WorldBlockQueries.DependencyTracker dependencies;
    private final BorderBounds border;

    PlayerSimulationWorld(Player actor, ClientWorldView view) {
        this.actor = actor;
        this.level = (ClientLevel) actor.level();
        this.view = view;
        this.collision = view.collisions();
        this.environment = view.environment();
        this.dependencies = view.blocks().trackDependencies();
        this.border = BorderBounds.capture(level);
    }

    boolean scopeCurrent(PlayerActorState source) {
        return view.isObservationCurrent(source.observation()) && !actor.isRemoved()
                && actor.level() == level && actor.tickCount == source.actorAge();
    }

    boolean current(PlayerActorState source) {
        return scopeCurrent(source) && source.matches(actor, view)
                && border.equals(BorderBounds.capture(level)) && dependencies.current();
    }

    private record BorderBounds(double minX, double minZ, double maxX, double maxZ) {
        static BorderBounds capture(ClientLevel level) {
            var border = level.getWorldBorder();
            return new BorderBounds(border.getMinX(), border.getMinZ(), border.getMaxX(), border.getMaxZ());
        }
    }

    WorldBlockQueries.RegionDependencies dependencies() {
        return dependencies.snapshot();
    }

    BlockPos supportingBlock(AABB footprint, Vec3 position) {
        var result = collision.supportingBlock(actor, footprint, position, dependencies);
        if (result.status() == WorldCollisionQueries.Status.UNKNOWN) throw new Unavailable(result.reason());
        return result.block();
    }

    BlockState block(BlockPos pos) {
        requireKnown(pos);
        return level.getBlockState(pos);
    }

    FluidState fluid(BlockPos pos) {
        requireKnown(pos);
        return level.getFluidState(pos);
    }

    double fluidHeight(BlockPos pos, FluidState fluid) {
        requireKnown(pos);
        requireKnown(pos.above());
        return fluid.getHeight(level, pos);
    }

    boolean shapeEmpty(BlockPos pos, BlockState state) {
        if (!dependencies.capture(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
            throw new Unavailable(UnknownReason.SHAPE_DEPENDENCY);
        }
        return state.getCollisionShape(level, pos).isEmpty();
    }

    boolean noCollision(AABB box) {
        var result = collision.overlap(actor, box, WorldCollisionQueries.OverlapMode.EFFECTIVE, dependencies);
        if (result.status() == WorldCollisionQueries.Status.UNKNOWN) throw new Unavailable(result.reason());
        return result.status() == WorldCollisionQueries.Status.CLEAR;
    }

    Vec3 resolve(AABB box, Vec3 movement, boolean onGround, float stepHeight) {
        // Preserve the simulation's existing block/border-only clipping policy.
        var result = collision.resolveSteppedMovement(actor, box, movement, onGround, stepHeight,
                WorldCollisionQueries.MovementMode.BLOCKS_AND_BORDER, dependencies);
        if (result.status() == WorldCollisionQueries.Status.UNKNOWN) throw new Unavailable(result.reason());
        return result.displacement();
    }

    boolean canFallAtLeast(AABB box, double x, double z, double distance) {
        // Player.canFallAtLeast checks only the slab below the feet, not the whole moved body.
        double epsilon = 1.0E-7;
        return noCollision(new AABB(box.minX + epsilon + x, box.minY - distance - epsilon,
                box.minZ + epsilon + z, box.maxX - epsilon + x, box.minY, box.maxZ - epsilon + z));
    }

    boolean containsLiquidCells(AABB box) {
        var result = environment.containsLiquidCells(box, dependencies);
        if (result.status() == WorldCollisionQueries.Status.UNKNOWN) throw new Unavailable(result.reason());
        return result.status() == WorldCollisionQueries.Status.HIT;
    }

    WorldEnvironmentQueries.FluidMotion fluidMotion(AABB box) {
        var result = environment.fluidMotion(box, dependencies);
        if (!result.known()) throw new Unavailable(result.reason());
        return result;
    }

    private void requireKnown(BlockPos pos) {
        if (!dependencies.capture(pos, pos)) throw new Unavailable(UnknownReason.UNLOADED_CHUNK);
    }

    /** Aborts an unpublishable simulation step; previous immutable samples remain valid for their observation. */
    static final class Unavailable extends RuntimeException {
        private final UnknownReason reason;

        Unavailable(UnknownReason reason) {
            super(null, null, false, false);
            this.reason = reason;
        }

        UnknownReason reason() {
            return reason;
        }
    }
}
