/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world.observation;

import combatant.client.events.Events;
import combatant.client.events.impl.BlockCollisionShapeEvent;
import combatant.client.events.impl.EventCollision;
import combatant.client.mixins.accessors.EntityInvoker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.BlockCollisions;
import combatant.client.util.world.observation.WorldBlockQueries.DependencyTracker;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/** Live owner-thread collision and environment queries. Returned values are detached. */
public final class WorldCollisionQueries {
    // BlockCollisions expands its cursor by one cell; local shape dependencies add one cell.
    private static final double BLOCK_CURSOR_EPSILON = 1.0E-7;
    private static final int BLOCK_CURSOR_HALO = 1;
    private static final int LOCAL_SHAPE_HALO = 1;

    private final ClientWorldView view;
    private final ClientLevel level;

    WorldCollisionQueries(ClientWorldView view, ClientLevel level) {
        this.view = view;
        this.level = level;
    }

    public enum Status { CLEAR, HIT, UNKNOWN }
    public enum UnknownReason { NONE, INVALID_GEOMETRY, UNLOADED_CHUNK, SHAPE_DEPENDENCY, VANILLA_CURSOR_OVERFLOW, OUTSIDE_CAPTURE }
    public enum OverlapMode { BLOCKS, EFFECTIVE }
    public enum MovementMode { BLOCKS_AND_BORDER, EFFECTIVE }
    public enum FluidKind { EMPTY, WATER, LAVA, OTHER, UNKNOWN }

    /** UNKNOWN has no impact position. missingCell identifies the first unresolved traversal cell, if available. */
    public record RayResult(WorldObservationStamp stamp, Status status, Vec3 position, Direction face,
                            BlockPos block, boolean inside, boolean border, UnknownReason reason,
                            BlockPos missingCell) { }

    public record OverlapResult(WorldObservationStamp stamp, Status status, UnknownReason reason) { }

    /** HIT identifies the selected supporting block; CLEAR means no support in the feet slab. */
    public record SupportResult(WorldObservationStamp stamp, Status status, BlockPos block, UnknownReason reason) { }

    public enum ContactKind { BLOCK, ENTITY, BORDER }

    /** Fraction of the requested linear displacement, in [0,1]. Initial penetration has no contact normal. */
    public record SweepContact(double fraction, Direction normal, boolean initialOverlap, ContactKind kind) { }

    public record SweepResult(WorldObservationStamp stamp, Status status, SweepContact contact, UnknownReason reason) { }

    /** HIT denotes a clipped displacement, not a continuous impact time. UNKNOWN has no displacement. */
    public record MovementResult(WorldObservationStamp stamp, Status status, Vec3 displacement, UnknownReason reason) { }

    /** Fluid material at the containing cell; surfaceY is NaN for EMPTY or UNKNOWN. */
    public record FluidPoint(WorldObservationStamp stamp, FluidKind kind, double surfaceY) { }

    /** Intersected fluid facts for the requested volume, not flow acceleration or a simulated fluid state. */
    public record FluidVolume(WorldObservationStamp stamp, boolean known, boolean water, boolean lava, boolean other) {
        public boolean dry() { return known && !water && !lava && !other; }
    }

    /** Traverses the actual ray with vanilla voxel traversal and shape clipping. */
    public RayResult ray(Vec3 from, Vec3 to, ClipContext.Block blockMode, ClipContext.Fluid fluidMode,
                         CollisionContext context, boolean includeBorder) {
        return traceRay(from, to, blockMode, fluidMode, context, includeBorder, true);
    }

    /** Fluid-only ray with vanilla shape-clipping tolerances. Point containment uses fluidAt instead. */
    public RayResult fluidRay(Vec3 from, Vec3 to, ClipContext.Fluid fluidMode) {
        return traceRay(from, to, ClipContext.Block.COLLIDER, fluidMode, CollisionContext.empty(), false, false);
    }

