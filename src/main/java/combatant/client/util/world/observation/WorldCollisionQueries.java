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
import combatant.client.runtime.time.MonotonicClock;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Cursor3D;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.BlockCollisions;
import combatant.client.util.world.observation.WorldBlockQueries.DependencyTracker;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

import combatant.client.util.world.observation.WorldCollisionSnapshot.GeometryMode;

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
    public enum UnknownReason { NONE, INVALID_GEOMETRY, UNLOADED_CHUNK, SHAPE_DEPENDENCY, VANILLA_CURSOR_OVERFLOW, OUTSIDE_CAPTURE, UNSUPPORTED_GEOMETRY }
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
        RayTraversal traversal = new RayTraversal(clip, includeBlocks, fluidMode);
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
        private final ClipContext.Fluid fluidMode;
        private int centerX, centerZ, checkedMask, loadedMask;
        private boolean initialized;
        private int drySectionX, drySectionY, drySectionZ;
        private boolean drySectionKnown, drySection;

        private RayTraversal(ClipContext clip, boolean includeBlocks, ClipContext.Fluid fluidMode) {
            this.clip = clip;
            this.includeBlocks = includeBlocks;
            this.fluidMode = fluidMode;
        }

        private boolean drySection(int sx, int sy, int sz) {
            if (!drySectionKnown || sx != drySectionX || sy != drySectionY || sz != drySectionZ) {
                drySectionX = sx;
                drySectionY = sy;
                drySectionZ = sz;
                drySection = view.blocks().isDrySection(sx, sy, sz);
                drySectionKnown = true;
            }
            return drySection;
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
            if (!includeBlocks && drySection(cx, pos.getY() >> 4, cz)) return null;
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
            var liquid = fluidMode == ClipContext.Fluid.NONE ? null
                    : clip.getFluidShape(fluid, level, pos).clip(from, to, pos);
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

    /** Captures block geometry in one owner-thread operation. The cell budget includes empty cursor cells. */
    public WorldCollisionSnapshot.Capture captureBlockGeometry(Entity actor, AABB volume,
                                                               long cellBudget, int boxBudget) {
        view.requireActive();
        if (cellBudget < 0 || boxBudget < 0) throw new IllegalArgumentException("Negative capture budget");
        try (GeometryCapture capture = new GeometryCapture(view, level, actor, volume, cellBudget, boxBudget, GeometryMode.OBSERVED_CONTEXT)) {
            return capture.advance(cellBudget);
        }
    }

    /** Resumable capture with an empty collision context, confined to a single world observation.
     * A changed tick, world or collision override invalidates unfinished work. Close abandoned captures.
     */
    public GeometryCapture beginBlockGeometryCapture(AABB volume, long totalCellBudget, int boxBudget) {
        view.requireActive();
        if (totalCellBudget < 0 || boxBudget < 0) throw new IllegalArgumentException("Negative capture budget");
        return new GeometryCapture(view, level, null, volume, totalCellBudget, boxBudget, GeometryMode.OBSERVED_CONTEXT);
    }

    /** Captures only vanilla cached block-state shapes, rejecting dynamic shapes. May span game ticks;
     * section dependencies and the shape-cache epoch must remain unchanged. No actor context is retained.
     * The result is not a substitute for effective movement resolution.
     */
    public GeometryCapture beginStaticBlockGeometryCapture(AABB volume, long totalCellBudget, int boxBudget) {
        view.requireActive();
        if (totalCellBudget < 0 || boxBudget < 0) throw new IllegalArgumentException("Negative capture budget");
        return new GeometryCapture(view, level, null, volume, totalCellBudget, boxBudget, GeometryMode.BLOCK_STATE_CACHE);
    }

    /** Client-thread admission check for detached block geometry capture. */
    public boolean staticCaptureSupported() {
        view.requireActive();
        return captureContextSupported(level) && BlockShapeCacheEpoch.stableRevision() >= 0;
    }

    private static boolean captureContextSupported(ClientLevel level) {
        return !level.isDebug() && !Events.BUS.hasListeners(EventCollision.class)
                && !Events.BUS.hasListeners(BlockCollisionShapeEvent.class);
    }

    /** Client-thread cursor and retained box budget. Only a COMPLETE result exposes a detached snapshot. */
    public static final class GeometryCapture implements AutoCloseable {
        private ClientWorldView view;
        private ClientLevel level;
        private final Thread owner = Thread.currentThread();
        private final WorldObservationStamp stamp;
        private final GeometryMode mode;
        private final long shapeCacheRevision;
        private ChunkRegion requiredChunks;
        private final AABB coverage;
        private AABB captureArea;
        private CollisionContext context;
        private VoxelShape captureShape;
        private Cursor3D cursor;
        private int brickX, brickY, brickZ, brickCells, brickRemaining;
        private long brickSectionKey;
        private int brickIndex;
        private WorldSectionFacts brickFacts;
        private WorldBlockQueries.SectionRevision brickRevision;
        private WorldCollisionSnapshot.Builder brickBuilder;
        private long reusedBricks;
        private DependencyTracker tracker;
        private WorldCollisionSnapshot.Builder builder;
        private LongOpenHashSet checkedColumns;
        private LongOpenHashSet checkedSections;
        private LongOpenHashSet airSections;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        private int minX, minY, minZ, maxX, maxY, maxZ;
        private long totalCells, processedCells, visitedCells;
        private WorldCollisionSnapshot.Capture result;
        private BlockGetter cachedChunk;
        private long cachedColumn;

        private GeometryCapture(ClientWorldView view, ClientLevel level, Entity actor, AABB volume,
                                long totalCellBudget, int boxBudget, GeometryMode mode) {
            this.view = view;
            this.level = level;
            stamp = view.stamp();
            this.mode = mode;
            shapeCacheRevision = BlockShapeCacheEpoch.stableRevision();
            coverage = volume;
            if (!validMovement(volume, Vec3.ZERO) || (actor != null && actor.level() != level)) {
                terminate(WorldCollisionSnapshot.Capture.unavailable(UnknownReason.INVALID_GEOMETRY));
                return;
            }
            if (!captureContextSupported(level)) {
                fail(WorldCollisionSnapshot.CaptureStatus.UNSUPPORTED_CONTEXT);
                return;
            }
            if (shapeCacheRevision < 0) {
                fail(WorldCollisionSnapshot.CaptureStatus.STALE);
                return;
            }
            captureArea = volume.inflate(BLOCK_CURSOR_EPSILON * 2.0);
            if (!ClientWorldView.validRegion(captureArea)) {
                terminate(WorldCollisionSnapshot.Capture.unavailable(UnknownReason.INVALID_GEOMETRY));
                return;
            }
            if (!cursorRepresentable(captureArea)) {
                terminate(WorldCollisionSnapshot.Capture.unavailable(UnknownReason.VANILLA_CURSOR_OVERFLOW));
                return;
            }
            minX = Mth.floor(captureArea.minX - BLOCK_CURSOR_EPSILON) - BLOCK_CURSOR_HALO;
            minY = Mth.floor(captureArea.minY - BLOCK_CURSOR_EPSILON) - BLOCK_CURSOR_HALO;
            minZ = Mth.floor(captureArea.minZ - BLOCK_CURSOR_EPSILON) - BLOCK_CURSOR_HALO;
            maxX = Mth.floor(captureArea.maxX + BLOCK_CURSOR_EPSILON) + BLOCK_CURSOR_HALO;
            maxY = Mth.floor(captureArea.maxY + BLOCK_CURSOR_EPSILON) + BLOCK_CURSOR_HALO;
            maxZ = Mth.floor(captureArea.maxZ + BLOCK_CURSOR_EPSILON) + BLOCK_CURSOR_HALO;
            totalCells = ((long) maxX - minX + 1) * ((long) maxY - minY + 1) * ((long) maxZ - minZ + 1);
            if (totalCells > totalCellBudget) {
                fail(WorldCollisionSnapshot.CaptureStatus.BUDGET_EXHAUSTED);
                return;
            }
            requiredChunks = new ChunkRegion((minX - LOCAL_SHAPE_HALO) >> 4, (minZ - LOCAL_SHAPE_HALO) >> 4,
                    (maxX + LOCAL_SHAPE_HALO) >> 4, (maxZ + LOCAL_SHAPE_HALO) >> 4);
            if (!view.chunkWindow().contains(requiredChunks) || requiredChunks.count() > level.getChunkSource().getLoadedChunksCount()) {
                unavailable(UnknownReason.UNLOADED_CHUNK);
                return;
            }
            if (mode == GeometryMode.BLOCK_STATE_CACHE) {
                brickX = minX & ~3;
                brickY = minY & ~3;
                brickZ = minZ & ~3;
            } else {
                cursor = new Cursor3D(minX, minY, minZ, maxX, maxY, maxZ);
            }
            context = mode == GeometryMode.BLOCK_STATE_CACHE ? null
                    : actor == null ? CollisionContext.empty() : CollisionContext.of(actor);
            captureShape = Shapes.create(captureArea);
            tracker = view.blocks().trackDependencies();
            builder = new WorldCollisionSnapshot.Builder(boxBudget);
            checkedColumns = new LongOpenHashSet();
            checkedSections = new LongOpenHashSet();
            airSections = new LongOpenHashSet();
            result = WorldCollisionSnapshot.Capture.failed(WorldCollisionSnapshot.CaptureStatus.IN_PROGRESS, totalCells);
        }

        public long totalCells() { requireOwner(); return totalCells; }
        /** Logical cursor coverage; a reused brick advances all its cells without visiting them. */
        public long processedCells() { requireOwner(); return processedCells; }
        public long visitedCells() { requireOwner(); return visitedCells; }
        public long reusedBricks() { requireOwner(); return reusedBricks; }
        public WorldCollisionSnapshot.Capture result() { requireOwner(); return result; }

        /** At most cellBudget work units: a cursor cell or a cached/empty brick lookup. */
        public WorldCollisionSnapshot.Capture advance(long cellBudget) {
            return advance(cellBudget, false, 0);
        }

        /** Monotonic deadline is checked between work units, not during shape decomposition or publication. */
        public WorldCollisionSnapshot.Capture advanceUntil(long cellBudget, long deadlineNanos) {
            return advance(cellBudget, true, deadlineNanos);
        }

        private WorldCollisionSnapshot.Capture advance(long cellBudget, boolean timed, long deadline) {
            requireOwner();
            if (cellBudget < 0) throw new IllegalArgumentException("Negative capture budget");
            if (result.status() != WorldCollisionSnapshot.CaptureStatus.IN_PROGRESS) return result;
            if (!captureEpochCurrent()) return fail(WorldCollisionSnapshot.CaptureStatus.STALE);
            if (!captureContextSupported(level)) return fail(WorldCollisionSnapshot.CaptureStatus.UNSUPPORTED_CONTEXT);
            // A cached chunk must not be borrowed across separate client operations.
            cachedChunk = null;
            long count = Math.min(cellBudget, totalCells - processedCells);
            try {
                if (brickFacts != null && view.blocks().compareRevision(brickSectionKey, brickRevision)
                        != WorldBlockQueries.SectionStatus.CURRENT) return fail(WorldCollisionSnapshot.CaptureStatus.STALE);
                for (long i = 0; i < count && processedCells < totalCells; i++) {
                    if (timed && MonotonicClock.reached(MonotonicClock.nowNanos(), deadline)) return result;
                    if (mode == GeometryMode.BLOCK_STATE_CACHE) {
                        if (!advanceStaticCell()) return result;
                    } else {
                        if (!cursor.advance()) throw new IllegalStateException("Collision cursor ended early");
                        processedCells++;
                        visitedCells++;
                        if (!captureCell(cursor.nextX(), cursor.nextY(), cursor.nextZ(), cursor.getNextType())) return result;
                    }
                }
                if (processedCells != totalCells) return result;
                if (!captureEpochCurrent() || !tracker.current()) {
                    return fail(WorldCollisionSnapshot.CaptureStatus.STALE);
                }
                if (!view.regionLoaded(requiredChunks)) return unavailable(UnknownReason.UNLOADED_CHUNK);
                if (!captureContextSupported(level)) return fail(WorldCollisionSnapshot.CaptureStatus.UNSUPPORTED_CONTEXT);
                var published = builder.finish(mode == GeometryMode.BLOCK_STATE_CACHE ? view.stamp() : stamp,
                        coverage, mode, shapeCacheRevision, requiredChunks, tracker.snapshot());
                if (!captureEpochCurrent()) return fail(WorldCollisionSnapshot.CaptureStatus.STALE);
                return terminate(new WorldCollisionSnapshot.Capture(WorldCollisionSnapshot.CaptureStatus.COMPLETE,
                        UnknownReason.NONE, published, totalCells));
            } catch (RuntimeException | Error failure) {
                fail(WorldCollisionSnapshot.CaptureStatus.CANCELLED);
                throw failure;
            } finally {
                cachedChunk = null;
            }
        }

        private boolean captureEpochCurrent() {
            return BlockShapeCacheEpoch.current(shapeCacheRevision) && (mode == GeometryMode.BLOCK_STATE_CACHE
                    ? view.isWorldCurrent(stamp) : view.isObservationCurrent(stamp));
        }

        private boolean advanceStaticCell() {
            if (cursor == null) {
                int x0 = Math.max(minX, brickX), y0 = Math.max(minY, brickY), z0 = Math.max(minZ, brickZ);
                int x1 = Math.min(maxX, brickX + 3), y1 = Math.min(maxY, brickY + 3), z1 = Math.min(maxZ, brickZ + 3);
                brickCells = (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1);
                int sy = brickY >> 4;
                brickSectionKey = SectionPos.asLong(brickX >> 4, sy, brickZ >> 4);
                boolean inHeight = y1 >= level.getMinY() && y0 < level.getMaxY();
                if (!prepareRegion(x0, inHeight ? Math.max(y0, level.getMinY()) : y0, z0)) return false;
                if (!inHeight || airSections.contains(brickSectionKey)) {
                    processedCells += brickCells;
                    nextBrick();
                    return true;
                }
                // Only complete interior bricks are independent of the capture boundary rules.
                boolean reusable = brickCells == 64 && x0 > minX && y0 > minY && z0 > minZ
                        && x1 < maxX && y1 < maxY && z1 < maxZ
                        && y0 >= level.getMinY() && y1 < level.getMaxY();
                if (reusable) {
                    brickFacts = view.blocks().staticGeometryFacts(brickX >> 4, sy, brickZ >> 4);
                    if (brickFacts == null) { unavailable(UnknownReason.UNLOADED_CHUNK); return false; }
                    brickIndex = WorldSectionFacts.brickIndex(brickX & 15, brickY & 15, brickZ & 15);
                    var cached = brickFacts.staticBrick(brickSectionKey, shapeCacheRevision, brickIndex);
                    if (cached != null) {
                        if (!builder.addBucket(brickSectionKey, cached)) { fail(builder.failureStatus()); return false; }
                        reusedBricks++;
                        processedCells += brickCells;
                        nextBrick();
                        return true;
                    }
                    brickRevision = view.blocks().revision(brickSectionKey);
                    if (brickRevision == null) { unavailable(UnknownReason.UNLOADED_CHUNK); return false; }
                }
                brickBuilder = new WorldCollisionSnapshot.Builder(builder.remainingCapacity());
                cursor = new Cursor3D(x0, y0, z0, x1, y1, z1);
                brickRemaining = brickCells;
            }
            if (!cursor.advance()) throw new IllegalStateException("Brick cursor ended early");
            int x = cursor.nextX(), y = cursor.nextY(), z = cursor.nextZ();
            int type = (x == minX || x == maxX ? 1 : 0) + (y == minY || y == maxY ? 1 : 0)
                    + (z == minZ || z == maxZ ? 1 : 0);
            processedCells++;
            visitedCells++;
            if (!captureCell(x, y, z, type)) return false;
            if (--brickRemaining == 0) {
                if (brickBuilder != null) {
                    if (brickFacts != null && (!captureEpochCurrent() || view.blocks().compareRevision(brickSectionKey, brickRevision)
                            != WorldBlockQueries.SectionStatus.CURRENT)) {
                        fail(WorldCollisionSnapshot.CaptureStatus.STALE);
                        return false;
                    }
                    var payload = brickBuilder.finishBrick(brickSectionKey);
                    if (!builder.addBucket(brickSectionKey, payload)) { fail(builder.failureStatus()); return false; }
                    if (brickFacts != null) brickFacts.rememberStaticBrick(brickSectionKey, shapeCacheRevision, brickIndex, payload);
                }
                nextBrick();
            }
            return true;
        }

        private void nextBrick() {
            cursor = null;
            brickFacts = null;
            brickRevision = null;
            brickBuilder = null;
            if (brickX + 3 < maxX) brickX += 4;
            else {
                brickX = minX & ~3;
                if (brickY + 3 < maxY) brickY += 4;
                else {
                    brickY = minY & ~3;
                    brickZ += 4;
                }
            }
        }

        private boolean prepareRegion(int x, int y, int z) {
            int sx = x >> 4, sy = y >> 4, sz = z >> 4;
            long column = SectionPos.asLong(sx, 0, sz);
            if (checkedColumns.add(column)) {
                var required = new ChunkRegion((Math.max(minX, sx << 4) - LOCAL_SHAPE_HALO) >> 4,
                        (Math.max(minZ, sz << 4) - LOCAL_SHAPE_HALO) >> 4,
                        (Math.min(maxX, (sx << 4) + 15) + LOCAL_SHAPE_HALO) >> 4,
                        (Math.min(maxZ, (sz << 4) + 15) + LOCAL_SHAPE_HALO) >> 4);
                if (!view.regionLoaded(required)) { unavailable(UnknownReason.UNLOADED_CHUNK); return false; }
            }
            if (y < level.getMinY() || y >= level.getMaxY()) return true;
            long key = SectionPos.asLong(sx, sy, sz);
            if (checkedSections.add(key)) {
                // The cursor already includes the vanilla one-cell shape extent halo.
                var lo = new BlockPos(Math.max(minX, sx << 4) - LOCAL_SHAPE_HALO,
                        Math.max(minY, sy << 4) - LOCAL_SHAPE_HALO, Math.max(minZ, sz << 4) - LOCAL_SHAPE_HALO);
                var hi = new BlockPos(Math.min(maxX, (sx << 4) + 15) + LOCAL_SHAPE_HALO,
                        Math.min(maxY, (sy << 4) + 15) + LOCAL_SHAPE_HALO,
                        Math.min(maxZ, (sz << 4) + 15) + LOCAL_SHAPE_HALO);
                if (!tracker.capture(lo, hi)) { unavailable(UnknownReason.SHAPE_DEPENDENCY); return false; }
                boolean empty = mode == GeometryMode.BLOCK_STATE_CACHE
                        ? view.blocks().isCachedShapeEmptySection(sx, sy, sz)
                        : view.blocks().isAirSection(sx, sy, sz);
                if (empty) airSections.add(key);
            }
            return true;
        }

        private boolean captureCell(int x, int y, int z, int type) {
            if (mode == GeometryMode.OBSERVED_CONTEXT && !prepareRegion(x, y, z)) return false;
            if (y < level.getMinY() || y >= level.getMaxY()) return true;
            int sx = x >> 4, sy = y >> 4, sz = z >> 4;
            long key = SectionPos.asLong(sx, sy, sz);
            if (airSections.contains(key) || type == Cursor3D.TYPE_CORNER) return true;
            long column = SectionPos.asLong(sx, 0, sz);
            if (cachedChunk == null || cachedColumn != column) {
                if (!view.hasChunk(sx, sz)) { unavailable(UnknownReason.UNLOADED_CHUNK); return false; }
                cachedChunk = level.getChunkForCollisions(sx, sz);
                cachedColumn = column;
                if (cachedChunk == null) { unavailable(UnknownReason.UNLOADED_CHUNK); return false; }
            }
            pos.set(x, y, z);
            var state = cachedChunk.getBlockState(pos);
            // BlockCollisions#computeNext, MC 26.3: outer faces need a large shape;
            // outer edges admit only moving pistons. Preserve the original cursor boundary types.
            if ((type == Cursor3D.TYPE_FACE && !state.hasLargeCollisionShape())
                    || (type == Cursor3D.TYPE_EDGE && !state.is(Blocks.MOVING_PISTON))) return true;
            VoxelShape shape;
            if (mode == GeometryMode.BLOCK_STATE_CACHE) {
                if (state.getBlock().hasDynamicShape()) {
                    fail(WorldCollisionSnapshot.CaptureStatus.UNSUPPORTED_CONTEXT);
                    return false;
                }
                shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            } else {
                shape = context.getCollisionShape(state, level, pos);
            }
            var target = brickBuilder == null ? builder : brickBuilder;
            if (shape == Shapes.block()) {
                if (brickFacts == null && !captureArea.intersects(x, y, z, x + 1.0, y + 1.0, z + 1.0)) return true;
                if (target.addBox(key, x, y, z, x + 1.0, y + 1.0, z + 1.0)) return true;
            } else {
                if (shape.isEmpty()) return true;
                shape = shape.move(pos);
                if (brickFacts == null && !Shapes.joinIsNotEmpty(shape, captureShape, BooleanOp.AND)) return true;
                if (target.add(key, shape)) return true;
            }
            fail(target.failureStatus());
            return false;
        }

        private WorldCollisionSnapshot.Capture unavailable(UnknownReason reason) {
            return terminate(new WorldCollisionSnapshot.Capture(WorldCollisionSnapshot.CaptureStatus.UNAVAILABLE,
                    reason, null, totalCells));
        }

        private WorldCollisionSnapshot.Capture fail(WorldCollisionSnapshot.CaptureStatus status) {
            return terminate(WorldCollisionSnapshot.Capture.failed(status, totalCells));
        }

        private WorldCollisionSnapshot.Capture terminate(WorldCollisionSnapshot.Capture terminal) {
            result = terminal;
            builder = null;
            brickBuilder = null;
            brickFacts = null;
            brickRevision = null;
            tracker = null;
            checkedColumns = null;
            checkedSections = null;
            airSections = null;
            cursor = null;
            context = null;
            captureShape = null;
            captureArea = null;
            cachedChunk = null;
            view = null;
            level = null;
            return terminal;
        }

        private void requireOwner() {
            if (Thread.currentThread() != owner) throw new IllegalStateException("Collision capture outside owner thread");
        }

        @Override public void close() {
            requireOwner();
            if (result.status() == WorldCollisionSnapshot.CaptureStatus.IN_PROGRESS) {
                fail(WorldCollisionSnapshot.CaptureStatus.CANCELLED);
            }
        }
    }

    /** Validates the captured world observation and section contents, not a future actor context. */
    public boolean geometryObservationCurrent(WorldCollisionSnapshot snapshot) {
        view.requireActive();
        return snapshot != null && snapshot.mode() == GeometryMode.OBSERVED_CONTEXT
                && view.isObservationCurrent(snapshot.observation()) && geometryDependenciesCurrent(snapshot);
    }

    /** Validates cached block shapes independently of tick, actor and unrelated section changes. */
    public boolean staticGeometryCurrent(WorldCollisionSnapshot snapshot) {
        view.requireActive();
        return snapshot != null && snapshot.mode() == GeometryMode.BLOCK_STATE_CACHE
                && view.isWorldCurrent(snapshot.observation()) && geometryDependenciesCurrent(snapshot);
    }

    private boolean geometryDependenciesCurrent(WorldCollisionSnapshot snapshot) {
        return captureContextSupported(level) && BlockShapeCacheEpoch.current(snapshot.shapeCacheRevision())
                && view.regionLoaded(snapshot.requiredChunks())
                && view.blocks().dependenciesCurrent(snapshot.dependencies())
                && BlockShapeCacheEpoch.current(snapshot.shapeCacheRevision());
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
