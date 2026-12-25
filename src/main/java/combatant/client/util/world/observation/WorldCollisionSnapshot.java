/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world.observation;

import combatant.client.mixins.accessors.EntityInvoker;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReferenceArray;

import static combatant.client.util.world.observation.WorldCollisionQueries.*;

/**
 * Frozen block-shape geometry in world coordinates. Safe for concurrent reads after publication.
 * Queries describe the captured geometry, not hypothetical actor-dependent Minecraft collision rules.
 * Callers must validate the live actor, entities, border and dynamic collision context before acting.
 */
public final class WorldCollisionSnapshot {
    /** Cached block-state shapes are independent of actor context, not a live collision prediction. */
    public enum GeometryMode { OBSERVED_CONTEXT, BLOCK_STATE_CACHE }

    public enum CaptureStatus { IN_PROGRESS, COMPLETE, UNAVAILABLE, BUDGET_EXHAUSTED, UNSUPPORTED_CONTEXT, UNSUPPORTED_GEOMETRY, STALE, CANCELLED }

    public record Capture(CaptureStatus status, UnknownReason reason, WorldCollisionSnapshot snapshot,
                          long cursorCellUpperBound) {
        static Capture unavailable(UnknownReason reason) {
            return new Capture(CaptureStatus.UNAVAILABLE, reason, null, 0);
        }

        static Capture failed(CaptureStatus status, long cursorCellUpperBound) {
            return new Capture(status, UnknownReason.NONE, null, cursorCellUpperBound);
        }
    }

    /** Detached geometry shared by captures; prepared shapes are derived only from these boxes. */
    static final class Bucket {
        static final Bucket EMPTY = new Bucket(null, List.of());
        final AABB bounds;
        final List<AABB> boxes;
        private volatile AtomicReferenceArray<VoxelShape> prepared;

        private Bucket(AABB bounds, List<AABB> boxes) {
            this.bounds = bounds;
            this.boxes = boxes;
        }

        VoxelShape shape(int index) {
            var cache = prepared;
            if (cache == null) {
                synchronized (this) {
                    if (prepared == null) prepared = new AtomicReferenceArray<>(boxes.size());
                    cache = prepared;
                }
            }
            VoxelShape shape = cache.get(index);
            if (shape != null) return shape;
            shape = Shapes.create(boxes.get(index));
            return cache.compareAndSet(index, null, shape) ? shape : cache.get(index);
        }
    }

    private record SectionGroup(AABB bounds, List<Bucket> buckets) { }

    private final WorldObservationStamp observation;
    private final AABB coverage;
    private final GeometryMode mode;
    private final long shapeCacheRevision;
    private final ChunkRegion requiredChunks;
    private final WorldBlockQueries.RegionDependencies dependencies;
    private final List<SectionGroup> sections;
    private final int boxCount;

    private WorldCollisionSnapshot(WorldObservationStamp observation, AABB coverage, GeometryMode mode,
                                   long shapeCacheRevision, ChunkRegion requiredChunks,
                                   WorldBlockQueries.RegionDependencies dependencies, List<SectionGroup> sections,
                                   int boxCount) {
        this.observation = observation;
        this.coverage = new AABB(coverage.minX, coverage.minY, coverage.minZ, coverage.maxX, coverage.maxY, coverage.maxZ);
        this.mode = mode;
        this.shapeCacheRevision = shapeCacheRevision;
        this.requiredChunks = requiredChunks;
        this.dependencies = dependencies;
        this.sections = List.copyOf(sections);
        this.boxCount = boxCount;
    }

    public WorldObservationStamp observation() { return observation; }
    public AABB coverage() { return coverage; }
    public GeometryMode mode() { return mode; }
    public long shapeCacheRevision() { return shapeCacheRevision; }
    ChunkRegion requiredChunks() { return requiredChunks; }
    public WorldBlockQueries.RegionDependencies dependencies() { return dependencies; }
    public int boxCount() { return boxCount; }
    public int bucketCount() { return sections.size(); }

    public OverlapResult overlap(AABB volume) {
        if (!WorldCollisionQueries.validMovement(volume, Vec3.ZERO)) {
            return new OverlapResult(observation, Status.UNKNOWN, UnknownReason.INVALID_GEOMETRY);
        }
        if (!contains(volume)) return new OverlapResult(observation, Status.UNKNOWN, UnknownReason.OUTSIDE_CAPTURE);
        for (SectionGroup section : sections) {
            if (!section.bounds().intersects(volume)) continue;
            for (Bucket bucket : section.buckets()) {
                if (!bucket.bounds.intersects(volume)) continue;
                for (AABB box : bucket.boxes) {
                    if (box.intersects(volume)) return new OverlapResult(observation, Status.HIT, UnknownReason.NONE);
                }
            }
        }
        return new OverlapResult(observation, Status.CLEAR, UnknownReason.NONE);
    }

