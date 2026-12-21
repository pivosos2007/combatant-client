/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.util.player;

import combatant.client.util.world.observation.ClientWorldView;
import combatant.client.util.world.observation.WorldCollisionQueries;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.BooleanSupplier;

/** Checks a bounded, block-clear flight corridor before admitting a pursuit target. */
public final class ElytraTargetReachability {
    private static final double APPROACH_RADIUS = 2.4;
    private static final double[] OVERPASS_HEIGHTS = {4.0, 9.0, 16.0, 24.0};

    private ElytraTargetReachability() {
    }

    /** Waypoints exclude the target; an empty route means that it is directly visible. */
    public record Route(List<Vec3> waypoints) {
    }

    public enum SearchStatus { FOUND, PENDING, EXHAUSTED, UNAVAILABLE }

    public record SearchResult(SearchStatus status, Route route, boolean singlePass) { }

    public static Route findRoute(LocalPlayer player, LivingEntity target) {
        return new RouteSearch().advance(player, target, () -> false).route();
    }

    /** Retains only the candidate index. Every accepted route is checked in one live call. */
    public static final class RouteSearch {
        private int next;

        public SearchResult advance(LocalPlayer player, LivingEntity target, BooleanSupplier expired) {
            boolean singlePass = next == 0;
            if (player == null || target == null || isSubmerged(target)) {
                return new SearchResult(SearchStatus.UNAVAILABLE, null, singlePass);
            }
            Vec3 start = player.getEyePosition();
            AABB bounds = target.getBoundingBox();
            Vec3 center = bounds.getCenter();
            double insetX = Math.min(0.22, bounds.getXsize() * 0.25);
            double insetZ = Math.min(0.22, bounds.getZsize() * 0.25);
            Vec3 top = new Vec3(center.x, bounds.maxY - 0.12, center.z);
            Vec3[] contacts = {
                    top, center,
                    center.add(bounds.getXsize() * 0.5 - insetX, 0, 0),
                    center.add(-bounds.getXsize() * 0.5 + insetX, 0, 0),
                    center.add(0, 0, bounds.getZsize() * 0.5 - insetZ),
                    center.add(0, 0, -bounds.getZsize() * 0.5 + insetZ)
            };
            Vec3[] approaches = {
                    new Vec3(center.x, bounds.maxY + 1.1, center.z),
                    new Vec3(center.x + APPROACH_RADIUS, center.y + 0.55, center.z),
                    new Vec3(center.x - APPROACH_RADIUS, center.y + 0.55, center.z),
                    new Vec3(center.x, center.y + 0.55, center.z + APPROACH_RADIUS),
                    new Vec3(center.x, center.y + 0.55, center.z - APPROACH_RADIUS)
            };
            Vec3[] approachContacts = {top, center, center, center, center};
            // Scratch facts are scoped to this live call, never retained across observations.
            Boolean[] validApproach = new Boolean[approaches.length];
            Boolean[] validDeparture = new Boolean[OVERPASS_HEIGHTS.length];
            int overpassStart = contacts.length + approaches.length;
            int end = overpassStart + OVERPASS_HEIGHTS.length * approaches.length;
            double topAltitude = Math.max(start.y, bounds.maxY);
            double maximumLength = start.distanceTo(center) * 1.9 + 24.0;
            while (next < end) {
                if (expired.getAsBoolean()) return new SearchResult(SearchStatus.PENDING, null, false);
                int candidate = next++;
                if (candidate < contacts.length) {
                    Vec3 contact = contacts[candidate];
                    if (!isWaterAt(player.level(), contact) && flightClear(player, start, contact)) {
                        return new SearchResult(SearchStatus.FOUND, new Route(List.of()), singlePass);
                    }
                    continue;
                }
                int index = (candidate - contacts.length) % approaches.length;
                Vec3 approach = approaches[index];
                if (candidate >= overpassStart && allInvalid(validApproach)) {
                    next = end;
                    break;
                }
                if (validApproach[index] == null) {
                    validApproach[index] = freeWaypoint(player, approach) && !isWaterAt(player.level(), approach)
                            && !isWaterAt(player.level(), approachContacts[index])
                            && clear(player, approach, approachContacts[index]);
                }
                if (!validApproach[index]) continue;
                if (candidate < overpassStart) {
                    if (flightClear(player, start, approach)) {
                        return new SearchResult(SearchStatus.FOUND, new Route(List.of(approach)), singlePass);
                    }
                    continue;
                }
                int heightIndex = (candidate - overpassStart) / approaches.length;
                double y = topAltitude + OVERPASS_HEIGHTS[heightIndex];
                Vec3 departure = new Vec3(start.x, y, start.z);
                if (validDeparture[heightIndex] == null) {
                    validDeparture[heightIndex] = freeWaypoint(player, departure) && flightClear(player, start, departure);
                }
                if (!validDeparture[heightIndex]) {
                    next = overpassStart + (heightIndex + 1) * approaches.length;
                    continue;
                }
                Vec3 arrival = new Vec3(approach.x, y, approach.z);
                double length = start.distanceTo(departure) + departure.distanceTo(arrival)
                        + arrival.distanceTo(approach);
                if (length <= maximumLength && freeWaypoint(player, arrival)
                        && flightClear(player, departure, arrival) && flightClear(player, arrival, approach)) {
                    return new SearchResult(SearchStatus.FOUND,
                            new Route(List.of(departure, arrival, approach)), singlePass);
                }
            }
            return new SearchResult(SearchStatus.EXHAUSTED, null, singlePass);
        }