    private RayResult traceRay(Vec3 from, Vec3 to, ClipContext.Block blockMode, ClipContext.Fluid fluidMode,
                               CollisionContext context, boolean includeBorder, boolean includeBlocks) {
        view.requireActive();
        WorldObservationStamp stamp = view.stamp();
        if (!ClientWorldView.validPoint(from) || !ClientWorldView.validPoint(to)) {
            return unknownRay(stamp, UnknownReason.INVALID_GEOMETRY, null);
        }
        if (from.equals(to) && !view.isBlockKnown(BlockPos.containing(from))) {
            return unknownRay(stamp, UnknownReason.UNLOADED_CHUNK, BlockPos.containing(from));
        }
        ClipContext clip = new ClipContext(from, to, blockMode, fluidMode, context);
        RayTraversal traversal = new RayTraversal(clip, includeBlocks);
        // Skip the part of a ray outside the dimension's build height, retaining a cell at each
        // end for the vanilla traversal boundary convention. Narrow phase keeps the original ray.
        double dy = to.y - from.y;
        double lower = (double) level.getMinY() - 1.0;
        double upper = (double) level.getMaxY() + 1.0;
        double start = 0.0, end = 1.0;
        if (dy == 0.0) {
            if (from.y < lower || from.y > upper) end = -1.0;
        } else {
            double a = (lower - from.y) / dy, b = (upper - from.y) / dy;
            start = Math.max(start, Math.min(a, b));
            end = Math.min(end, Math.max(a, b));
        }
        Trace trace = start <= end ? BlockGetter.traverseBlocks(
                start == 0.0 ? from : from.lerp(to, start), end == 1.0 ? to : from.lerp(to, end), traversal,
                RayTraversal::visit, ignored -> null) : null;
        if (trace != null && trace.reason() != UnknownReason.NONE) {
            return unknownRay(stamp, trace.reason(), trace.missingCell());
        }
        BlockHitResult hit = trace == null ? null : trace.hit();
        if (includeBorder) {
            Vec3 terminal = hit == null ? to : hit.getLocation();
            var border = level.getWorldBorder();
            // Same border-clamping convention as CollisionGetter.clipIncludingBorder.
            if (border.isWithinBounds(from) && !border.isWithinBounds(terminal)) {
                Vec3 direction = terminal.subtract(from);
                Vec3 point = border.clampVec3ToBound(terminal);
                hit = new BlockHitResult(point, Direction.getApproximateNearest(direction.x, direction.y, direction.z),
                        BlockPos.containing(point), false, true);
            }
        }
        if (hit == null) {
            return new RayResult(stamp, Status.CLEAR, to, null, null, false, false, UnknownReason.NONE, null);
        }
        return new RayResult(stamp, Status.HIT, hit.getLocation(), hit.getDirection(), hit.getBlockPos().immutable(),
                hit.isInside(), hit.isWorldBorderHit(), UnknownReason.NONE, null);
    }

    private static RayResult unknownRay(WorldObservationStamp stamp, UnknownReason reason, BlockPos missingCell) {
        return new RayResult(stamp, Status.UNKNOWN, null, null, null, false, false, reason, missingCell);
    }

    private record Trace(BlockHitResult hit, UnknownReason reason, BlockPos missingCell) { }

    private final class RayTraversal {
        private final ClipContext clip;
        private final boolean includeBlocks;
        private int centerX, centerZ, checkedMask, loadedMask;
        private boolean initialized;

        private RayTraversal(ClipContext clip, boolean includeBlocks) {
            this.clip = clip;
            this.includeBlocks = includeBlocks;
        }

