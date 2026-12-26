/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.collapse;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class CollapseCollision implements CollapsePhysics.Collision {
    private static final double EPSILON = 1e-7;
    private final ClientLevel level;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final Map<Long, List<AABB>> cache = new HashMap<>();

    CollapseCollision(ClientLevel level) { this.level = level; }

    private List<AABB> boxes(int x, int y, int z) {
        pos.set(x, y, z);
        long key = pos.asLong();
        List<AABB> found = cache.get(key);
        if (found != null) return found;
        if (!level.isLoaded(pos)) return List.of();
        var state = level.getBlockState(pos);
        List<AABB> boxes = state.isAir() ? List.of() : state.getCollisionShape(level, pos).toAabbs();
        if (cache.size() < 8192) cache.put(key, boxes);
        return boxes;
    }

    @Override
    public double clip(double x, double y, double z, double half, int axis, double movement) {
        if (Math.abs(movement) < EPSILON) return 0;
        double dx = axis == 0 ? movement : 0, dy = axis == 1 ? movement : 0, dz = axis == 2 ? movement : 0;
        int loX = floor(x - half + Math.min(0, dx)), hiX = floor(x + half + Math.max(0, dx));
        int loY = floor(y - half + Math.min(0, dy)), hiY = floor(y + half + Math.max(0, dy));
        int loZ = floor(z - half + Math.min(0, dz)), hiZ = floor(z + half + Math.max(0, dz));
        double result = movement;
        for (int bx = loX; bx <= hiX; bx++) for (int by = loY; by <= hiY; by++) for (int bz = loZ; bz <= hiZ; bz++) {
            for (AABB box : boxes(bx, by, bz)) {
                result = CollapsePhysics.clipBox(x, y, z, half, axis, result,
                        bx + box.minX, by + box.minY, bz + box.minZ,
                        bx + box.maxX, by + box.maxY, bz + box.maxZ);
            }
        }
        return result;
    }

    @Override
    public boolean intersects(double x, double y, double z, double half) {
        for (int bx = floor(x-half); bx <= floor(x+half); bx++)
            for (int by = floor(y-half); by <= floor(y+half); by++)
                for (int bz = floor(z-half); bz <= floor(z+half); bz++) {
                    for (AABB box : boxes(bx, by, bz)) {
                        if (x+half > bx+box.minX+EPSILON && x-half < bx+box.maxX-EPSILON
                                && y+half > by+box.minY+EPSILON && y-half < by+box.maxY-EPSILON
                                && z+half > bz+box.minZ+EPSILON && z-half < bz+box.maxZ-EPSILON) return true;
                    }
                }
        return false;
    }
    private static int floor(double v) { return (int)Math.floor(v); }
}
