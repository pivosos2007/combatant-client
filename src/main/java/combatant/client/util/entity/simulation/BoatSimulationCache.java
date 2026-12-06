/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.entity.simulation;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.block.LilyPadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.util.world.observation.ClientWorldView;
import combatant.client.util.world.observation.WorldBlockQueries.RegionDependencies;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat.Status;

import java.util.List;
import java.util.Map;
import java.util.IdentityHashMap;

/** Shares passive boat predictions for one active client observation. */
public final class BoatSimulationCache {

    public static final BoatSimulationCache INSTANCE = new BoatSimulationCache();

    private final Map<AbstractBoat, SimulatedBoatCache> cache = new IdentityHashMap<>();

    private BoatSimulationCache() { }

    /** Null when the boat is not in the active client world. */
    public static SimulatedBoatCache getSimulation(AbstractBoat boat) {
        var view = ClientWorldView.current();
        if (view == null || boat == null || boat.isRemoved() || boat.level() != Minecraft.getInstance().level) return null;
        var previous = INSTANCE.cache.get(boat);
        if (previous != null && previous.series.current()) return previous;
        if (previous != null) previous.series.invalidate();
        var next = new SimulatedBoatCache(boat, view);
        INSTANCE.cache.put(boat, next);
        return next;
    }

    @EventHandler
    private void onGameTick(GameTickEvent event) {
        clear();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        clear();
    }

    private void clear() {
        for (var prediction : cache.values()) prediction.series.invalidate();
        cache.clear();
    }

    public static final class SimulatedBoatCache {
        private final BoatActorState source;
        private final ActorPredictionSeries<BoatSnapshot> series;

        private SimulatedBoatCache(AbstractBoat boat, ClientWorldView view) {
            source = BoatActorState.capture(boat, view);
            series = new ActorPredictionSeries<>(new SimulatedBoat(source, new BoatSimulationWorld(boat, view)));
        }

        public BoatActorState source() { return source; }

        public ActorPredictionSeries.Result<BoatSnapshot> predictionAt(int ticks) {
            return series.predictionAt(ticks);
        }

        /** Null for an unavailable or stale requested sample. */
        public BoatSnapshot getSnapshotAt(int ticks) {
            return series.getSnapshotAt(ticks);
        }

        public RegionDependencies blockDependencies() { return series.blockDependencies(); }

        public List<BoatSnapshot> capturedSamples() { return series.capturedSamples(); }
    }

    /** Medium is the status used by the last step; at tick zero it may not yet be observed. */
    public record BoatSnapshot(Vec3 pos, float yaw, Vec3 velocity, AABB bounds, Status medium) { }

    private static final class BoatSimulationWorld extends ActorSimulationWorld {
        private BoatSimulationWorld(AbstractBoat boat, ClientWorldView view) {
            super(boat, view);
        }

        boolean current(BoatActorState source) {
            return scopeCurrent(source.observation(), source.actorAge())
                    && source.matches((AbstractBoat) actor) && contextCurrent();
        }
    }

    private static final class SimulatedBoat implements ActorPredictionSeries.Stepper<BoatSnapshot> {
        private final BoatActorState source;
        private final BoatActorState.Profile profile;
        private final BoatSimulationWorld world;
        private float yaw;
        private Vec3 pos;
        private Vec3 velocity;
        private AABB boundingBox;
        private float yawVelocity;
        private double waterLevel;
        private float nearbySlipperiness;
        private Status location;
        private Status lastStatus;
        private double fallVelocity;

        private SimulatedBoat(BoatActorState source, BoatSimulationWorld world) {
            this.source = source;
            this.profile = source.profile();
            this.world = world;
            var motion = source.motion();
            this.pos = motion.position();
            this.velocity = motion.velocity();
            this.boundingBox = motion.bounds();
            this.yaw = motion.yaw();
            this.yawVelocity = motion.yawVelocity();
            this.location = motion.medium();
            this.fallVelocity = motion.lastVerticalVelocity();
        }

        @Override
        public boolean scopeCurrent() {
            return world.scopeCurrent(source.observation(), source.actorAge());
        }

        @Override
        public boolean current() {
            return world.current(source);
        }

