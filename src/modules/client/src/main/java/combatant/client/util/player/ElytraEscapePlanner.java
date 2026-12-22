/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.util.player;

import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.world.observation.ClientWorldView;
import combatant.client.util.world.observation.WorldCollisionQueries;
import combatant.client.util.world.observation.WorldEnvironmentQueries;
import net.minecraft.client.multiplayer.ClientLevel;
import combatant.client.util.player.ElytraFlightPhysics.FlightModel;
import combatant.client.util.player.ElytraFlightPhysics.GlideHeading;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.UnaryOperator;

/** Evaluates swept collision paths under gliding and attached-firework acceleration. */
public final class ElytraEscapePlanner {
    private static final int MAX_HORIZON = 40;
    private static final float[] YAWS = {0, -12, 12, -28, 28, -55, 55, -90, 90, 180};
    private static final float[] PITCHES = {0, -12, -30, -60, 12, 35, 60};
    private static final double MIN_CLEARANCE = 0.12;
    private static final double MAX_CLEARANCE = 0.4;
    private static final double HARD_LANDING_VERTICAL_SPEED = 0.7;
    private static final double FAST_GROUND_APPROACH_EXPOSURE = 0.30;
    private static final double RAPID_ASCENT_SPEED = 0.17;
    private static final double FLUID_FLOOR_CLEARANCE = 3.0;
    private static final double SHALLOW_FLUID_FLOOR_EXTRA_CLEARANCE = 1.75;
    // Existing flight-safety policy, not a limit on the general environment query.
    private static final int FLUID_SCAN_DEPTH = 12;
    private static final double LAVA_IGNITION_CLEARANCE = 2.0;

    private ElytraEscapePlanner() {
    }

    /** Damage sums projected wall impacts; firstCollisionTick records unsafe contacts. */
    public record Trajectory(float damage, int impactTick, boolean unknown, boolean blockedSteering,
                             Vec3 endPosition, double nearestDistanceSquared, int firstCollisionTick,
                             int waterHazardTick, double waterRisk, int lavaHazardTick, double lavaRisk) {
        public boolean safe() {
            return !unknown && damage <= 0.0f && !blockedSteering && waterHazardTick == 0 && lavaHazardTick == 0;
        }
    }

    public record EscapeChoice(Rotation rotation, Trajectory trajectory) {
    }

    /** Unknown medium coverage must never be treated as zero risk. */
    public record FluidRisk(boolean known, double water, double lava) {
        private static final FluidRisk CLEAR = new FluidRisk(true, 0.0, 0.0);
        private static final FluidRisk UNKNOWN = new FluidRisk(false, Double.NaN, Double.NaN);

        public FluidRisk {
            if (known && (!Double.isFinite(water) || !Double.isFinite(lava) || water < 0.0 || lava < 0.0)) {
                throw new IllegalArgumentException("Invalid fluid risk");
            }
        }

        public boolean safe() { return known && water == 0.0 && lava == 0.0; }
    }

    /** Synchronous, read-only collision and environment queries within one coherent observation. */
    public interface CollisionWorld {
        /** Resolve movement with coverage validation; null means unavailable/unknown. */
        Vec3 move(AABB bounds, Vec3 movement);

        default FluidRisk fluidRisk(AABB bounds, Vec3 movement) {
            return FluidRisk.CLEAR;
        }
    }

    public static CollisionWorld world(LocalPlayer player) {
        return world(player, false, false);
    }

    public static CollisionWorld world(LocalPlayer player, boolean fearLava) {
        return world(player, false, fearLava);
    }

    public static CollisionWorld world(LocalPlayer player, boolean avoidFluidFloor, boolean fearLava) {
        return new LiveCollisionWorld(player, avoidFluidFloor, fearLava);
    }

    public static CollisionWorld searchWorld(LocalPlayer player, boolean avoidFluidFloor, boolean fearLava) {
        return world(player, avoidFluidFloor, fearLava);
    }

