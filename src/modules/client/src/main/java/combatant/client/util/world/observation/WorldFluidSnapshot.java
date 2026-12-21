/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world.observation;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import combatant.client.util.world.observation.WorldCollisionQueries.FluidKind;
import combatant.client.util.world.observation.WorldCollisionQueries.FluidPoint;
import combatant.client.util.world.observation.WorldCollisionQueries.FluidVolume;
import combatant.client.util.world.observation.WorldCollisionQueries.UnknownReason;
import combatant.client.util.world.observation.WorldCollisionSnapshot.CaptureStatus;
import combatant.client.util.world.observation.WorldEnvironmentQueries.FluidMotion;
import combatant.client.util.world.observation.WorldEnvironmentQueries.MotionAccumulator;

/** Frozen, nonempty fluid cells with absolute surface heights and observed flow vectors.
 * Safe for concurrent reads after publication. Missing cells inside coverage are empty;
 * positions outside coverage are unknown. No fluid state, block state or world is retained.
 */
public final class WorldFluidSnapshot {
    public record Capture(CaptureStatus status, UnknownReason reason, WorldFluidSnapshot snapshot,
                          long cellUpperBound) {
        static Capture unavailable(UnknownReason reason, long cells) {
            return new Capture(CaptureStatus.UNAVAILABLE, reason, null, cells);
        }

        static Capture failed(CaptureStatus status, long cells) {
            return new Capture(status, UnknownReason.NONE, null, cells);
        }
    }

    record Sample(int x, int y, int z, boolean water, boolean lava, double surfaceY, Vec3 flow) {
        FluidKind kind() { return water ? FluidKind.WATER : lava ? FluidKind.LAVA : FluidKind.OTHER; }
    }

    private final WorldObservationStamp observation;
    private final AABB coverage;
    private final WorldBlockQueries.RegionDependencies dependencies;
    private final List<Sample> samples;

    WorldFluidSnapshot(WorldObservationStamp observation, AABB coverage,
                       WorldBlockQueries.RegionDependencies dependencies, List<Sample> samples) {
        this.observation = observation;
        this.coverage = new AABB(coverage.minX, coverage.minY, coverage.minZ, coverage.maxX, coverage.maxY, coverage.maxZ);
        this.dependencies = dependencies;
        var ordered = new ArrayList<>(samples);
        // The fluid-motion weighting depends on visit order, including across section boundaries.
        ordered.sort(Comparator.comparingInt(Sample::x).thenComparingInt(Sample::y).thenComparingInt(Sample::z));
        this.samples = List.copyOf(ordered);
    }

    public WorldObservationStamp observation() { return observation; }
    public AABB coverage() { return coverage; }
    public WorldBlockQueries.RegionDependencies dependencies() { return dependencies; }
    public int sampleCount() { return samples.size(); }

    /** Material of the containing cell, with surface height in world coordinates. */
    public FluidPoint fluidAt(Vec3 point) {
        if (!ClientWorldView.validPoint(point) || point.x < coverage.minX || point.x >= coverage.maxX
                || point.y < coverage.minY || point.y >= coverage.maxY || point.z < coverage.minZ || point.z >= coverage.maxZ) {
            return new FluidPoint(observation, FluidKind.UNKNOWN, Double.NaN);
        }
        int x = Mth.floor(point.x), y = Mth.floor(point.y), z = Mth.floor(point.z);
        int low = 0, high = samples.size();
        while (low < high) {
            int mid = low + (high - low) / 2;
            Sample sample = samples.get(mid);
            int cmp = compareCell(sample, x, y, z);
            if (cmp < 0) low = mid + 1;
            else if (cmp > 0) high = mid;
            else return new FluidPoint(observation, sample.kind(), sample.surfaceY());
        }
        return new FluidPoint(observation, FluidKind.EMPTY, Double.NaN);
    }

    public FluidVolume fluids(AABB volume) {
        if (reason(volume) != UnknownReason.NONE) return new FluidVolume(observation, false, false, false, false);
        var bounds = CellBounds.of(volume);
        int kinds = 0;
        for (int i = lowerBoundX(bounds.minX()); i < samples.size(); i++) {
            Sample sample = samples.get(i);
            if (sample.x() > bounds.maxX()) break;
            if (!bounds.containsYZ(sample) || sample.surfaceY() < volume.minY) continue;
            kinds |= switch (sample.kind()) {
                case WATER -> 1;
                case LAVA -> 2;
                case OTHER -> 4;
                default -> 0;
            };
            if (kinds == 7) break;
        }
        return new FluidVolume(observation, true, (kinds & 1) != 0, (kinds & 2) != 0, (kinds & 4) != 0);
    }

    public FluidMotion fluidMotion(AABB volume) {
        UnknownReason reason = reason(volume);
        if (reason != UnknownReason.NONE) return FluidMotion.unavailable(reason);
        var bounds = CellBounds.of(volume);
        var motion = new MotionAccumulator();
        for (int i = lowerBoundX(bounds.minX()); i < samples.size(); i++) {
            Sample sample = samples.get(i);
            if (sample.x() > bounds.maxX()) break;
            if (!bounds.containsYZ(sample) || sample.surfaceY() < volume.minY) continue;
            motion.add(sample.water(), sample.lava(), sample.surfaceY() - volume.minY, sample.flow());
        }
        return motion.finish();
    }

    private UnknownReason reason(AABB volume) {
        if (!WorldCollisionQueries.validMovement(volume, Vec3.ZERO)) return UnknownReason.INVALID_GEOMETRY;
        if (volume.minX < coverage.minX || volume.minY < coverage.minY || volume.minZ < coverage.minZ
                || volume.maxX > coverage.maxX || volume.maxY > coverage.maxY || volume.maxZ > coverage.maxZ) {
            return UnknownReason.OUTSIDE_CAPTURE;
        }
        return UnknownReason.NONE;
    }

    private int lowerBoundX(int x) {
        int low = 0, high = samples.size();
        while (low < high) {
            int mid = low + (high - low) / 2;
            if (samples.get(mid).x() < x) low = mid + 1;
            else high = mid;
        }
        return low;
    }

    private static int compareCell(Sample sample, int x, int y, int z) {
        int cmp = Integer.compare(sample.x(), x);
        if (cmp == 0) cmp = Integer.compare(sample.y(), y);
        return cmp == 0 ? Integer.compare(sample.z(), z) : cmp;
    }

    private record CellBounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        static CellBounds of(AABB volume) {
            return new CellBounds(Mth.floor(volume.minX), Mth.floor(volume.minY), Mth.floor(volume.minZ),
                    Mth.ceil(volume.maxX) - 1, Mth.ceil(volume.maxY) - 1, Mth.ceil(volume.maxZ) - 1);
        }

        boolean containsYZ(Sample sample) {
            return sample.y() >= minY && sample.y() <= maxY && sample.z() >= minZ && sample.z() <= maxZ;
        }
    }
}