        @Override
        public RegionDependencies dependencies() { return world.dependencies(); }

        @Override
        public BoatSnapshot snapshot() {
            return new BoatSnapshot(pos, yaw, velocity, boundingBox, location);
        }

        @Override
        public void tick() {
            lastStatus = location;
            location = checkLocation();
            updateVelocity();
            // The profile coasts: no hypothetical paddle inputs or module events.
            if (profile.hasPassengers()) yaw += yawVelocity;
            move();
        }

        private void move() {
            Vec3 attempted = velocity;
            Vec3 adjusted = world.resolve(boundingBox, attempted, false, 0.0f);
            pos = pos.add(adjusted);
            boundingBox = boundingBox.move(adjusted);
            // AbstractBoat.checkFallDamage samples the pre-contact vertical velocity.
            fallVelocity = attempted.y;
            velocity = new Vec3(Mth.equal(attempted.x, adjusted.x) ? attempted.x : 0.0,
                    attempted.y == adjusted.y ? attempted.y : 0.0,
                    Mth.equal(attempted.z, adjusted.z) ? attempted.z : 0.0);
        }

        private Status checkLocation() {
            Status underWater = getUnderWaterLocation();
            if (underWater != null) {
                waterLevel = boundingBox.maxY;
                return underWater;
            }
            if (checkBoatInWater()) {
                return Status.IN_WATER;
            }
            float slipperiness = getNearbySlipperiness();
            if (slipperiness > 0.0f) {
                nearbySlipperiness = slipperiness;
                return Status.ON_LAND;
            }
            return Status.IN_AIR;
        }

        private void updateVelocity() {
            double gravity = -profile.gravity();
            double buoyancy = 0.0;
            float drag = 0.05f;

            if (lastStatus == Status.IN_AIR && location != Status.IN_AIR && location != Status.ON_LAND) {
                waterLevel = pos.y + profile.height();
                double surfaceY = getWaterLevelAbove() - profile.height() + 0.101;
                AABB movedBox = boundingBox.move(0.0, surfaceY - pos.y, 0.0);
                if (world.noCollision(movedBox)) {
                    pos = new Vec3(pos.x, surfaceY, pos.z);
                    boundingBox = movedBox;
                    velocity = new Vec3(velocity.x, 0.0, velocity.z);
                    fallVelocity = 0.0;
                }
                location = Status.IN_WATER;
            } else {
                if (location == Status.IN_WATER) {
                    buoyancy = (waterLevel - pos.y) / profile.height();
                    drag = 0.9f;
                } else if (location == Status.UNDER_FLOWING_WATER) {
                    gravity = -7.0E-4;
                    drag = 0.9f;
                } else if (location == Status.UNDER_WATER) {
                    buoyancy = 0.01f;
                    drag = 0.45f;
                } else if (location == Status.IN_AIR) {
                    drag = 0.9f;
                } else if (location == Status.ON_LAND) {
                    drag = nearbySlipperiness;
                    if (profile.playerControlled()) {
                        nearbySlipperiness /= 2.0f;
                    }
                }

                velocity = new Vec3(velocity.x * drag, velocity.y + gravity, velocity.z * drag);
                yawVelocity *= drag;
                if (buoyancy > 0.0) {
                    velocity = new Vec3(
                            velocity.x,
                            (velocity.y + buoyancy * (profile.defaultGravity() / 0.65)) * 0.75,
                            velocity.z
                    );
                }
            }
        }

        private float getWaterLevelAbove() {
            AABB box = boundingBox;
            int minX = Mth.floor(box.minX);
            int maxX = Mth.ceil(box.maxX);
            int minY = Mth.floor(box.maxY);
            int maxY = Mth.ceil(box.maxY - fallVelocity);
            int minZ = Mth.floor(box.minZ);
            int maxZ = Mth.ceil(box.maxZ);
            BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();

            for (int y = minY; y < maxY; y++) {
                float fluidHeight = 0.0f;
                waterLayer: for (int x = minX; x < maxX; x++) {
                    for (int z = minZ; z < maxZ; z++) {
                        mutable.set(x, y, z);
                        FluidState fluidState = world.fluid(mutable);
                        if (fluidState.is(FluidTags.WATER)) {
                            fluidHeight = Math.max(fluidHeight, (float) world.fluidHeight(mutable, fluidState));
                        }
                        if (fluidHeight >= 1.0f) {
                            break waterLayer;
                        }
                    }
                }
                if (fluidHeight < 1.0f) {
                    return y + fluidHeight;
                }
            }

            return maxY + 1.0f;
        }