    /** Scoped to one synchronous evaluation on the client thread. */
    private static final class LiveCollisionWorld implements CollisionWorld {
        private final LocalPlayer player;
        private final WorldCollisionQueries collisions;
        private final ColumnSource columns;
        private final boolean avoidFluidFloor;
        private final boolean avoidLavaIgnition;

        private LiveCollisionWorld(LocalPlayer player, boolean avoidFluidFloor, boolean fearLava) {
            this.player = player;
            var view = ClientWorldView.of((ClientLevel) player.level());
            this.collisions = view.collisions();
            this.avoidFluidFloor = avoidFluidFloor;
            this.avoidLavaIgnition = fearLava && !player.hasEffect(MobEffects.FIRE_RESISTANCE);
            this.columns = avoidFluidFloor || avoidLavaIgnition ? view.environment().columnBatch()::fluidColumn : null;
        }

        @Override
        public Vec3 move(AABB bounds, Vec3 movement) {
            return collisions.resolveMovement(player, bounds, movement).displacement();
        }

        @Override
        public FluidRisk fluidRisk(AABB bounds, Vec3 movement) {
            return evaluateFluidRisk(bounds, movement, avoidFluidFloor, avoidLavaIgnition,
                    columns);
        }
    }

    @FunctionalInterface
    interface ColumnSource {
        WorldEnvironmentQueries.FluidColumn fluidColumn(int x, int anchorY, int z, int above, int below);
    }

    static FluidRisk evaluateFluidRisk(AABB bounds, Vec3 movement, boolean avoidFluidFloor,
                                       boolean avoidLavaIgnition, ColumnSource columns) {
        if (!avoidFluidFloor && !avoidLavaIgnition) return FluidRisk.CLEAR;
        AABB moved = bounds.move(movement);
        double feet = moved.minY;
        double centerX = (bounds.minX + bounds.maxX) * 0.5;
        double centerZ = (bounds.minZ + bounds.maxZ) * 0.5;
        // Preserve the planner's existing footprint sampling policy. A column is evaluated
        // once for both media, not once for water and again for lava.
        RiskAccumulator risk = new RiskAccumulator(feet, columns, avoidFluidFloor, avoidLavaIgnition);
        risk.sample(centerX + movement.x * 0.5, centerZ + movement.z * 0.5);
        risk.sample(centerX + movement.x, centerZ + movement.z);
        risk.sample(moved.minX + 0.01, moved.minZ + 0.01);
        risk.sample(moved.maxX - 0.01, moved.minZ + 0.01);
        risk.sample(moved.minX + 0.01, moved.maxZ - 0.01);
        risk.sample(moved.maxX - 0.01, moved.maxZ - 0.01);
        return risk.known ? new FluidRisk(true, risk.water, risk.lava) : FluidRisk.UNKNOWN;
    }

    private static final class RiskAccumulator {
        private final double feet;
        private final int anchorY;
        private final ColumnSource columns;
        private final boolean avoidFluidFloor, avoidLavaIgnition;
        // Six probes are defined by the existing planner policy; duplicate columns do not
        // need to validate the same dependency token several times in one operation.
        private final long[] seen = new long[6];
        private int count;
        private boolean known = true;
        private double water, lava;

        private RiskAccumulator(double feet, ColumnSource columns, boolean avoidFluidFloor, boolean avoidLavaIgnition) {
            this.columns = columns;
            this.avoidFluidFloor = avoidFluidFloor;
            this.avoidLavaIgnition = avoidLavaIgnition;
            this.feet = feet;
            this.anchorY = Mth.floor(feet);
        }

