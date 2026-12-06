/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.entity.simulation;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;
import combatant.client.util.player.simulation.PlayerSimulationCache;

/**
 * Predicts passengers by following the predicted vehicle position and rotating
 * the current passenger offset by the vehicle yaw delta.
 */
public enum MountedEntityPrediction {
    ;

    public static Vec3 predictMountedPosition(Entity entity, double ticks) {
        if (entity == null) {
            return Vec3.ZERO;
        }

        if (!Double.isFinite(ticks) || ticks <= 0.0) return entity.position();

        Entity vehicle = entity.getVehicle();
        if (vehicle == null) return entity.position();

        VehiclePose predicted = predictVehiclePose(vehicle, ticks);
        float currentYaw = vehicle.getYRot();
        Vec3 currentOffset = entity.position().subtract(vehicle.position());
        Vec3 localOffset = rotateY(currentOffset, -currentYaw);
        Vec3 rotatedOffset = rotateY(localOffset, predicted.yaw());
        return predicted.position().add(rotatedOffset);
    }

    private record VehiclePose(Vec3 position, float yaw) { }

    private static VehiclePose predictVehiclePose(Entity vehicle, double ticks) {
        float yaw = vehicle.getYRot();
        float observedYaw = yaw + Mth.wrapDegrees(yaw - vehicle.yRotO) * (float) ticks;
        if (vehicle.isPassenger()) {
            return new VehiclePose(predictMountedPosition(vehicle, ticks), observedYaw);
        }

        int horizon = (int) Math.ceil(ticks);
        if (vehicle instanceof AbstractBoat boat) {
            var simulation = BoatSimulationCache.getSimulation(boat);
            var snapshot = simulation == null ? null : simulation.getSnapshotAt(horizon);
            if (snapshot != null) return new VehiclePose(snapshot.pos(), snapshot.yaw());
            // The position-only API retains an explicitly approximate fallback for callers
            // that cannot consume a missing physics sample. This is not a collision-free result.
            Vec3 observed = boat.isLocalInstanceAuthoritative() ? boat.getDeltaMovement()
                    : boat.position().subtract(boat.xo, boat.yo, boat.zo);
            return new VehiclePose(boat.position().add(observed.scale(ticks)), observedYaw);
        }

        if (vehicle instanceof Player player) {
            var simulation = PlayerSimulationCache.getSimulationForOtherPlayers(player);
            var snapshot = simulation == null ? null : simulation.getSnapshotAt(horizon);
            if (snapshot != null) return new VehiclePose(snapshot.pos(), observedYaw);
        }

        return new VehiclePose(PositionPredictor.predictEntityPos(vehicle, ticks), observedYaw);
    }

    private static Vec3 rotateY(Vec3 vec, float yawDegrees) {
        double rad = Math.toRadians(yawDegrees);
        double sin = Math.sin(rad);
        double cos = Math.cos(rad);
        double x = vec.x * cos - vec.z * sin;
        double z = vec.x * sin + vec.z * cos;
        return new Vec3(x, vec.y, z);
    }
}