        private Trace visit(BlockPos pos) {
            if (level.isOutsideBuildHeight(pos)) return null;
            int x = pos.getX(), z = pos.getZ();
            int cx = x >> 4, cz = z >> 4;
            if (!initialized || cx != centerX || cz != centerZ) {
                initialized = true;
                centerX = cx;
                centerZ = cz;
                checkedMask = loadedMask = 0;
            }
            if (!known(cx, cz)) return new Trace(null, UnknownReason.UNLOADED_CHUNK, pos.immutable());
            var state = includeBlocks ? level.getBlockState(pos) : null;
            var fluid = level.getFluidState(pos);
            // Local shape/interaction dependencies may cross the boundary of this particular cell.
            if ((state != null && !state.isAir()) || !fluid.isEmpty()) {
                for (int nx = (x - LOCAL_SHAPE_HALO) >> 4; nx <= (x + LOCAL_SHAPE_HALO) >> 4; nx++) {
                    for (int nz = (z - LOCAL_SHAPE_HALO) >> 4; nz <= (z + LOCAL_SHAPE_HALO) >> 4; nz++) {
                        if (!known(nx, nz)) return new Trace(null, UnknownReason.SHAPE_DEPENDENCY, pos.immutable());
                    }
                }
            }
            Vec3 from = clip.getFrom(), to = clip.getTo();
            var block = includeBlocks
                    ? level.clipWithInteractionOverride(from, to, pos, clip.getBlockShape(state, level, pos), state) : null;
            var liquid = clip.getFluidShape(fluid, level, pos).clip(from, to, pos);
            BlockHitResult nearest = block == null ? liquid : liquid == null ? block
                    : from.distanceToSqr(block.getLocation()) <= from.distanceToSqr(liquid.getLocation()) ? block : liquid;
            return nearest == null ? null : new Trace(nearest, UnknownReason.NONE, null);
        }

        private boolean known(int cx, int cz) {
            int bit = 1 << ((cx - centerX + 1) * 3 + cz - centerZ + 1);
            if ((checkedMask & bit) == 0) {
                checkedMask |= bit;
                if (view.hasChunk(cx, cz)) loadedMask |= bit;
            }
            return (loadedMask & bit) != 0;
        }
    }

    /** BLOCKS excludes entity and world-border collisions; EFFECTIVE follows Level.noCollision. */
    public OverlapResult overlap(Entity actor, AABB volume, OverlapMode mode) {
        return overlap(actor, volume, mode, null);
    }

    public OverlapResult overlap(Entity actor, AABB volume, OverlapMode mode, DependencyTracker dependencies) {
        view.requireActive();
        WorldObservationStamp stamp = view.stamp();
        UnknownReason reason = volumeCoverage(actor, volume, dependencies);
        if (reason != UnknownReason.NONE) return new OverlapResult(stamp, Status.UNKNOWN, reason);
        boolean clear;
        if (knownAirCursor(volume)) {
            clear = mode == OverlapMode.BLOCKS || level.noEntityCollision(actor, volume) && level.noBorderCollision(actor, volume);
        } else {
            clear = switch (mode) {
                case BLOCKS -> level.noBlockCollision(actor, volume);
                case EFFECTIVE -> level.noCollision(actor, volume);
            };
        }
        return new OverlapResult(stamp, clear ? Status.CLEAR : Status.HIT, UnknownReason.NONE);
    }

    /** Selects support using a hypothetical position, rather than the live actor's position. */
    public SupportResult supportingBlock(Entity actor, AABB footprint, Vec3 position) {
        return supportingBlock(actor, footprint, position, null);
    }

    public SupportResult supportingBlock(Entity actor, AABB footprint, Vec3 position,
                                         DependencyTracker dependencies) {
        view.requireActive();
        WorldObservationStamp stamp = view.stamp();
        if (actor == null || !ClientWorldView.validRegion(footprint) || !ClientWorldView.validPoint(position)
                || footprint.getXsize() <= 0.0 || footprint.getZsize() <= 0.0) {
            return new SupportResult(stamp, Status.UNKNOWN, null, UnknownReason.INVALID_GEOMETRY);
        }
        AABB slab = new AABB(footprint.minX, footprint.minY - 1.0E-6, footprint.minZ,
                footprint.maxX, footprint.minY, footprint.maxZ);
        UnknownReason reason = volumeCoverage(actor, slab, dependencies);
        if (reason != UnknownReason.NONE) return new SupportResult(stamp, Status.UNKNOWN, null, reason);
        if (knownAirCursor(slab)) return new SupportResult(stamp, Status.CLEAR, null, UnknownReason.NONE);
        var candidates = new BlockCollisions<BlockPos>(level, actor, slab, false, (pos, shape) -> pos);
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        while (candidates.hasNext()) {
            BlockPos candidate = candidates.next();
            double distance = candidate.distToCenterSqr(position);
            if (distance < bestDistance || distance == bestDistance && (best == null || best.compareTo(candidate) < 0)) {
                best = candidate.immutable();
                bestDistance = distance;
            }
        }
        return new SupportResult(stamp, best == null ? Status.CLEAR : Status.HIT, best, UnknownReason.NONE);
    }