        private void sample(double x, double z) {
            if (!known) return;
            int bx = Mth.floor(x), bz = Mth.floor(z);
            long key = ((long) bx << 32) | (bz & 0xFFFFFFFFL);
            for (int i = 0; i < count; i++) if (seen[i] == key) return;
            seen[count++] = key;
            var column = columns.fluidColumn(bx, anchorY, bz, 2, FLUID_SCAN_DEPTH);
            if (!column.complete()) { known = false; return; }
            double waterFloor = Double.NEGATIVE_INFINITY;
            double lavaFloor = Double.NEGATIVE_INFINITY;
            double ignition = Double.NEGATIVE_INFINITY;
            for (var layer : column.layers()) {
                boolean solid = layer.bottom() == WorldEnvironmentQueries.Bottom.SOLID;
                if (layer.kind() == WorldCollisionQueries.FluidKind.WATER) {
                    if (avoidFluidFloor && solid && waterFloor == Double.NEGATIVE_INFINITY) {
                        waterFloor = layer.supportY() + fluidFloorClearance(layer.depth());
                    }
                } else if (layer.kind() == WorldCollisionQueries.FluidKind.LAVA) {
                    if (avoidFluidFloor && solid && lavaFloor == Double.NEGATIVE_INFINITY) {
                        lavaFloor = layer.supportY() + fluidFloorClearance(layer.depth());
                    }
                    if (avoidLavaIgnition) {
                        ignition = Math.max(ignition, layer.surfaceY() + LAVA_IGNITION_CLEARANCE);
                    }
                }
            }
            water = Math.max(water, clearanceRisk(feet, waterFloor));
            lava = Math.max(lava, lavaRiskAtFeet(feet, lavaFloor, ignition, avoidFluidFloor, avoidLavaIgnition));
        }
    }

    static double fluidFloorClearance(double depth) {
        return FLUID_FLOOR_CLEARANCE
                + (depth <= 4.0 ? SHALLOW_FLUID_FLOOR_EXTRA_CLEARANCE : 0.0);
    }

    private static double clearanceRisk(double feet, double limit) {
        return limit == Double.NEGATIVE_INFINITY ? 0.0 : Math.max(0.0, limit - feet);
    }

    static double lavaRiskAtFeet(double feet, double floorLimit, double ignitionLimit,
                                 boolean avoidFloor, boolean avoidIgnition) {
        double floorRisk = avoidFloor ? clearanceRisk(feet, floorLimit) : 0.0;
        return avoidIgnition ? Math.max(floorRisk, clearanceRisk(feet, ignitionLimit)) : floorRisk;
    }

    public static int horizon(Vec3 velocity, Rotation heading, double clearance, int minimum, FlightModel physics) {
        Vec3 forward = new Vec3(velocity.x, 0, velocity.z).normalize();
        Rotation reverse = forward.lengthSqr() > 0.0
                ? Rotation.fromRotationVec(forward.scale(-1)) : heading;
        int recovery = 1;
        Vec3 braking = velocity;
        GlideHeading reverseHeading = ElytraFlightPhysics.prepare(reverse);
        for (; recovery < MAX_HORIZON; recovery++) {
            braking = physics.glide(braking, reverseHeading);
            if (braking.dot(forward) <= 0.3) break;
        }
        double speed = Math.max(0.3, Math.max(velocity.length(),
                physics.afterMove(velocity, heading, 1, physics.possibleBoostTicks()).length()));
        return Math.clamp(Math.max(minimum, recovery + (int) Math.ceil(clearance / speed)), 1, MAX_HORIZON);
    }

    public static Trajectory forecast(CollisionWorld world, AABB bounds, Vec3 velocity, Rotation heading,
                                      int ticks, FlightModel physics) {
        return forecast(world, bounds, velocity, heading, ticks, physics, null);
    }

    public static Trajectory forecast(CollisionWorld world, AABB bounds, Vec3 velocity, Rotation heading,
                                      int ticks, FlightModel physics, Vec3 avoidPoint) {
        return forecast(world, bounds, velocity, heading, ticks, physics, avoidPoint, null);
    }

    /** Returns a complete safe trajectory or null. Rejected rollouts never escape as partial results. */
    public static Trajectory forecastSafe(CollisionWorld world, AABB bounds, Vec3 velocity, Rotation heading,
                                          int ticks, FlightModel physics, Vec3 avoidPoint) {
        return forecast(world, bounds, velocity, heading, ticks, physics, avoidPoint, new SearchConstraint(true, 0.0f));
    }

    private record SearchConstraint(boolean requireSafe, float maximumDamage, boolean rejectImpact) {
        private SearchConstraint(boolean requireSafe, float maximumDamage) {
            this(requireSafe, maximumDamage, false);
        }

