/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.entity.simulation;

import combatant.client.util.world.observation.ClientWorldView;
import combatant.client.util.world.observation.BlockShapeCacheEpoch;
import combatant.client.util.world.observation.WorldBlockQueries;
import combatant.client.util.world.observation.WorldCollisionQueries;
import combatant.client.util.world.observation.WorldCollisionQueries.UnknownReason;
import combatant.client.util.world.observation.WorldEnvironmentQueries;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import combatant.client.util.world.observation.WorldObservationStamp;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Client-thread binding for contextual vanilla queries. The actor is borrowed only for collision context. */
public class ActorSimulationWorld {
    protected final Entity actor;
    private final ClientLevel level;
    protected final ClientWorldView view;
    private final WorldCollisionQueries collision;
    private final WorldEnvironmentQueries environment;
    private final WorldBlockQueries.DependencyTracker dependencies;
    private final BorderBounds border;
    private final long shapeCacheRevision;

    public ActorSimulationWorld(Entity actor, ClientWorldView view) {
        this.actor = actor;
        this.level = (ClientLevel) actor.level();
        this.view = view;
        this.collision = view.collisions();
        this.environment = view.environment();
        this.dependencies = view.blocks().trackDependencies();
        this.border = BorderBounds.capture(level);
        this.shapeCacheRevision = BlockShapeCacheEpoch.stableRevision();
    }

    public boolean scopeCurrent(WorldObservationStamp observation, int actorAge) {
        return view.isObservationCurrent(observation) && !actor.isRemoved()
                && actor.level() == level && actor.tickCount == actorAge;
    }

    /** Call only after scopeCurrent succeeds. */
    public boolean contextCurrent() {
        return BlockShapeCacheEpoch.current(shapeCacheRevision)
                && border.equals(BorderBounds.capture(level)) && dependencies.current();
    }

    private record BorderBounds(double minX, double minZ, double maxX, double maxZ) {
        static BorderBounds capture(ClientLevel level) {
            var border = level.getWorldBorder();
            return new BorderBounds(border.getMinX(), border.getMinZ(), border.getMaxX(), border.getMaxZ());
        }
    }

    public WorldBlockQueries.RegionDependencies dependencies() {
        return dependencies.snapshot();
    }

    public BlockPos supportingBlock(AABB footprint, Vec3 position) {
        var result = collision.supportingBlock(actor, footprint, position, dependencies);
        if (result.status() == WorldCollisionQueries.Status.UNKNOWN) throw new Unavailable(result.reason());
        return result.block();
    }

    public BlockState block(BlockPos pos) {
        requireKnown(pos);
        return level.getBlockState(pos);
    }

    public FluidState fluid(BlockPos pos) {
        requireKnown(pos);
        return level.getFluidState(pos);
    }

    public double fluidHeight(BlockPos pos, FluidState fluid) {
        requireKnown(pos);
        requireKnown(pos.above());
        return fluid.getHeight(level, pos);
    }

    public VoxelShape blockShape(BlockPos pos, BlockState state) {
        if (!dependencies.capture(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
            throw new Unavailable(UnknownReason.SHAPE_DEPENDENCY);
        }
        return state.getCollisionShape(level, pos);
    }

    public boolean shapeEmpty(BlockPos pos, BlockState state) {
        return blockShape(pos, state).isEmpty();
    }

    public boolean noCollision(AABB box) {
        var result = collision.overlap(actor, box, WorldCollisionQueries.OverlapMode.EFFECTIVE, dependencies);
        if (result.status() == WorldCollisionQueries.Status.UNKNOWN) throw new Unavailable(result.reason());
        return result.status() == WorldCollisionQueries.Status.CLEAR;
    }

    public Vec3 resolve(AABB box, Vec3 movement, boolean onGround, float stepHeight) {
        // Preserve the simulation's existing block/border-only clipping policy.
        var result = collision.resolveSteppedMovement(actor, box, movement, onGround, stepHeight,
                WorldCollisionQueries.MovementMode.BLOCKS_AND_BORDER, dependencies);
        if (result.status() == WorldCollisionQueries.Status.UNKNOWN) throw new Unavailable(result.reason());
        return result.displacement();
    }

    public boolean containsLiquidCells(AABB box) {
        var result = environment.containsLiquidCells(box, dependencies);
        if (result.status() == WorldCollisionQueries.Status.UNKNOWN) throw new Unavailable(result.reason());
        return result.status() == WorldCollisionQueries.Status.HIT;
    }

    public WorldEnvironmentQueries.FluidMotion fluidMotion(AABB box) {
        var result = environment.fluidMotion(box, dependencies);
        if (!result.known()) throw new Unavailable(result.reason());
        return result;
    }

    private void requireKnown(BlockPos pos) {
        if (!dependencies.capture(pos, pos)) throw new Unavailable(UnknownReason.UNLOADED_CHUNK);
    }

    /** Aborts an unpublishable simulation step; previous immutable samples remain valid for their observation. */
    public static final class Unavailable extends RuntimeException {
        private final UnknownReason reason;

        Unavailable(UnknownReason reason) {
            super(null, null, false, false);
            this.reason = reason;
        }

        public UnknownReason reason() {
            return reason;
        }
    }
}
