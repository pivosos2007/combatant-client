/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.entity;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * Conservative front-half-plane visibility test for map content displayed in an item frame.
 * Unknown directions or non-finite coordinates stay visible. Geometry adapted from
 * MoreCulling's item-frame map face check (GPL-3.0-only).
 */
public final class MapFaceCulling {
    private MapFaceCulling() {
    }

    public static boolean shouldCull(Direction facing, double frameX, double frameY, double frameZ,
                                     Vec3 cameraPos) {
        if (facing == null || cameraPos == null) return false;
        double cx = cameraPos.x();
        double cy = cameraPos.y();
        double cz = cameraPos.z();
        if (!Double.isFinite(frameX) || !Double.isFinite(frameY) || !Double.isFinite(frameZ)
                || !Double.isFinite(cx) || !Double.isFinite(cy) || !Double.isFinite(cz)) {
            return false;
        }
        return switch (facing) {
            case DOWN -> cy > frameY;
            case UP -> cy < frameY;
            case NORTH -> cz > frameZ;
            case SOUTH -> cz < frameZ;
            case WEST -> cx > frameX;
            case EAST -> cx < frameX;
        };
    }
}