        boolean rejects(float damage, boolean blocked, int waterTick, int lavaTick) {
            return meaningfulReduction(damage, maximumDamage)
                    || rejectImpact && (damage > 0.0f || blocked)
                    || requireSafe && (damage > 0.0f || blocked || waterTick != 0 || lavaTick != 0);
        }

        boolean rejects(Trajectory trajectory) {
            return trajectory == null || trajectory.unknown() || requireSafe && !trajectory.safe()
                    || rejects(trajectory.damage(), trajectory.blockedSteering(),
                    trajectory.waterHazardTick(), trajectory.lavaHazardTick());
        }
    }

    private static Trajectory forecast(CollisionWorld world, AABB bounds, Vec3 velocity, Rotation heading,
                                       int ticks, FlightModel physics, Vec3 avoidPoint, SearchConstraint constraint) {
        return new ForecastSeries(world, bounds, velocity, heading, physics, avoidPoint, constraint).at(ticks);
    }

    public record SafetyForecast(Trajectory trajectory, int horizon) { }

    /** Evaluate the primary horizon and extend its existing rollouts for fluid safety if requested.
     * The additional horizon is caller policy. All state belongs to this synchronous evaluation.
     */
    public static SafetyForecast forecastWithFluidHorizon(CollisionWorld world, AABB bounds, Vec3 velocity,
                                                           Rotation heading, int horizon, int fluidHorizon,
                                                           FlightModel physics) {
        return forecastWithFluidHorizon(world, bounds, velocity, heading, horizon, fluidHorizon, physics, null);
    }

    /** Null denotes an irrecoverable primary-horizon rejection of a proposed boost. */
    public static SafetyForecast forecastBoostAdmission(CollisionWorld world, AABB bounds, Vec3 velocity,
                                                         Rotation heading, int horizon, int fluidHorizon,
                                                         FlightModel physics) {
        return forecastWithFluidHorizon(world, bounds, velocity, heading, horizon, fluidHorizon, physics,
                new SearchConstraint(false, 0.0f, true));
    }

    private static SafetyForecast forecastWithFluidHorizon(CollisionWorld world, AABB bounds, Vec3 velocity,
                                                            Rotation heading, int horizon, int fluidHorizon,
                                                            FlightModel physics, SearchConstraint primaryConstraint) {
        var series = new ForecastSeries(world, bounds, velocity, heading, physics, null, primaryConstraint);
        var primary = series.at(horizon);
        if (primary == null) return null;
        // Extension is selected only when it detects a fluid hazard. Its other contacts
        // must not reject a safe primary result when there is no such hazard.
        series.constraint = null;
        if (fluidHorizon > horizon) {
            var extended = series.at(fluidHorizon);
            if (extended.waterHazardTick() > 0 || extended.lavaHazardTick() > 0) {
                return new SafetyForecast(extended, fluidHorizon);
            }
        }
        return new SafetyForecast(primary, horizon);
    }

    // Immutable checkpoint: no live entities, no copying a list of samples per branch.
    private record Rollout(AABB bounds, Vec3 velocity, int completedTicks, boolean terminal,
                           Trajectory trajectory) { }

    /** Not a persistent cache. The world and actor context must stay coherent for the duration
     * of the enclosing client-thread query. Each branch extends only its own previous state.
     */
    private static final class ForecastSeries {
        private final CollisionWorld world;
        private final Rotation heading;
        private final GlideHeading prepared;
        private final FlightModel physics;
        private final Vec3 avoidPoint;
        private SearchConstraint constraint;
        private final BranchPair after;
        private final BranchPair before;

