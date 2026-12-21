/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world.observation;

import combatant.client.util.world.observation.WorldCollisionQueries.UnknownReason;
import combatant.client.util.world.observation.WorldCollisionSnapshot.CaptureStatus;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Context-free live environment facts. Feature-specific damage/clearance policy belongs to callers. */
public final class WorldEnvironmentQueries {
    private final ClientWorldView view;
    private final ClientLevel level;

    WorldEnvironmentQueries(ClientWorldView view, ClientLevel level) {
        this.view = view;
        this.level = level;
    }

    public record MediumMotion(boolean present, double height, Vec3 meanFlow) {
        private static final MediumMotion EMPTY = new MediumMotion(false, 0.0, Vec3.ZERO);
    }

    public record FluidMotion(UnknownReason reason, MediumMotion water, MediumMotion lava) {
        private static final FluidMotion UNKNOWN = new FluidMotion(UnknownReason.UNLOADED_CHUNK, MediumMotion.EMPTY, MediumMotion.EMPTY);
        private static final FluidMotion INVALID = new FluidMotion(UnknownReason.INVALID_GEOMETRY, MediumMotion.EMPTY, MediumMotion.EMPTY);
        private static final FluidMotion EMPTY = new FluidMotion(UnknownReason.NONE, MediumMotion.EMPTY, MediumMotion.EMPTY);

        public boolean known() { return reason == UnknownReason.NONE; }

        static FluidMotion unavailable(UnknownReason reason) {
            return new FluidMotion(reason, MediumMotion.EMPTY, MediumMotion.EMPTY);
        }
    }

    /** Water/lava samples in x/y/z order, with a one-cell flow dependency halo.
     * Each medium weights flow by its running maximum depth below 0.4 blocks.
     * The caller applies actor-specific acceleration to the mean flow.
     */
    public FluidMotion fluidMotion(AABB volume) {
        return fluidMotion(volume, null);
    }

