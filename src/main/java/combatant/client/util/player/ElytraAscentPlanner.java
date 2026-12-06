/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.util.player;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Finds a collision-clear horizontal departure when the ascent column is obstructed. */
public final class ElytraAscentPlanner {
    private static final double[] DEPARTURE_DISTANCES = {2.0, 3.5, 5.0, 7.0};
    private static final double[] DEPARTURE_ANGLES = {0, 45, -45, 90, -90, 135, -135, 180};

    private ElytraAscentPlanner() {
    }

    public record Ascent(boolean verticalClear, Vec3 departure) {
    }

    /** Departure is a horizontal displacement in world coordinates, not a steering position. */
    public static Ascent plan(ElytraEscapePlanner.CollisionWorld world, AABB bounds,
                              Vec3 preference, double rise, Vec3 intendedTravel) {
        double height = Math.max(2.0, Math.min(9.0, rise));
        Vec3 ascent = new Vec3(0.0, height, 0.0);
        if (clear(world, bounds, ascent) && clear(world, bounds, intendedTravel)) {
            return new Ascent(true, null);
        }
        return new Ascent(false, new DepartureSearch().advance(world, bounds, preference, rise, () -> false).departure());
    }

    public record DepartureResult(Vec3 departure, boolean complete, boolean singleObservation) { }

    /** Each attempted departure uses current bounds and current world; no collision result survives a call. */
    public static final class DepartureSearch {
        private int next;

        public void reset() { next = 0; }

        public DepartureResult advance(ElytraEscapePlanner.CollisionWorld world, AABB bounds,
                                       Vec3 preference, double rise, java.util.function.BooleanSupplier expired) {
            boolean singleObservation = next == 0;
            Vec3 ascent = new Vec3(0.0, Math.max(2.0, Math.min(9.0, rise)), 0.0);
            Vec3 forward = new Vec3(preference.x, 0.0, preference.z);
            if (forward.lengthSqr() < 1.0E-5) forward = new Vec3(0.0, 0.0, 1.0);
            forward = forward.normalize();
            int count = DEPARTURE_DISTANCES.length * DEPARTURE_ANGLES.length;
            while (next < count) {
                if (expired.getAsBoolean()) return new DepartureResult(null, false, false);
                int index = next++;
                double distance = DEPARTURE_DISTANCES[index / DEPARTURE_ANGLES.length];
                double radians = Math.toRadians(DEPARTURE_ANGLES[index % DEPARTURE_ANGLES.length]);
                double sin = Math.sin(radians);
                double cos = Math.cos(radians);
                Vec3 departure = new Vec3(
                        (forward.x * cos - forward.z * sin) * distance, 0.0,
                        (forward.x * sin + forward.z * cos) * distance);
                if (clear(world, bounds, departure)
                        && clear(world, bounds.move(departure), ascent)) {
                    reset();
                    return new DepartureResult(departure, true, singleObservation);
                }
            }
            reset();
            return new DepartureResult(null, true, singleObservation);
        }
    }

    public static boolean clear(ElytraEscapePlanner.CollisionWorld world, AABB bounds, Vec3 movement) {
        Vec3 clipped = world.move(bounds, movement);
        return clipped != null && clipped.distanceToSqr(movement) < 0.01;
    }
}