        private ForecastSeries(CollisionWorld world, AABB bounds, Vec3 velocity, Rotation heading,
                               FlightModel physics, Vec3 avoidPoint, SearchConstraint constraint) {
            this.world = world;
            this.heading = heading;
            this.prepared = ElytraFlightPhysics.prepare(heading);
            this.physics = physics;
            this.avoidPoint = avoidPoint;
            this.constraint = constraint;
            var initial = new Rollout(bounds, velocity, 0, false,
                    new Trajectory(0.0f, 0, false, false, bounds.getCenter(),
                            Double.POSITIVE_INFINITY, 0, 0, 0.0, 0, 0.0));
            int guaranteed = Math.max(0, physics.guaranteedBoostTicks());
            int possible = Math.max(0, physics.possibleBoostTicks());
            after = new BranchPair(initial, guaranteed, possible, false);
            before = possible > 0 ? new BranchPair(initial, possible,
                    guaranteed > 0 ? guaranteed : possible, true) : null;
        }

        private Trajectory at(int horizon) {
            if (!after.at(horizon)) return null;
            // Preserve the original left-to-right aggregation: worst() combines facts
            // and selects an end position, so it is not an associative reduction.
            var result = after.first.trajectory();
            if (after.firstBoost != after.secondBoost) result = worst(result, after.second.trajectory());
            if (before == null) return result;
            if (!before.at(horizon)) return null;
            result = worst(result, before.first.trajectory());
            if (before.firstBoost != before.secondBoost) result = worst(result, before.second.trajectory());
            return result;
        }

        private boolean rejected(Rollout state) {
            return state == null || constraint != null && constraint.rejects(state.trajectory());
        }

        private Rollout extend(Rollout state, int horizon, int boostTicks, boolean boostBeforeMove) {
            return advance(world, state, heading, prepared, horizon, physics,
                    boostTicks, boostBeforeMove, avoidPoint, constraint);
        }

        /** Same-order boost variants share their exact prefix until their active ticks diverge. */
        private final class BranchPair {
            private Rollout first, second;
            private final int firstBoost, secondBoost;
            private final boolean beforeMove;

            private BranchPair(Rollout initial, int firstBoost, int secondBoost, boolean beforeMove) {
                this.first = this.second = initial;
                this.firstBoost = firstBoost;
                this.secondBoost = secondBoost;
                this.beforeMove = beforeMove;
            }

            private boolean at(int horizon) {
                if (first == second) {
                    int sharedEnd = firstBoost == secondBoost ? horizon
                            : Math.min(horizon, Math.min(firstBoost, secondBoost));
                    var shared = extend(first, sharedEnd, firstBoost, beforeMove);
                    if (rejected(shared)) return false;
                    first = second = shared;
                    if (shared.terminal() || sharedEnd == horizon) return true;
                }
                first = extend(first, horizon, firstBoost, beforeMove);
                if (rejected(first)) return false;
                second = extend(second, horizon, secondBoost, beforeMove);
                return !rejected(second);
            }
        }
    }