    /** Captures block collision geometry for the context at capture time. No entity or border
     * geometry is included. The caller budgets cursor cells and retained boxes independently.
     * A failed capture publishes no partial geometry. Capture and validation are client-thread only.
     */
    public WorldCollisionSnapshot.Capture captureBlockGeometry(Entity actor, AABB volume,
                                                               long cellBudget, int boxBudget) {
        view.requireActive();
        if (cellBudget < 0 || boxBudget < 0) throw new IllegalArgumentException("Negative capture budget");
        var stamp = view.stamp();
        if (!validMovement(volume, Vec3.ZERO)) {
            return WorldCollisionSnapshot.Capture.unavailable(UnknownReason.INVALID_GEOMETRY);
        }
        if (level.isDebug() || Events.BUS.hasListeners(EventCollision.class)
                || Events.BUS.hasListeners(BlockCollisionShapeEvent.class)) {
            return WorldCollisionSnapshot.Capture.failed(WorldCollisionSnapshot.CaptureStatus.UNSUPPORTED_CONTEXT, 0);
        }
        AABB captureArea = volume.inflate(BLOCK_CURSOR_EPSILON * 2.0);
        if (!ClientWorldView.validRegion(captureArea)) {
            return WorldCollisionSnapshot.Capture.unavailable(UnknownReason.INVALID_GEOMETRY);
        }
        if (!cursorRepresentable(captureArea)) {
            return WorldCollisionSnapshot.Capture.unavailable(UnknownReason.VANILLA_CURSOR_OVERFLOW);
        }
        long cells = cursorSpan(captureArea.minX, captureArea.maxX)
                * cursorSpan(captureArea.minY, captureArea.maxY) * cursorSpan(captureArea.minZ, captureArea.maxZ);
        if (cells > cellBudget) {
            return WorldCollisionSnapshot.Capture.failed(WorldCollisionSnapshot.CaptureStatus.BUDGET_EXHAUSTED, cells);
        }
        var tracker = view.blocks().trackDependencies();
        UnknownReason reason = volumeCoverage(actor, captureArea, tracker);
        if (reason != UnknownReason.NONE) return WorldCollisionSnapshot.Capture.unavailable(reason);
        var builder = new WorldCollisionSnapshot.Builder(boxBudget);
        if (!knownAirCursor(captureArea)) {
            var candidates = new BlockCollisions<Boolean>(level, actor, captureArea, false, (pos, shape) ->
                    builder.add(SectionPos.asLong(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4), shape));
            while (candidates.hasNext()) {
                if (!candidates.next()) {
                    return WorldCollisionSnapshot.Capture.failed(builder.failureStatus(), cells);
                }
            }
        }
        if (!view.isObservationCurrent(stamp) || !tracker.current()) {
            return WorldCollisionSnapshot.Capture.failed(WorldCollisionSnapshot.CaptureStatus.STALE, cells);
        }
        return new WorldCollisionSnapshot.Capture(WorldCollisionSnapshot.CaptureStatus.COMPLETE,
                UnknownReason.NONE, builder.finish(stamp, volume, tracker.snapshot()), cells);
    }

    /** Validates the captured world observation and section contents, not a future actor context. */
    public boolean geometryObservationCurrent(WorldCollisionSnapshot snapshot) {
        view.requireActive();
        return snapshot != null && !level.isDebug()
                && !Events.BUS.hasListeners(EventCollision.class) && !Events.BUS.hasListeners(BlockCollisionShapeEvent.class)
                && view.isObservationCurrent(snapshot.observation())
                && view.blocks().dependenciesCurrent(snapshot.dependencies());
    }