    public SweepResult sweep(AABB footprint, Vec3 movement) {
        if (!WorldCollisionQueries.validMovement(footprint, movement)) {
            return new SweepResult(observation, Status.UNKNOWN, null, UnknownReason.INVALID_GEOMETRY);
        }
        AABB swept = footprint.expandTowards(movement);
        if (!contains(swept)) return new SweepResult(observation, Status.UNKNOWN, null, UnknownReason.OUTSIDE_CAPTURE);
        var narrowPhase = new AabbSweep(footprint, movement);
        sectionsLoop: for (SectionGroup section : sections) {
            if (!touches(swept, section.bounds())) continue;
            for (Bucket bucket : section.buckets()) {
                if (!touches(swept, bucket.bounds)) continue;
                for (AABB box : bucket.boxes) {
                    if (!touches(swept, box)) continue;
                    narrowPhase.acceptBox(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, ContactKind.BLOCK);
                    if (narrowPhase.initialOverlap()) break sectionsLoop;
                }
            }
        }
        var contact = narrowPhase.contact();
        return new SweepResult(observation, contact == null ? Status.CLEAR : Status.HIT, contact, UnknownReason.NONE);
    }

    /** Axis clipping against the detached box model, using vanilla axis ordering and tolerances.
     * Does not apply step-up, entity collisions, the world border or hypothetical actor context.
     * The original composite voxel-shape representation is not retained.
     */
    public MovementResult clipBoxMovement(AABB footprint, Vec3 movement) {
        if (!WorldCollisionQueries.validMovement(footprint, movement)) {
            return new MovementResult(observation, Status.UNKNOWN, null, UnknownReason.INVALID_GEOMETRY);
        }
        AABB swept = footprint.expandTowards(movement);
        if (!contains(swept)) return new MovementResult(observation, Status.UNKNOWN, null, UnknownReason.OUTSIDE_CAPTURE);
        if (movement.lengthSqr() == 0.0) return new MovementResult(observation, Status.CLEAR, movement, UnknownReason.NONE);
        // Capture includes the vanilla collision epsilon around coverage. Retain touching candidates.
        AABB candidatesArea = swept.inflate(1.0E-7);
        List<VoxelShape> candidates = null;
        for (SectionGroup section : sections) {
            if (!touches(candidatesArea, section.bounds())) continue;
            for (Bucket bucket : section.buckets()) {
                if (!touches(candidatesArea, bucket.bounds)) continue;
                for (int i = 0; i < bucket.boxes.size(); i++) {
                    if (!touches(candidatesArea, bucket.boxes.get(i))) continue;
                    VoxelShape shape = bucket.shape(i);
                    if (shape.isEmpty()) return new MovementResult(observation, Status.UNKNOWN, null,
                            UnknownReason.UNSUPPORTED_GEOMETRY);
                    if (candidates == null) candidates = new ArrayList<>();
                    candidates.add(shape);
                }
            }
        }
        Vec3 allowed = candidates == null ? movement : EntityInvoker.combatant$collideWithShapes(movement, footprint, candidates);
        return new MovementResult(observation, allowed.equals(movement) ? Status.CLEAR : Status.HIT,
                allowed, UnknownReason.NONE);
    }

    private boolean contains(AABB box) {
        return box.minX >= coverage.minX && box.minY >= coverage.minY && box.minZ >= coverage.minZ
                && box.maxX <= coverage.maxX && box.maxY <= coverage.maxY && box.maxZ <= coverage.maxZ;
    }

    // Broad phase includes touching endpoints; narrow phase distinguishes grazing and entering contacts.
    private static boolean touches(AABB a, AABB b) {
        return a.minX <= b.maxX && a.maxX >= b.minX && a.minY <= b.maxY && a.maxY >= b.minY
                && a.minZ <= b.maxZ && a.maxZ >= b.minZ;
    }

    static final class Builder {
        private final int capacity;
        private final Map<Long, SectionBuilder> sections = new LinkedHashMap<>();
        private int size;
        private boolean exhausted;
        private boolean invalidGeometry;

        Builder(int capacity) { this.capacity = capacity; }