    private static Rollout advance(CollisionWorld world, Rollout initial, Rotation heading,
                                   GlideHeading prepared, int ticks, FlightModel physics,
                                   int boostTicks, boolean boostBeforeMove,
                                   Vec3 avoidPoint, SearchConstraint constraint) {
        if (initial.terminal() || initial.completedTicks() >= ticks) return initial;
        AABB bounds = initial.bounds();
        Vec3 velocity = initial.velocity();
        var previous = initial.trajectory();
        float totalDamage = previous.damage();
        int impactTick = previous.impactTick();
        int firstCollisionTick = previous.firstCollisionTick();
        boolean blockedSteering = previous.blockedSteering();
        double nearestDistance = previous.nearestDistanceSquared();
        int firstWaterHazardTick = previous.waterHazardTick();
        double maxWaterRisk = previous.waterRisk();
        int firstLavaHazardTick = previous.lavaHazardTick();
        double maxLavaRisk = previous.lavaRisk();
        for (int tick = initial.completedTicks(); tick < ticks; ) {
            ++tick;
            if (boostBeforeMove) velocity = physics.afterMove(velocity, heading, tick, boostTicks);
            Vec3 attempted = physics.glide(velocity, prepared);
            if (!finite(attempted)) {
                return new Rollout(bounds, velocity, tick - 1, true,
                        new Trajectory(totalDamage, impactTick, true, blockedSteering,
                                bounds.getCenter(), nearestDistance, firstCollisionTick, firstWaterHazardTick, maxWaterRisk,
                                firstLavaHazardTick, maxLavaRisk));
            }
            Vec3 clipped = world.move(bounds, attempted);
            if (!finite(clipped)) {
                return new Rollout(bounds, velocity, tick - 1, true,
                        new Trajectory(totalDamage, impactTick, true, blockedSteering,
                                bounds.getCenter(), nearestDistance, firstCollisionTick, firstWaterHazardTick, maxWaterRisk,
                                firstLavaHazardTick, maxLavaRisk));
            }
            boolean horizontalContact = !Mth.equal(attempted.x, clipped.x) || !Mth.equal(attempted.z, clipped.z);
            boolean verticalContact = !Mth.equal(attempted.y, clipped.y);
            double margin = Math.clamp(MIN_CLEARANCE + attempted.horizontalDistance() * 0.03,
                    MIN_CLEARANCE, MAX_CLEARANCE);
            boolean fastGroundApproach = attempted.y < 0.0
                    && (attempted.y <= -HARD_LANDING_VERTICAL_SPEED
                    || -attempted.y * attempted.horizontalDistance() >= FAST_GROUND_APPROACH_EXPOSURE);
            double lowerClearance = fastGroundApproach ? MIN_CLEARANCE : 0.0;
            double upperClearance = attempted.y >= RAPID_ASCENT_SPEED ? MIN_CLEARANCE : 0.0;
            AABB clearanceBounds = new AABB(
                    bounds.minX - margin, bounds.minY - lowerClearance, bounds.minZ - margin,
                    bounds.maxX + margin, bounds.maxY + upperClearance, bounds.maxZ + margin
            );
            Vec3 clearanceClipped = world.move(clearanceBounds, attempted);
            if (!finite(clearanceClipped)) {
                return new Rollout(bounds, velocity, tick - 1, true,
                        new Trajectory(totalDamage, impactTick, true, blockedSteering,
                                bounds.getCenter(), nearestDistance, firstCollisionTick, firstWaterHazardTick, maxWaterRisk,
                                firstLavaHazardTick, maxLavaRisk));
            }
            boolean horizontalClearanceContact = !Mth.equal(attempted.x, clearanceClipped.x)
                    || !Mth.equal(attempted.z, clearanceClipped.z);
            boolean verticalClearanceContact = (lowerClearance > 0.0 || upperClearance > 0.0)
                    && !Mth.equal(attempted.y, clearanceClipped.y);
            boolean unsafeLanding = verticalContact && fastGroundApproach;
            boolean contact = horizontalContact || horizontalClearanceContact
                    || verticalClearanceContact || unsafeLanding;
            if (contact && firstCollisionTick == 0) firstCollisionTick = tick;
            blockedSteering |= contact;

            float impact = ElytraImpactDamageUtil.projectedFlightDamage(velocity, attempted, clipped);
            if (impact > 0.0f) {
                totalDamage += impact;
                if (impactTick == 0) impactTick = tick;
            }
            if (constraint != null && constraint.rejects(totalDamage, blockedSteering,
                    firstWaterHazardTick, firstLavaHazardTick)) return null;
            if (avoidPoint != null) {
                Vec3 start = bounds.getCenter();
                double fraction = clipped.lengthSqr() > 0.0
                        ? Math.clamp(avoidPoint.subtract(start).dot(clipped) / clipped.lengthSqr(), 0.0, 1.0) : 0.0;
                nearestDistance = Math.min(nearestDistance, start.add(clipped.scale(fraction)).distanceToSqr(avoidPoint));
            }
            FluidRisk risk = world.fluidRisk(bounds, clipped);
            if (!risk.known()) {
                return new Rollout(bounds, velocity, tick - 1, true,
                        new Trajectory(totalDamage, impactTick, true, blockedSteering,
                                bounds.getCenter(), nearestDistance, firstCollisionTick, firstWaterHazardTick, maxWaterRisk,
                                firstLavaHazardTick, maxLavaRisk));
            }
            if (risk.water() > 0.0) {
                if (firstWaterHazardTick == 0) firstWaterHazardTick = tick;
                maxWaterRisk = Math.max(maxWaterRisk, risk.water());
            }
            if (risk.lava() > 0.0) {
                if (firstLavaHazardTick == 0) firstLavaHazardTick = tick;
                maxLavaRisk = Math.max(maxLavaRisk, risk.lava());
            }
            if (constraint != null && constraint.rejects(totalDamage, blockedSteering,
                    firstWaterHazardTick, firstLavaHazardTick)) return null;
            bounds = bounds.move(clipped);
            if (verticalContact && attempted.y < 0.0) {
                return new Rollout(bounds, velocity, tick, true,
                        new Trajectory(totalDamage, impactTick, false, blockedSteering,
                                bounds.getCenter(), nearestDistance, firstCollisionTick, firstWaterHazardTick, maxWaterRisk,
                                firstLavaHazardTick, maxLavaRisk));
            }
            velocity = ElytraImpactDamageUtil.postCollisionVelocity(attempted, clipped);
            if (!boostBeforeMove) velocity = physics.afterMove(velocity, heading, tick, boostTicks);
        }
        return new Rollout(bounds, velocity, ticks, false,
                new Trajectory(totalDamage, impactTick, false, blockedSteering,
                        bounds.getCenter(), nearestDistance, firstCollisionTick, firstWaterHazardTick, maxWaterRisk,
                        firstLavaHazardTick, maxLavaRisk));
    }