    /** Continuous translation of an axis-aligned footprint against current effective collision shapes.
     * Touching while moving into a face counts as contact; tangential motion does not.
     * Entity shapes are frozen at query time. Coverage includes each candidate volume and its dependencies.
     */
    public SweepResult sweep(Entity actor, AABB footprint, Vec3 displacement, OverlapMode mode) {
        view.requireActive();
        WorldObservationStamp stamp = view.stamp();
        if (!validMovement(footprint, displacement)) {
            return new SweepResult(stamp, Status.UNKNOWN, null, UnknownReason.INVALID_GEOMETRY);
        }
        AabbSweep accumulator = new AabbSweep(footprint, displacement);
        Direction.Axis axis = dominantAxis(displacement);
        double origin = footprint.min(axis);
        double delta = component(displacement, axis);
        double size = SectionPos.SECTION_SIZE;
        double step = delta >= 0.0 ? size : -size;
        double boundary = delta >= 0.0 ? (Math.floor(origin / size) + 1.0) * size
                : (Math.ceil(origin / size) - 1.0) * size;
        double start = 0.0;
        while (true) {
            double end = delta == 0.0 ? 1.0 : Math.min(1.0, (boundary - origin) / delta);
            // Subdivide only the candidate volume; the narrow phase uses the original displacement.
            AABB broadPhase = footprint.move(displacement.scale(start))
                    .minmax(footprint.move(displacement.scale(end))).inflate(BLOCK_CURSOR_EPSILON * 2.0);
            UnknownReason reason = volumeCoverage(actor, broadPhase);
            if (reason != UnknownReason.NONE) return new SweepResult(stamp, Status.UNKNOWN, null, reason);
            collectSweepCandidates(actor, broadPhase, mode, accumulator);
            if (end >= 1.0 || accumulator.reachedContact(end)) break;
            start = end;
            boundary += step;
        }
        SweepContact contact = accumulator.contact();
        return new SweepResult(stamp, contact == null ? Status.CLEAR : Status.HIT, contact, UnknownReason.NONE);
    }

    private void collectSweepCandidates(Entity actor, AABB broadPhase, OverlapMode mode, AabbSweep accumulator) {
        if (!knownAirCursor(broadPhase)) {
            for (VoxelShape shape : level.getBlockCollisions(actor, broadPhase)) {
                accumulator.accept(shape, ContactKind.BLOCK);
                if (accumulator.initialOverlap()) return;
            }
        }
        if (mode == OverlapMode.EFFECTIVE) {
            for (VoxelShape shape : level.getEntityCollisions(actor, broadPhase)) {
                accumulator.accept(shape, ContactKind.ENTITY);
                if (accumulator.initialOverlap()) return;
            }
            var border = level.getWorldBorder();
            if (actor != null && border.isInsideCloseToBorder(actor, broadPhase)) {
                accumulator.accept(border.getCollisionShape(), ContactKind.BORDER);
            }
        }
    }

    private static Direction.Axis dominantAxis(Vec3 displacement) {
        double x = Math.abs(displacement.x), y = Math.abs(displacement.y), z = Math.abs(displacement.z);
        return x >= y && x >= z ? Direction.Axis.X : y >= z ? Direction.Axis.Y : Direction.Axis.Z;
    }

    private static double component(Vec3 displacement, Direction.Axis axis) {
        return switch (axis) {
            case X -> displacement.x;
            case Y -> displacement.y;
            case Z -> displacement.z;
        };
    }

    /** Coverage of the same swept bounds used by the vanilla bounding-box movement solver. */
    public UnknownReason movementCoverage(Entity actor, AABB footprint, Vec3 displacement) {
        view.requireActive();
        if (!validMovement(footprint, displacement)) return UnknownReason.INVALID_GEOMETRY;
        return volumeCoverage(actor, footprint.expandTowards(displacement));
    }

    /** Bounding-box clipping only; actor step-up, input, and movement side effects belong to the simulation profile. */
    public MovementResult resolveMovement(Entity actor, AABB footprint, Vec3 displacement) {
        return resolveMovement(actor, footprint, displacement, MovementMode.EFFECTIVE);
    }

    public MovementResult resolveMovement(Entity actor, AABB footprint, Vec3 displacement, MovementMode mode) {
        return resolveSteppedMovement(actor, footprint, displacement, false, 0.0f, mode);
    }

    /** Vanilla 26.3 step candidate selection for a hypothetical footprint, without moving the actor.
     * Step height and ground state belong to the captured profile, not the live actor. */
    public MovementResult resolveSteppedMovement(Entity actor, AABB footprint, Vec3 displacement,
                                                 boolean onGround, float stepHeight, MovementMode mode) {
        return resolveSteppedMovement(actor, footprint, displacement, onGround, stepHeight, mode, null);
    }