        private static boolean allInvalid(Boolean[] values) {
            for (Boolean value : values) if (!Boolean.FALSE.equals(value)) return false;
            return true;
        }
    }

    public static boolean hasClearSegment(LocalPlayer player, Vec3 from, Vec3 to) {
        return player != null && flightClear(player, from, to);
    }

    public static boolean hasDirectContact(LocalPlayer player, LivingEntity target) {
        if (player == null || target == null || isSubmerged(target)) return false;
        AABB box = target.getBoundingBox();
        Vec3 center = box.getCenter();
        Vec3 upper = new Vec3(center.x, box.maxY - 0.12, center.z);
        return (!isWaterAt(player.level(), upper) && flightClear(player, player.getEyePosition(), upper))
                || (!isWaterAt(player.level(), center) && flightClear(player, player.getEyePosition(), center));
    }

    public static boolean isSubmerged(LivingEntity target) {
        if (target == null) return true;
        AABB bounds = target.getBoundingBox();
        Vec3 center = bounds.getCenter();
        return isWaterAt(target.level(), new Vec3(center.x, bounds.maxY + 0.04, center.z));
    }

    /** A shallow-water target is hittable from the air if its upper hitbox is exposed.
     * Do not remove elytra when only a submerged head (or no body) can be contacted.
     */
    public static boolean isSafeMaceTarget(LivingEntity target) {
        if (target == null || target.isInLava() || isSubmerged(target)) return false;
        AABB box = target.getBoundingBox();
        Vec3 center = box.getCenter();
        double exposed = Math.min(0.45, box.getYsize() * 0.30);
        // Check an actual attack contact below the top, not isInWater(): that
        // flag is true even when a player is only ankle-deep.
        return !isWaterAt(target.level(), new Vec3(center.x, box.maxY - exposed, center.z));
    }

    private static boolean isWaterAt(Level level, Vec3 point) {
        if (!(level instanceof ClientLevel clientLevel)) return true;
        var fluid = ClientWorldView.of(clientLevel).collisions().fluidAt(point);
        return fluid.kind() == WorldCollisionQueries.FluidKind.UNKNOWN
                || fluid.kind() == WorldCollisionQueries.FluidKind.WATER && point.y < fluid.surfaceY() - 0.001;
    }

    private static boolean flightClear(LocalPlayer player, Vec3 start, Vec3 end) {
        if (!clear(player, start, end)) return false;
        double distance = start.distanceTo(end);
        // The pursuit corridor excludes the shooter and target contact margins.
        if (distance > 1.5) {
            Vec3 from = start.lerp(end, 0.5 / distance);
            Vec3 to = start.lerp(end, (distance - 1.0) / distance);
            AABB footprint = new AABB(from.x - 0.32, from.y - 0.32, from.z - 0.32,
                    from.x + 0.32, from.y + 0.32, from.z + 0.32);
            var queries = ClientWorldView.of((ClientLevel) player.level()).collisions();
            var sweep = queries.sweep(player, footprint, to.subtract(from), WorldCollisionQueries.OverlapMode.EFFECTIVE);
            if (sweep.status() != WorldCollisionQueries.Status.CLEAR) return false;
            Vec3 waterFrom = from.add(0.0, -0.30, 0.0);
            Vec3 waterTo = to.add(0.0, -0.30, 0.0);
            if (isWaterAt(player.level(), waterFrom) || isWaterAt(player.level(), waterTo)) return false;
            var water = queries.fluidRay(waterFrom, waterTo, ClipContext.Fluid.WATER);
            if (water.status() != WorldCollisionQueries.Status.CLEAR) return false;
        }
        return true;
    }

    private static boolean freeWaypoint(LocalPlayer player, Vec3 at) {
        AABB volume = new AABB(at.x - 0.34, at.y - 0.56, at.z - 0.34,
                at.x + 0.34, at.y + 0.56, at.z + 0.34);
        return clearVolume(player, volume);
    }

    private static boolean clearVolume(LocalPlayer player, AABB volume) {
        return ClientWorldView.of((ClientLevel) player.level()).collisions()
                .overlap(player, volume, WorldCollisionQueries.OverlapMode.EFFECTIVE).status()
                == WorldCollisionQueries.Status.CLEAR;
    }

    private static boolean clear(LocalPlayer player, Vec3 start, Vec3 end) {
        var obstruction = ClientWorldView.of((ClientLevel) player.level()).collisions().ray(start, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.of(player), false);
        return obstruction.status() == WorldCollisionQueries.Status.CLEAR
                || obstruction.status() == WorldCollisionQueries.Status.HIT
                && obstruction.position().distanceToSqr(start) + 0.01 >= start.distanceToSqr(end);
    }
}
