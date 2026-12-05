/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world.observation;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static combatant.client.util.world.observation.WorldCollisionQueries.*;

/**
 * Frozen block-shape geometry in world coordinates. Safe for concurrent reads after publication.
 * Queries describe the captured geometry, not hypothetical actor-dependent Minecraft collision rules.
 * Callers must validate the live actor, entities, border and dynamic collision context before acting.
 */
public final class WorldCollisionSnapshot {
    public enum CaptureStatus { COMPLETE, UNAVAILABLE, BUDGET_EXHAUSTED, UNSUPPORTED_CONTEXT, UNSUPPORTED_GEOMETRY, STALE }

    public record Capture(CaptureStatus status, UnknownReason reason, WorldCollisionSnapshot snapshot,
                          long cursorCellUpperBound) {
        static Capture unavailable(UnknownReason reason) {
            return new Capture(CaptureStatus.UNAVAILABLE, reason, null, 0);
        }

        static Capture failed(CaptureStatus status, long cursorCellUpperBound) {
            return new Capture(status, UnknownReason.NONE, null, cursorCellUpperBound);
        }
    }

    private record Bucket(AABB bounds, List<AABB> boxes) { }

    private final WorldObservationStamp observation;
    private final AABB coverage;
    private final WorldBlockQueries.RegionDependencies dependencies;
    private final List<Bucket> buckets;
    private final int boxCount;

    private WorldCollisionSnapshot(WorldObservationStamp observation, AABB coverage,
                                   WorldBlockQueries.RegionDependencies dependencies, List<Bucket> buckets,
                                   int boxCount) {
        this.observation = observation;
        this.coverage = new AABB(coverage.minX, coverage.minY, coverage.minZ, coverage.maxX, coverage.maxY, coverage.maxZ);
        this.dependencies = dependencies;
        this.buckets = List.copyOf(buckets);
        this.boxCount = boxCount;
    }

    public WorldObservationStamp observation() { return observation; }
    public AABB coverage() { return coverage; }
    public WorldBlockQueries.RegionDependencies dependencies() { return dependencies; }
    public int boxCount() { return boxCount; }
    public int bucketCount() { return buckets.size(); }

    public OverlapResult overlap(AABB volume) {
        if (!WorldCollisionQueries.validMovement(volume, Vec3.ZERO)) {
            return new OverlapResult(observation, Status.UNKNOWN, UnknownReason.INVALID_GEOMETRY);
        }
        if (!contains(volume)) return new OverlapResult(observation, Status.UNKNOWN, UnknownReason.OUTSIDE_CAPTURE);
        for (Bucket bucket : buckets) {
            if (!bucket.bounds().intersects(volume)) continue;
            for (AABB box : bucket.boxes()) {
                if (box.intersects(volume)) return new OverlapResult(observation, Status.HIT, UnknownReason.NONE);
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
        for (Bucket bucket : buckets) {
            if (!touches(swept, bucket.bounds())) continue;
            for (AABB box : bucket.boxes()) {
                if (!touches(swept, box)) continue;
                narrowPhase.acceptBox(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, ContactKind.BLOCK);
                if (narrowPhase.initialOverlap()) break;
            }
            if (narrowPhase.initialOverlap()) break;
        }
        var contact = narrowPhase.contact();
        return new SweepResult(observation, contact == null ? Status.CLEAR : Status.HIT, contact, UnknownReason.NONE);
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
        private final Map<Long, ArrayList<AABB>> sections = new LinkedHashMap<>();
        private int size;
        private boolean exhausted;
        private boolean invalidGeometry;

        Builder(int capacity) { this.capacity = capacity; }

        boolean add(long key, VoxelShape shape) {
            shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> {
                if (exhausted || invalidGeometry) return;
                if (!Double.isFinite(x0) || !Double.isFinite(y0) || !Double.isFinite(z0)
                        || !Double.isFinite(x1) || !Double.isFinite(y1) || !Double.isFinite(z1)
                        || x0 > x1 || y0 > y1 || z0 > z1) {
                    invalidGeometry = true;
                    return;
                }
                if (x0 == x1 || y0 == y1 || z0 == z1) return;
                if (size == capacity) {
                    exhausted = true;
                    return;
                }
                sections.computeIfAbsent(key, ignored -> new ArrayList<>()).add(new AABB(x0, y0, z0, x1, y1, z1));
                size++;
            });
            return !exhausted && !invalidGeometry;
        }

        CaptureStatus failureStatus() {
            return invalidGeometry ? CaptureStatus.UNSUPPORTED_GEOMETRY : CaptureStatus.BUDGET_EXHAUSTED;
        }

        WorldCollisionSnapshot finish(WorldObservationStamp stamp, AABB coverage,
                                      WorldBlockQueries.RegionDependencies dependencies) {
            if (exhausted || invalidGeometry) throw new IllegalStateException("Incomplete collision capture");
            List<Bucket> buckets = new ArrayList<>(sections.size());
            for (var section : sections.values()) {
                AABB bounds = section.getFirst();
                for (int i = 1; i < section.size(); i++) bounds = bounds.minmax(section.get(i));
                // Shapes may extend outside their source section. Index their actual extents.
                buckets.add(new Bucket(bounds, List.copyOf(section)));
            }
            return new WorldCollisionSnapshot(stamp, coverage, dependencies, buckets, size);
        }
    }
}
