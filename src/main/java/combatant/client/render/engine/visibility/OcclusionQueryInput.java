/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.visibility;

import net.minecraft.world.phys.AABB;

/**
 * Immutable inputs of one background visibility query. Two inputs are interchangeable only
 * when the complete world snapshot, camera cell, target bounds and distance policy match.
 */
public record OcclusionQueryInput(OcclusionWorld world, AABB cameraCell, AABB box, double maxDistance) {
    public OcclusionQueryInput {
        if (world == null) throw new IllegalArgumentException("world snapshot is required");
        if (cameraCell == null) throw new IllegalArgumentException("camera cell is required");
        if (box == null) throw new IllegalArgumentException("target bounds are required");
    }
}