        boolean add(long key, VoxelShape shape) {
            shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> addBox(key, x0, y0, z0, x1, y1, z1));
            return !exhausted && !invalidGeometry;
        }

        boolean addBox(long key, double x0, double y0, double z0, double x1, double y1, double z1) {
            if (exhausted || invalidGeometry) return false;
            if (!Double.isFinite(x0) || !Double.isFinite(y0) || !Double.isFinite(z0)
                    || !Double.isFinite(x1) || !Double.isFinite(y1) || !Double.isFinite(z1)
                    || x0 > x1 || y0 > y1 || z0 > z1) {
                invalidGeometry = true;
                return false;
            }
            if (x0 == x1 || y0 == y1 || z0 == z1) return true;
            if (size == capacity) {
                exhausted = true;
                return false;
            }
            sections.computeIfAbsent(key, ignored -> new SectionBuilder()).pending.add(new AABB(x0, y0, z0, x1, y1, z1));
            size++;
            return true;
        }

        int remainingCapacity() { return capacity - size; }

        boolean addBucket(long key, Bucket bucket) {
            if (exhausted || invalidGeometry) return false;
            if (bucket.boxes.size() > remainingCapacity()) {
                exhausted = true;
                return false;
            }
            if (!bucket.boxes.isEmpty()) {
                sections.computeIfAbsent(key, ignored -> new SectionBuilder()).add(bucket);
                size += bucket.boxes.size();
            }
            return true;
        }

        Bucket finishBrick(long key) {
            if (exhausted || invalidGeometry) throw new IllegalStateException("Incomplete brick");
            var section = sections.get(key);
            return section == null ? Bucket.EMPTY : section.pending.finish();
        }

        CaptureStatus failureStatus() {
            return invalidGeometry ? CaptureStatus.UNSUPPORTED_GEOMETRY : CaptureStatus.BUDGET_EXHAUSTED;
        }

        WorldCollisionSnapshot finish(WorldObservationStamp stamp, AABB coverage, GeometryMode mode,
                                      long shapeCacheRevision, ChunkRegion requiredChunks,
                                      WorldBlockQueries.RegionDependencies dependencies) {
            if (exhausted || invalidGeometry) throw new IllegalStateException("Incomplete collision capture");
            List<SectionGroup> groups = new ArrayList<>(sections.size());
            for (var section : sections.values()) groups.add(section.finish());
            return new WorldCollisionSnapshot(stamp, coverage, mode, shapeCacheRevision, requiredChunks,
                    dependencies, groups, size);
        }
    }

    private static final class SectionBuilder {
        private final List<Bucket> buckets = new ArrayList<>();
        private BucketBuilder pending = new BucketBuilder();

        void add(Bucket bucket) {
            flush();
            buckets.add(bucket);
        }

        private void flush() {
            if (!pending.boxes.isEmpty()) {
                buckets.add(pending.finish());
                pending = new BucketBuilder();
            }
        }

        SectionGroup finish() {
            flush();
            AABB first = buckets.getFirst().bounds;
            double minX = first.minX, minY = first.minY, minZ = first.minZ;
            double maxX = first.maxX, maxY = first.maxY, maxZ = first.maxZ;
            for (Bucket bucket : buckets) {
                AABB b = bucket.bounds;
                minX = Math.min(minX, b.minX); minY = Math.min(minY, b.minY); minZ = Math.min(minZ, b.minZ);
                maxX = Math.max(maxX, b.maxX); maxY = Math.max(maxY, b.maxY); maxZ = Math.max(maxZ, b.maxZ);
            }
            return new SectionGroup(new AABB(minX, minY, minZ, maxX, maxY, maxZ), List.copyOf(buckets));
        }
    }

    private static final class BucketBuilder {
        private final List<AABB> boxes = new ArrayList<>();
        private double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
        private double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;

        void add(AABB box) {
            boxes.add(box);
            minX = Math.min(minX, box.minX); minY = Math.min(minY, box.minY); minZ = Math.min(minZ, box.minZ);
            maxX = Math.max(maxX, box.maxX); maxY = Math.max(maxY, box.maxY); maxZ = Math.max(maxZ, box.maxZ);
        }

        Bucket finish() {
            // Bounds describe actual shape extents, which can cross the source section boundary.
            return boxes.isEmpty() ? Bucket.EMPTY
                    : new Bucket(new AABB(minX, minY, minZ, maxX, maxY, maxZ), List.copyOf(boxes));
        }
    }
}