    public MovementResult resolveSteppedMovement(Entity actor, AABB footprint, Vec3 displacement,
                                                 boolean onGround, float stepHeight, MovementMode mode,
                                                 DependencyTracker dependencies) {
        view.requireActive();
        WorldObservationStamp stamp = view.stamp();
        if (!Float.isFinite(stepHeight) || stepHeight < 0.0f) {
            return new MovementResult(stamp, Status.UNKNOWN, null, UnknownReason.INVALID_GEOMETRY);
        }
        if (!validMovement(footprint, displacement)) {
            return new MovementResult(stamp, Status.UNKNOWN, null, UnknownReason.INVALID_GEOMETRY);
        }
        UnknownReason reason = volumeCoverage(actor, footprint.expandTowards(displacement), dependencies);
        if (reason != UnknownReason.NONE) return new MovementResult(stamp, Status.UNKNOWN, null, reason);
        if (displacement.lengthSqr() == 0.0) {
            return new MovementResult(stamp, Status.CLEAR, displacement, UnknownReason.NONE);
        }
        AABB broadPhase = footprint.expandTowards(displacement);
        // Vanilla includes potential step-up space in its entity candidate list.
        List<VoxelShape> entities;
        if (mode == MovementMode.EFFECTIVE) {
            AABB entityArea = broadPhase;
            if (stepHeight > 0.0f) {
                entityArea = broadPhase.expandTowards(0.0, stepHeight, 0.0);
                reason = volumeCoverage(actor, entityArea, dependencies);
                if (reason != UnknownReason.NONE) return new MovementResult(stamp, Status.UNKNOWN, null, reason);
            }
            entities = level.getEntityCollisions(actor, entityArea);
        } else {
            entities = List.of();
        }
        Vec3 allowed = entities.isEmpty()
                && (actor == null || !level.getWorldBorder().isInsideCloseToBorder(actor, broadPhase))
                && knownAirCursor(broadPhase) ? displacement
                : Entity.collideBoundingBox(actor, displacement, footprint, level, entities);
        boolean downContact = displacement.y < 0.0 && displacement.y != allowed.y;
        if (stepHeight > 0.0f && (onGround || downContact)
                && (displacement.x != allowed.x || displacement.z != allowed.z)) {
            AABB base = downContact ? footprint.move(0.0, allowed.y, 0.0) : footprint;
            AABB candidates = base.expandTowards(displacement.x, stepHeight, displacement.z);
            if (!downContact) candidates = candidates.expandTowards(0.0, -(double) 1.0E-5f, 0.0);
            reason = volumeCoverage(actor, candidates, dependencies);
            if (reason != UnknownReason.NONE) return new MovementResult(stamp, Status.UNKNOWN, null, reason);
            // Reuse pinned vanilla internals, including candidate ordering, float rounding and border rules.
            List<VoxelShape> shapes = EntityInvoker.combatant$collectStepColliders(actor, level, entities, candidates);
            float[] heights = EntityInvoker.combatant$collectStepHeights(base, shapes, stepHeight, (float) allowed.y);
            for (float height : heights) {
                Vec3 stepped = EntityInvoker.combatant$collideWithShapes(
                        new Vec3(displacement.x, height, displacement.z), base, shapes);
                if (stepped.horizontalDistanceSqr() > allowed.horizontalDistanceSqr()) {
                    allowed = stepped.subtract(0.0, footprint.minY - base.minY, 0.0);
                    break;
                }
            }
        }
        return new MovementResult(stamp, allowed.equals(displacement) ? Status.CLEAR : Status.HIT,
                allowed, UnknownReason.NONE);
    }

    private UnknownReason volumeCoverage(Entity actor, AABB volume) {
        return volumeCoverage(actor, volume, null);
    }

