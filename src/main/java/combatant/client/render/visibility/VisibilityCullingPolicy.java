/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.visibility;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Pure culling policy helpers shared by the live service and tests. None of these methods
 * touch the world or schedule work.
 */
public final class VisibilityCullingPolicy {
    public static final double TRACE_DISTANCE = 128.0;
    public static final double BLOCK_ENTITY_TRACE_DISTANCE = 64.0;
    public static final double MAX_HITBOX_SIZE = 50.0;
    public static final double CAMERA_CELL_SIZE = 0.5;
    public static final double VELOCITY_LOOKAHEAD_TICKS = 5.0;
    public static final double MAX_VELOCITY_EXPANSION = 10.0;
    public static final long FORCE_VISIBLE_DURATION_MS = 1_000L;

    private VisibilityCullingPolicy() {
    }

    public static boolean validBox(AABB box) {
        if (box == null) return false;
        return finite(box.minX, box.minY, box.minZ)
                && finite(box.maxX, box.maxY, box.maxZ)
                && box.minX <= box.maxX && box.minY <= box.maxY && box.minZ <= box.maxZ;
    }

    public static boolean validBox(double minX, double minY, double minZ,
                                   double maxX, double maxY, double maxZ) {
        return finite(minX, minY, minZ) && finite(maxX, maxY, maxZ)
                && minX <= maxX && minY <= maxY && minZ <= maxZ;
    }

    /** Mirrors the velocity look-ahead envelope of the reference culling design. */
    public static AABB expandVelocity(AABB box, double velocityX, double velocityY, double velocityZ) {
        if (box == null) return null;
        if (!finite(velocityX, velocityY, velocityZ)) return box;
        double addX = clampVelocity(velocityX * VELOCITY_LOOKAHEAD_TICKS);
        double addY = clampVelocity(velocityY * VELOCITY_LOOKAHEAD_TICKS);
        double addZ = clampVelocity(velocityZ * VELOCITY_LOOKAHEAD_TICKS);
        return new AABB(
                box.minX + Math.min(addX, 0.0), box.minY + Math.min(addY, 0.0), box.minZ + Math.min(addZ, 0.0),
                box.maxX + Math.max(addX, 0.0), box.maxY + Math.max(addY, 0.0), box.maxZ + Math.max(addZ, 0.0));
    }

    private static double clampVelocity(double value) {
        return Math.max(-MAX_VELOCITY_EXPANSION, Math.min(MAX_VELOCITY_EXPANSION, value));
    }

    /** Quantizes a camera position to the small cell for which one occlusion result is valid. */
    public static AABB cameraCell(Vec3 position) {
        if (position == null || !finite(position.x, position.y, position.z)) return null;
        double minX = Math.floor(position.x / CAMERA_CELL_SIZE) * CAMERA_CELL_SIZE;
        double minY = Math.floor(position.y / CAMERA_CELL_SIZE) * CAMERA_CELL_SIZE;
        double minZ = Math.floor(position.z / CAMERA_CELL_SIZE) * CAMERA_CELL_SIZE;
        return new AABB(minX, minY, minZ,
                minX + CAMERA_CELL_SIZE, minY + CAMERA_CELL_SIZE, minZ + CAMERA_CELL_SIZE);
    }

    public static boolean boxExceedsLimit(AABB box, double limit) {
        if (box == null || !(limit > 0.0)) return true;
        return box.getXsize() > limit || box.getYsize() > limit || box.getZsize() > limit;
    }

    public static boolean beyondTraceDistance(AABB box, Vec3 camera, double maxDistance) {
        if (box == null || camera == null || !(maxDistance > 0.0)) return true;
        double cx = (box.minX + box.maxX) * 0.5;
        double cy = (box.minY + box.maxY) * 0.5;
        double cz = (box.minZ + box.maxZ) * 0.5;
        double dx = cx - camera.x;
        double dy = cy - camera.y;
        double dz = cz - camera.z;
        return dx * dx + dy * dy + dz * dz > maxDistance * maxDistance;
    }

    /**
     * Entities that must never be hidden by occlusion culling. Each flag is deliberately
     * independent so the service can wire engine state without inheriting another mod's API.
     */
    public static boolean immuneToOcclusion(boolean bypass,
                                            boolean localPlayer,
                                            boolean cameraEntity,
                                            boolean sharingPlayerVehicle,
                                            boolean glowing,
                                            boolean whitelisted,
                                            boolean forcedVisible,
                                            boolean displayWithoutCulling) {
        return bypass || localPlayer || cameraEntity || sharingPlayerVehicle || glowing
                || whitelisted || forcedVisible || displayWithoutCulling;
    }

    /**
     * Guards tick culling. Passengers, player-owned entities and entities whose cull state is
     * older than the current world content are always ticked.
     */
    public static boolean immuneToTickCulling(boolean bypass,
                                              boolean localPlayer,
                                              boolean cameraEntity,
                                              boolean sharingPlayerVehicle,
                                              boolean hasPassengers,
                                              boolean whitelisted,
                                              boolean forcedVisible,
                                              boolean glowing,
                                              boolean insideDisabledBox,
                                              boolean cullStateCurrent) {
        return bypass || localPlayer || cameraEntity || sharingPlayerVehicle || hasPassengers
                || whitelisted || forcedVisible || glowing || insideDisabledBox || !cullStateCurrent;
    }

    /** True when a raycast query may cull this box at the given camera position. */
    public static boolean eligibleForOcclusionQuery(AABB box, Vec3 camera, double maxDistance) {
        return validBox(box) && box.getSize() > 1.0e-6 && camera != null
                && !boxExceedsLimit(box, MAX_HITBOX_SIZE)
                && !beyondTraceDistance(box, camera, maxDistance);
    }

    private static boolean finite(double x, double y, double z) {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
    }
}