    private static Trajectory worst(Trajectory first, Trajectory second) {
        Trajectory worse = compareRisk(first, second) >= 0 ? first : second;
        int firstContact = first.firstCollisionTick() == 0 ? second.firstCollisionTick()
                : second.firstCollisionTick() == 0 ? first.firstCollisionTick()
                : Math.min(first.firstCollisionTick(), second.firstCollisionTick());
        int waterContact = first.waterHazardTick() == 0 ? second.waterHazardTick()
                : second.waterHazardTick() == 0 ? first.waterHazardTick()
                : Math.min(first.waterHazardTick(), second.waterHazardTick());
        int lavaContact = first.lavaHazardTick() == 0 ? second.lavaHazardTick()
                : second.lavaHazardTick() == 0 ? first.lavaHazardTick()
                : Math.min(first.lavaHazardTick(), second.lavaHazardTick());
        return new Trajectory(Math.max(first.damage(), second.damage()), worse.impactTick(),
                first.unknown() || second.unknown(), first.blockedSteering() || second.blockedSteering(),
                worse.endPosition(), Math.min(first.nearestDistanceSquared(), second.nearestDistanceSquared()),
                firstContact, waterContact, Math.max(first.waterRisk(), second.waterRisk()),
                lavaContact, Math.max(first.lavaRisk(), second.lavaRisk()));
    }

    public static EscapeChoice findSaferEscape(CollisionWorld world, AABB bounds, Vec3 velocity,
                                               Rotation intended, Rotation committed, int horizon,
                                               FlightModel physics, Trajectory baseline,
                                               UnaryOperator<Rotation> normalize) {
        if (baseline.safe()) return null;
        EscapeChoice best = null;
        // Damage and hazard/contact flags are monotonic within a rollout. An unknown
        // baseline admits only safe alternatives; a known baseline cannot be beaten by
        // a strictly worse accumulated damage. Do not rank incomplete trajectories.
        var constraint = new SearchConstraint(baseline.unknown(), baseline.damage());
        for (Rotation candidate : escapeCandidates(velocity, intended, committed, normalize)) {
            Trajectory outcome = forecast(world, bounds, velocity, candidate, horizon, physics, null, constraint);
            if (outcome == null || !better(outcome, baseline)) continue;
            if (best == null || compareEscape(outcome, candidate, best.trajectory(), best.rotation(), intended) < 0) {
                best = new EscapeChoice(candidate, outcome);
                if (outcome.safe() && (candidate.equals(committed) || deviation(candidate, intended) <= 12.0)) return best;
            }
        }
        return best;
    }