    private UnknownReason volumeCoverage(Entity actor, AABB volume, DependencyTracker tracker) {
        if ((actor != null && actor.level() != level) || !ClientWorldView.validRegion(volume)) {
            return UnknownReason.INVALID_GEOMETRY;
        }
        AABB dependencies = volume.inflate(BLOCK_CURSOR_HALO + LOCAL_SHAPE_HALO + BLOCK_CURSOR_EPSILON, 0.0,
                BLOCK_CURSOR_HALO + LOCAL_SHAPE_HALO + BLOCK_CURSOR_EPSILON);
        if (!view.regionLoaded(dependencies)) return UnknownReason.UNLOADED_CHUNK;
        if (!cursorRepresentable(volume)) return UnknownReason.VANILLA_CURSOR_OVERFLOW;
        if (tracker != null) {
            double halo = BLOCK_CURSOR_HALO + LOCAL_SHAPE_HALO + BLOCK_CURSOR_EPSILON;
            if (!tracker.capture(volume.inflate(halo))) return UnknownReason.SHAPE_DEPENDENCY;
        }
        return UnknownReason.NONE;
    }

    static boolean validMovement(AABB footprint, Vec3 displacement) {
        return ClientWorldView.validRegion(footprint) && footprint.getXsize() > 0.0 && footprint.getYsize() > 0.0
                && footprint.getZsize() > 0.0 && displacement != null && Double.isFinite(displacement.x)
                && Double.isFinite(displacement.y) && Double.isFinite(displacement.z)
                && ClientWorldView.validRegion(footprint.move(displacement));
    }

    private boolean knownAirCursor(AABB volume) {
        // Effective collision listeners can substitute a nonempty state or shape for air.
        if (Events.BUS.hasListeners(EventCollision.class) || Events.BUS.hasListeners(BlockCollisionShapeEvent.class)) return false;
        return view.blocks().knownAir(Mth.floor(volume.minX - BLOCK_CURSOR_EPSILON) - BLOCK_CURSOR_HALO,
                Mth.floor(volume.minY - BLOCK_CURSOR_EPSILON) - BLOCK_CURSOR_HALO,
                Mth.floor(volume.minZ - BLOCK_CURSOR_EPSILON) - BLOCK_CURSOR_HALO,
                Mth.floor(volume.maxX + BLOCK_CURSOR_EPSILON) + BLOCK_CURSOR_HALO,
                Mth.floor(volume.maxY + BLOCK_CURSOR_EPSILON) + BLOCK_CURSOR_HALO,
                Mth.floor(volume.maxZ + BLOCK_CURSOR_EPSILON) + BLOCK_CURSOR_HALO);
    }

    private static boolean cursorRepresentable(AABB box) {
        long x = cursorSpan(box.minX, box.maxX), y = cursorSpan(box.minY, box.maxY), z = cursorSpan(box.minZ, box.maxZ);
        // Cursor3D stores width * height * depth in an int.
        return x <= Integer.MAX_VALUE / y && x * y <= Integer.MAX_VALUE / z;
    }

    private static long cursorSpan(double min, double max) {
        return (long) Mth.floor(max + BLOCK_CURSOR_EPSILON) - Mth.floor(min - BLOCK_CURSOR_EPSILON)
                + 2L * BLOCK_CURSOR_HALO + 1L;
    }

    public FluidPoint fluidAt(Vec3 point) {
        view.requireActive();
        WorldObservationStamp stamp = view.stamp();
        if (!ClientWorldView.validPoint(point)) return new FluidPoint(stamp, FluidKind.UNKNOWN, Double.NaN);
        BlockPos pos = BlockPos.containing(point);
        if (level.isOutsideBuildHeight(pos)) return new FluidPoint(stamp, FluidKind.EMPTY, Double.NaN);
        if (!view.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) return new FluidPoint(stamp, FluidKind.UNKNOWN, Double.NaN);
        var fluid = level.getFluidState(pos);
        if (fluid.isEmpty()) return new FluidPoint(stamp, FluidKind.EMPTY, Double.NaN);
        return new FluidPoint(stamp, fluidKind(fluid), pos.getY() + fluid.getHeight(level, pos));
    }

