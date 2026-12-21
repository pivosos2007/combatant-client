/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world.observation;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import combatant.client.util.world.observation.WorldCollisionQueries.ContactKind;
import combatant.client.util.world.observation.WorldCollisionQueries.SweepContact;

final class AabbSweep {
    private final AABB footprint;
    private final Vec3 movement;
    private double best = Double.POSITIVE_INFINITY;
    private Direction normal;
    private ContactKind kind;
    private boolean initialOverlap;
    private double entry, exit;
    private Direction entryNormal;

    AabbSweep(AABB footprint, Vec3 movement) {
        this.footprint = footprint;
        this.movement = movement;
    }

    void accept(VoxelShape shape, ContactKind kind) {
        if (initialOverlap || shape.isEmpty()) return;
        shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> acceptBox(x0, y0, z0, x1, y1, z1, kind));
    }

    void acceptBox(double x0, double y0, double z0, double x1, double y1, double z1, ContactKind kind) {
        if (initialOverlap) return;
        if (footprint.intersects(x0, y0, z0, x1, y1, z1)) {
            best = 0.0;
            normal = null;
            this.kind = kind;
            initialOverlap = true;
            return;
        }
        entry = Double.NEGATIVE_INFINITY;
        exit = Double.POSITIVE_INFINITY;
        entryNormal = null;
        if (!axis(footprint.minX, footprint.maxX, x0, x1, movement.x, Direction.WEST, Direction.EAST)
                || !axis(footprint.minY, footprint.maxY, y0, y1, movement.y, Direction.DOWN, Direction.UP)
                || !axis(footprint.minZ, footprint.maxZ, z0, z1, movement.z, Direction.NORTH, Direction.SOUTH)) return;
        // A zero-duration grazing intersection has no interior overlap.
        if (entry >= 0.0 && entry <= 1.0 && exit > entry && entry < best) {
            best = entry;
            normal = entryNormal;
            this.kind = kind;
        }
    }

    private boolean axis(double min, double max, double obstacleMin, double obstacleMax, double delta,
                         Direction negative, Direction positive) {
        if (delta == 0.0) return max > obstacleMin && min < obstacleMax;
        double near = (delta > 0.0 ? obstacleMin - max : obstacleMax - min) / delta;
        double far = (delta > 0.0 ? obstacleMax - min : obstacleMin - max) / delta;
        if (near > entry) {
            entry = near;
            entryNormal = delta > 0.0 ? negative : positive;
        }
        exit = Math.min(exit, far);
        return entry < exit && exit > 0.0 && entry <= 1.0 && entry <= best;
    }

    boolean initialOverlap() { return initialOverlap; }
    boolean reachedContact(double fraction) { return best <= fraction; }
    SweepContact contact() { return kind == null ? null : new SweepContact(best, normal, initialOverlap, kind); }
}