    public static List<Rotation> escapeCandidates(Vec3 velocity, Rotation intended, Rotation committed,
                                                  UnaryOperator<Rotation> normalize) {
        var candidates = new ArrayList<Rotation>();
        var evaluated = new HashSet<Rotation>();
        if (committed != null) {
            evaluated.add(committed);
            candidates.add(committed);
        }
        Vec3 forward = new Vec3(velocity.x, 0, velocity.z);
        float yaw = forward.lengthSqr() > 1.0E-8 ? Rotation.fromRotationVec(forward).yaw() : intended.yaw();
        for (float yawOffset : YAWS) {
            for (int pitchIndex = -1; pitchIndex < PITCHES.length; pitchIndex++) {
                float pitch = pitchIndex < 0 ? intended.pitch() : PITCHES[pitchIndex];
                Rotation candidate = normalize.apply(new Rotation(yaw + yawOffset, pitch));
                if (evaluated.add(candidate)) candidates.add(candidate);
            }
        }
        return List.copyOf(candidates);
    }

    static Trajectory evaluateEscapeCandidate(CollisionWorld world, AABB bounds, Vec3 velocity,
                                               Rotation candidate, int horizon, FlightModel physics,
                                               Trajectory baseline) {
        var result = forecast(world, bounds, velocity, candidate, horizon, physics, null,
                new SearchConstraint(baseline.unknown(), baseline.damage()));
        return result != null && better(result, baseline) ? result : null;
    }

    static int compareEscape(Trajectory first, Rotation firstHeading, Trajectory second,
                             Rotation secondHeading, Rotation intended) {
        int risk = compareRisk(first, second);
        return risk != 0 ? risk : Double.compare(deviation(firstHeading, intended), deviation(secondHeading, intended));
    }

    private static boolean better(Trajectory alternative, Trajectory original) {
        if (alternative.unknown()) return false;
        if (original.unknown()) return alternative.safe();
        return compareRisk(alternative, original) < 0;
    }

    private static int compareRisk(Trajectory first, Trajectory second) {
        if (first.unknown() != second.unknown()) return first.unknown() ? 1 : -1;
        if (first.safe() != second.safe()) return first.safe() ? -1 : 1;
        if (meaningfulReduction(first.damage(), second.damage())) return 1;
        if (meaningfulReduction(second.damage(), first.damage())) return -1;
        if (first.blockedSteering() != second.blockedSteering()) return first.blockedSteering() ? 1 : -1;
        if (first.lavaRisk() != second.lavaRisk()) return Double.compare(first.lavaRisk(), second.lavaRisk());
        if (first.waterRisk() != second.waterRisk()) return Double.compare(first.waterRisk(), second.waterRisk());
        int la = first.lavaHazardTick() == 0 ? Integer.MAX_VALUE : first.lavaHazardTick();
        int lb = second.lavaHazardTick() == 0 ? Integer.MAX_VALUE : second.lavaHazardTick();
        if (la != lb) return Integer.compare(lb, la);
        int wa = first.waterHazardTick() == 0 ? Integer.MAX_VALUE : first.waterHazardTick();
        int wb = second.waterHazardTick() == 0 ? Integer.MAX_VALUE : second.waterHazardTick();
        if (wa != wb) return Integer.compare(wb, wa);
        int a = first.firstCollisionTick() == 0 ? Integer.MAX_VALUE : first.firstCollisionTick();
        int b = second.firstCollisionTick() == 0 ? Integer.MAX_VALUE : second.firstCollisionTick();
        return Integer.compare(b, a);
    }

    public static boolean meaningfulReduction(float originalDamage, float replacementDamage) {
        return Float.isFinite(originalDamage) && Float.isFinite(replacementDamage)
                && originalDamage - replacementDamage > 1.0E-4f;
    }

    static double deviation(Rotation candidate, Rotation intended) {
        return Math.hypot(Mth.wrapDegrees(candidate.yaw() - intended.yaw()), candidate.pitch() - intended.pitch());
    }

    private static boolean finite(Vec3 vector) {
        return vector != null && Double.isFinite(vector.x) && Double.isFinite(vector.y) && Double.isFinite(vector.z);
    }
}