    public FluidMotion fluidMotion(AABB volume, WorldBlockQueries.DependencyTracker dependencies) {
        view.requireActive();
        if (!ClientWorldView.validRegion(volume) || volume.getXsize() <= 0.0
                || volume.getYsize() <= 0.0 || volume.getZsize() <= 0.0) return FluidMotion.INVALID;
        if (!view.regionLoaded(volume.inflate(1.0, 0.0, 1.0))) return FluidMotion.UNKNOWN;
        if (dependencies != null && !dependencies.capture(volume.inflate(1.0))) return FluidMotion.UNKNOWN;
        int x0 = Mth.floor(volume.minX), x1 = Mth.ceil(volume.maxX) - 1;
        int y0 = Math.max(level.getMinY(), Mth.floor(volume.minY));
        int y1 = Math.min(level.getMaxY() - 1, Mth.ceil(volume.maxY) - 1);
        int z0 = Mth.floor(volume.minZ), z1 = Mth.ceil(volume.maxZ) - 1;
        if (x0 > x1 || y0 > y1 || z0 > z1 || view.blocks().knownDry(x0, y0, z0, x1, y1, z1)) {
            return FluidMotion.EMPTY;
        }
        var motion = new MotionAccumulator();
        var pos = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    pos.set(x, y, z);
                    var fluid = level.getFluidState(pos);
                    boolean isWater = fluid.is(FluidTags.WATER), isLava = fluid.is(FluidTags.LAVA);
                    if (!isWater && !isLava) continue;
                    double surface = y + fluid.getHeight(level, pos);
                    if (surface < volume.minY) continue;
                    motion.add(isWater, isLava, surface - volume.minY, fluid.getFlow(level, pos));
                }
            }
        }
        return motion.finish();
    }

    // Both live and detached queries must accumulate in the original x/y/z order.
    static final class MotionAccumulator {
        private FlowAccumulator water, lava;

        void add(boolean isWater, boolean isLava, double depth, Vec3 flow) {
            if (isWater) {
                if (water == null) water = new FlowAccumulator();
                water.add(depth, flow);
            }
            if (isLava) {
                if (lava == null) lava = new FlowAccumulator();
                lava.add(depth, flow);
            }
        }

        FluidMotion finish() {
            if (water == null && lava == null) return FluidMotion.EMPTY;
            return new FluidMotion(UnknownReason.NONE, water == null ? MediumMotion.EMPTY : water.finish(),
                    lava == null ? MediumMotion.EMPTY : lava.finish());
        }
    }

    private static final class FlowAccumulator {
        private double height;
        private double flowX, flowY, flowZ;
        private long samples;

        private void add(double depth, Vec3 velocity) {
            height = Math.max(height, depth);
            double weight = height < 0.4 ? height : 1.0;
            flowX += velocity.x * weight;
            flowY += velocity.y * weight;
            flowZ += velocity.z * weight;
            samples++;
        }

        private MediumMotion finish() {
            double scale = 1.0 / samples;
            return new MediumMotion(true, height, new Vec3(flowX * scale, flowY * scale, flowZ * scale));
        }
    }

    /** Captures fluid height and flow for a half-open world volume. Cell budget includes the
     * one-cell dependency halo; sample budget bounds retained nonempty cells. Client thread only.
     */
    public WorldFluidSnapshot.Capture captureFluidSnapshot(AABB volume, long cellBudget, int sampleBudget) {
        view.requireActive();
        if (cellBudget < 0 || sampleBudget < 0) throw new IllegalArgumentException("Negative capture budget");
        if (!WorldCollisionQueries.validMovement(volume, Vec3.ZERO)) {
            return WorldFluidSnapshot.Capture.unavailable(UnknownReason.INVALID_GEOMETRY, 0);
        }
        if (level.isDebug()) return WorldFluidSnapshot.Capture.failed(CaptureStatus.UNSUPPORTED_CONTEXT, 0);
        var halo = volume.inflate(1.0);
        if (!ClientWorldView.validRegion(halo)) {
            return WorldFluidSnapshot.Capture.unavailable(UnknownReason.INVALID_GEOMETRY, 0);
        }
        long width = (long) Mth.floor(halo.maxX) - Mth.floor(halo.minX) + 1L;
        long height = (long) Mth.floor(halo.maxY) - Mth.floor(halo.minY) + 1L;
        long depth = (long) Mth.floor(halo.maxZ) - Mth.floor(halo.minZ) + 1L;
        if (width > Long.MAX_VALUE / height || width * height > Long.MAX_VALUE / depth) {
            return WorldFluidSnapshot.Capture.failed(CaptureStatus.BUDGET_EXHAUSTED, Long.MAX_VALUE);
        }
        long cells = width * height * depth;
        if (cells > cellBudget) return WorldFluidSnapshot.Capture.failed(CaptureStatus.BUDGET_EXHAUSTED, cells);
        var stamp = view.stamp();
        if (!view.regionLoaded(halo)) return WorldFluidSnapshot.Capture.unavailable(UnknownReason.UNLOADED_CHUNK, cells);
        var tracker = view.blocks().trackDependencies();
        if (!tracker.capture(halo)) return WorldFluidSnapshot.Capture.unavailable(UnknownReason.SHAPE_DEPENDENCY, cells);
        int x0 = Mth.floor(volume.minX), x1 = Mth.ceil(volume.maxX) - 1;
        int y0 = Math.max(level.getMinY(), Mth.floor(volume.minY));
        int y1 = Math.min(level.getMaxY() - 1, Mth.ceil(volume.maxY) - 1);
        int z0 = Mth.floor(volume.minZ), z1 = Mth.ceil(volume.maxZ) - 1;
        var samples = new ArrayList<WorldFluidSnapshot.Sample>();
        if (x0 <= x1 && y0 <= y1 && z0 <= z1) {
            var pos = new BlockPos.MutableBlockPos();
            CaptureStatus[] failure = {null};
            boolean known = view.blocks().visitFluids(x0, y0, z0, x1, y1, z1, (x, y, z, fluid) -> {
                if (fluid.isEmpty()) return true;
                if (samples.size() == sampleBudget) {
                    failure[0] = CaptureStatus.BUDGET_EXHAUSTED;
                    return false;
                }
                pos.set(x, y, z);
                double surface = y + fluid.getHeight(level, pos);
                Vec3 flow = fluid.getFlow(level, pos);
                if (!Double.isFinite(surface) || flow == null || !Double.isFinite(flow.x)
                        || !Double.isFinite(flow.y) || !Double.isFinite(flow.z)) {
                    failure[0] = CaptureStatus.UNSUPPORTED_GEOMETRY;
                    return false;
                }
                samples.add(new WorldFluidSnapshot.Sample(x, y, z, fluid.is(FluidTags.WATER), fluid.is(FluidTags.LAVA),
                        surface, new Vec3(flow.x, flow.y, flow.z)));
                return true;
            });
            if (failure[0] != null) return WorldFluidSnapshot.Capture.failed(failure[0], cells);
            if (!known) return WorldFluidSnapshot.Capture.unavailable(UnknownReason.UNLOADED_CHUNK, cells);
        }
        if (!view.isObservationCurrent(stamp) || !tracker.current()) {
            return WorldFluidSnapshot.Capture.failed(CaptureStatus.STALE, cells);
        }
        return new WorldFluidSnapshot.Capture(CaptureStatus.COMPLETE, UnknownReason.NONE,
                new WorldFluidSnapshot(stamp, volume, tracker.snapshot(), samples), cells);
    }

    /** Current observed fluid facts; also validate the consumer's task generation at commit. */
    public boolean fluidObservationCurrent(WorldFluidSnapshot snapshot) {
        view.requireActive();
        return snapshot != null && !level.isDebug() && view.isObservationCurrent(snapshot.observation())
                && view.blocks().dependenciesCurrent(snapshot.dependencies());
    }

    /** Cell occupancy query, not geometric fluid-volume intersection. */
    public WorldCollisionQueries.OverlapResult containsLiquidCells(AABB volume) {
        return containsLiquidCells(volume, null);
    }

    public WorldCollisionQueries.OverlapResult containsLiquidCells(AABB volume, WorldBlockQueries.DependencyTracker dependencies) {
        view.requireActive();
        var stamp = view.stamp();
        if (!ClientWorldView.validRegion(volume)) {
            return new WorldCollisionQueries.OverlapResult(stamp, WorldCollisionQueries.Status.UNKNOWN,
                    UnknownReason.INVALID_GEOMETRY);
        }
        if (!view.regionLoaded(volume) || dependencies != null && !dependencies.capture(volume)) {
            return new WorldCollisionQueries.OverlapResult(stamp, WorldCollisionQueries.Status.UNKNOWN,
                    UnknownReason.UNLOADED_CHUNK);
        }
        return new WorldCollisionQueries.OverlapResult(stamp,
                level.containsAnyLiquid(volume) ? WorldCollisionQueries.Status.HIT : WorldCollisionQueries.Status.CLEAR,
                UnknownReason.NONE);
    }

    public enum ColumnStatus { COMPLETE, UNAVAILABLE, INVALID_GEOMETRY, CHANGED_DURING_QUERY }
    public enum Bottom { SOLID, OPEN, RANGE_LIMIT }
    public enum Top { OBSERVED, RANGE_LIMIT }

    /** A vertical run of one fluid category. Support is the maximum collision height in the
     * terminating column cell (not a point-support or footprint query).
     * RANGE_LIMIT at the top makes the observed surface and depth lower bounds.
     */
    public record FluidLayer(WorldCollisionQueries.FluidKind kind, double surfaceY, Top top,
                             Bottom bottom, double supportY) {
        public double depth() { return bottom == Bottom.SOLID ? Math.max(0.0, surfaceY - supportY) : Double.NaN; }
    }

    public record FluidColumn(ColumnStatus status, List<FluidLayer> layers,
                              WorldBlockQueries.RegionDependencies dependencies) {
        public FluidColumn { layers = List.copyOf(layers); }
        public boolean complete() { return status == ColumnStatus.COMPLETE; }
    }

    /** One synchronous caller-owned evaluation. Entries are shared across candidate trajectories
     * in that evaluation. A tick change invalidates entries before the next query.
     * Results are detached; the batch itself is client-thread-only.
     */
    public ColumnBatch columnBatch() {
        view.requireActive();
        return new ColumnBatch();
    }

    private record ColumnKey(int x, int anchorY, int z, int above, int below) { }

    public final class ColumnBatch {
        private final Map<ColumnKey, FluidColumn> entries = new HashMap<>();
        private long gameTick = level.getGameTime();
        private long entityTick = view.entityTick();

        private ColumnBatch() { }

        /** Scans the requested inclusive interval, stopping at a solid cell at/below anchor.
         * The above/below distances are caller policy, not world-query limits.
         */
        public FluidColumn fluidColumn(int x, int anchorY, int z, int above, int below) {
            view.requireActive();
            if (gameTick != level.getGameTime() || entityTick != view.entityTick()) {
                entries.clear();
                gameTick = level.getGameTime();
                entityTick = view.entityTick();
            }
            var key = new ColumnKey(x, anchorY, z, above, below);
            var cached = entries.get(key);
            if (cached != null && view.blocks().dependenciesCurrent(cached.dependencies())) return cached;
            entries.remove(key);
            Scan scan = scan(key);
            if (scan.cacheable() && scan.column().complete()) entries.put(key, scan.column());
            return scan.column();
        }
    }

    private record Scan(FluidColumn column, boolean cacheable) { }

    private static Scan unavailable(ColumnStatus status) {
        return new Scan(new FluidColumn(status, List.of(), null), false);
    }

    private Scan scan(ColumnKey key) {
        long top = (long) key.anchorY() + key.above(), bottom = (long) key.anchorY() - key.below();
        if (key.above() < 0 || key.below() < 0
                || !ClientWorldView.validPoint(new Vec3(key.x(), key.anchorY(), key.z()))) {
            return unavailable(ColumnStatus.INVALID_GEOMETRY);
        }
        int y0 = (int) Math.max(level.getMinY(), Math.min((long) level.getMaxY(), bottom));
        int y1 = (int) Math.min(level.getMaxY() - 1L, Math.max((long) level.getMinY() - 1, top));
        if (y0 > y1) return new Scan(new FluidColumn(ColumnStatus.COMPLETE, List.of(), null), false);

        // The fluid height reads the cell above; vanilla local shapes can read neighbor cells.
        // Keep a conservative one-cell dependency halo. Dynamic shapes are not cached.
        var dependencies = view.blocks().captureDependencies(
                new BlockPos(key.x() - 1, y0 - 1, key.z() - 1),
                new BlockPos(key.x() + 1, y1 + 1, key.z() + 1));
        if (dependencies == null) return unavailable(ColumnStatus.UNAVAILABLE);
        // No fluid layers can be produced in a completely dry interval, irrespective of
        // the solid floor shape. Preserve the same coverage/revision contract for the result.
        if (view.blocks().knownDry(key.x(), y0, key.z(), key.x(), y1, key.z())) {
            if (!view.blocks().dependenciesCurrent(dependencies)) return unavailable(ColumnStatus.CHANGED_DURING_QUERY);
            return new Scan(new FluidColumn(ColumnStatus.COMPLETE, List.of(), dependencies), true);
        }
        var layers = new ArrayList<FluidLayer>();
        var pos = new BlockPos.MutableBlockPos();
        var current = WorldCollisionQueries.FluidKind.EMPTY;
        double surface = Double.NaN;
        Top surfaceStatus = Top.OBSERVED;
        boolean cacheable = !level.isDebug();
        int previousSectionY = Integer.MIN_VALUE;
        for (int y = y1; y >= y0; --y) {
            int sectionY = y >> 4;
            if (sectionY != previousSectionY) {
                previousSectionY = sectionY;
                if (view.blocks().isAirSection(key.x() >> 4, sectionY, key.z() >> 4)) {
                    if (current != WorldCollisionQueries.FluidKind.EMPTY) {
                        layers.add(new FluidLayer(current, surface, surfaceStatus, Bottom.OPEN, Double.NaN));
                        current = WorldCollisionQueries.FluidKind.EMPTY;
                    }
                    y = Math.max(y0, sectionY << 4);
                    continue;
                }
            }
            pos.set(key.x(), y, key.z());
            var state = level.getBlockState(pos);
            FluidState fluid = state.getFluidState();
            var kind = WorldCollisionQueries.fluidKind(fluid);
            cacheable &= !state.getBlock().hasDynamicShape();
            var shape = state.getCollisionShape(level, pos);
            double support = shape.isEmpty() ? Double.NaN : y + shape.max(Direction.Axis.Y);
            if (kind != current) {
                if (current != WorldCollisionQueries.FluidKind.EMPTY) {
                    boolean solid = Double.isFinite(support);
                    layers.add(new FluidLayer(current, surface, surfaceStatus, solid ? Bottom.SOLID : Bottom.OPEN,
                            solid ? support : Double.NaN));
                }
                current = WorldCollisionQueries.FluidKind.EMPTY;
                if (y <= key.anchorY() && !shape.isEmpty()) break;
                if (kind != WorldCollisionQueries.FluidKind.EMPTY) {
                    current = kind;
                    surface = y + fluid.getHeight(level, pos);
                    surfaceStatus = y == y1 && y < level.getMaxY() - 1
                            && WorldCollisionQueries.fluidKind(level.getFluidState(pos.above())) == kind ? Top.RANGE_LIMIT : Top.OBSERVED;
                }
            } else if (y <= key.anchorY() && !shape.isEmpty()) {
                if (current != WorldCollisionQueries.FluidKind.EMPTY) {
                    boolean solid = Double.isFinite(support);
                    layers.add(new FluidLayer(current, surface, surfaceStatus, solid ? Bottom.SOLID : Bottom.OPEN,
                            solid ? support : Double.NaN));
                    current = WorldCollisionQueries.FluidKind.EMPTY;
                }
                break;
            }
        }
        if (current != WorldCollisionQueries.FluidKind.EMPTY) {
            layers.add(new FluidLayer(current, surface, surfaceStatus, Bottom.RANGE_LIMIT, Double.NaN));
        }
        if (!view.blocks().dependenciesCurrent(dependencies)) return unavailable(ColumnStatus.CHANGED_DURING_QUERY);
        return new Scan(new FluidColumn(ColumnStatus.COMPLETE, layers, dependencies), cacheable);
    }
}