    public FluidVolume fluids(AABB volume) {
        view.requireActive();
        WorldObservationStamp stamp = view.stamp();
        if (!ClientWorldView.validRegion(volume)) return new FluidVolume(stamp, false, false, false, false);
        int x0 = Mth.floor(volume.minX), x1 = Mth.ceil(volume.maxX) - 1;
        int z0 = Mth.floor(volume.minZ), z1 = Mth.ceil(volume.maxZ) - 1;
        int y0 = Math.max(level.getMinY(), Mth.floor(volume.minY));
        int y1 = Math.min(level.getMaxY() - 1, Mth.ceil(volume.maxY) - 1);
        if (x0 > x1 || y0 > y1 || z0 > z1) return new FluidVolume(stamp, true, false, false, false);
        if (!view.regionLoaded(new ChunkRegion(x0 >> 4, z0 >> 4, x1 >> 4, z1 >> 4))) {
            return new FluidVolume(stamp, false, false, false, false);
        }
        int[] kinds = {0};
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean known = view.blocks().visitFluids(x0, y0, z0, x1, y1, z1, (x, y, z, fluid) -> {
            pos.set(x, y, z);
            if (fluid.isEmpty() || y + fluid.getHeight(level, pos) < volume.minY) return true;
            kinds[0] |= switch (fluidKind(fluid)) {
                case WATER -> 1;
                case LAVA -> 2;
                case OTHER -> 4;
                default -> 0;
            };
            return kinds[0] != 7;
        });
        return new FluidVolume(stamp, known, (kinds[0] & 1) != 0, (kinds[0] & 2) != 0, (kinds[0] & 4) != 0);
    }

    public enum TravelMedium { DRY, WATER, LAVA, OTHER_FLUID, BLOCK_EFFECT, UNKNOWN }

    /** The supplied footprint is at the start of the segment. Uses vanilla swept-cell enumeration;
     * an intersected liquid or known special block stops dry-flight prediction before its effects.
     */
    public TravelMedium travelMedium(AABB footprint, Vec3 displacement) {
        view.requireActive();
        if (!ClientWorldView.validRegion(footprint) || displacement == null
                || !Double.isFinite(displacement.x) || !Double.isFinite(displacement.y) || !Double.isFinite(displacement.z)
                || !ClientWorldView.validRegion(footprint.move(displacement))) return TravelMedium.UNKNOWN;
        Vec3 center = footprint.getCenter();
        Vec3 end = center.add(displacement);
        double hx = footprint.getXsize() * 0.5, hy = footprint.getYsize() * 0.5, hz = footprint.getZsize() * 0.5;
        TravelMedium[] result = {TravelMedium.DRY};
        BlockGetter.forEachBlockIntersectedBetween(center, end, footprint.move(displacement), (pos, step) -> {
            if (level.isOutsideBuildHeight(pos)) return true;
            if (!view.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
                result[0] = TravelMedium.UNKNOWN;
                return false;
            }
            var state = level.getBlockState(pos);
            if (state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.END_PORTAL) || state.is(Blocks.END_GATEWAY)
                    || state.is(Blocks.COBWEB) || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.BUBBLE_COLUMN)) {
                result[0] = TravelMedium.BLOCK_EFFECT;
                return false;
            }
            var fluid = level.getFluidState(pos);
            if (fluid.isEmpty()) return true;
            double surface = pos.getY() + fluid.getHeight(level, pos);
            AABB expanded = new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1.0, surface, pos.getZ() + 1.0)
                    .inflate(hx, hy, hz);
            if (!expanded.contains(center) && !expanded.contains(end) && expanded.clip(center, end).isEmpty()) return true;
            result[0] = switch (fluidKind(fluid)) {
                case WATER -> TravelMedium.WATER;
                case LAVA -> TravelMedium.LAVA;
                default -> TravelMedium.OTHER_FLUID;
            };
            return false;
        });
        return result[0];
    }

    static FluidKind fluidKind(FluidState fluid) {
        if (fluid.isEmpty()) return FluidKind.EMPTY;
        return fluid.is(FluidTags.WATER) ? FluidKind.WATER : fluid.is(FluidTags.LAVA) ? FluidKind.LAVA : FluidKind.OTHER;
    }

    /** Point support probe, not a footprint sweep or movement resolution. */
    public RayResult surfaceBelow(Vec3 point, double depth, CollisionContext context) {
        if (!Double.isFinite(depth) || depth < 0.0) throw new IllegalArgumentException("Invalid depth");
        return ray(point, point.add(0.0, -depth, 0.0), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, context, false);
    }
}