        private float getNearbySlipperiness() {
            AABB box = boundingBox;
            AABB sample = new AABB(box.minX, box.minY - 0.001, box.minZ, box.maxX, box.minY, box.maxZ);
            int minX = Mth.floor(sample.minX) - 1;
            int maxX = Mth.ceil(sample.maxX) + 1;
            int minY = Mth.floor(sample.minY) - 1;
            int maxY = Mth.ceil(sample.maxY) + 1;
            int minZ = Mth.floor(sample.minZ) - 1;
            int maxZ = Mth.ceil(sample.maxZ) + 1;
            VoxelShape shape = Shapes.create(sample);
            float slipperiness = 0.0f;
            int count = 0;
            BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();

            for (int x = minX; x < maxX; x++) {
                for (int z = minZ; z < maxZ; z++) {
                    int edge = (x != minX && x != maxX - 1 ? 0 : 1) + (z != minZ && z != maxZ - 1 ? 0 : 1);
                    if (edge == 2) {
                        continue;
                    }
                    for (int y = minY; y < maxY; y++) {
                        if (edge <= 0 || y != minY && y != maxY - 1) {
                            mutable.set(x, y, z);
                            BlockState state = world.block(mutable);
                            if (!(state.getBlock() instanceof LilyPadBlock)
                                    && Shapes.joinIsNotEmpty(world.blockShape(mutable, state).move(mutable), shape, BooleanOp.AND)) {
                                slipperiness += state.getBlock().getFriction();
                                count++;
                            }
                        }
                    }
                }
            }

            return count == 0 ? 0.0f : slipperiness / count;
        }

        private boolean checkBoatInWater() {
            AABB box = boundingBox;
            int minX = Mth.floor(box.minX);
            int maxX = Mth.ceil(box.maxX);
            int minY = Mth.floor(box.minY);
            int maxY = Mth.ceil(box.minY + 0.001);
            int minZ = Mth.floor(box.minZ);
            int maxZ = Mth.ceil(box.maxZ);
            boolean inWater = false;
            waterLevel = -Double.MAX_VALUE;
            BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();

            for (int x = minX; x < maxX; x++) {
                for (int y = minY; y < maxY; y++) {
                    for (int z = minZ; z < maxZ; z++) {
                        mutable.set(x, y, z);
                        FluidState fluidState = world.fluid(mutable);
                        if (fluidState.is(FluidTags.WATER)) {
                            float height = y + (float) world.fluidHeight(mutable, fluidState);
                            waterLevel = Math.max(height, waterLevel);
                            inWater |= box.minY < height;
                        }
                    }
                }
            }
            return inWater;
        }

        private Status getUnderWaterLocation() {
            AABB box = boundingBox;
            double top = box.maxY + 0.001;
            int minX = Mth.floor(box.minX);
            int maxX = Mth.ceil(box.maxX);
            int minY = Mth.floor(box.maxY);
            int maxY = Mth.ceil(top);
            int minZ = Mth.floor(box.minZ);
            int maxZ = Mth.ceil(box.maxZ);
            boolean still = false;
            BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();

            for (int x = minX; x < maxX; x++) {
                for (int y = minY; y < maxY; y++) {
                    for (int z = minZ; z < maxZ; z++) {
                        mutable.set(x, y, z);
                        FluidState fluidState = world.fluid(mutable);
                        if (fluidState.is(FluidTags.WATER) && top < mutable.getY() + (float) world.fluidHeight(mutable, fluidState)) {
                            if (!fluidState.isSource()) {
                                return Status.UNDER_FLOWING_WATER;
                            }
                            still = true;
                        }
                    }
                }
            }

            return still ? Status.UNDER_WATER : null;
        }
    }
}
