/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.light;

import net.minecraft.core.BlockPos;

/**
 * Per-thread reusable block position for particle light lookups. Callers must consume the
 * returned cursor synchronously before another lookup on the same thread; coordinates are
 * floored exactly like {@link BlockPos#containing(double, double, double)}.
 */
public final class ParticleLightQueryPosition {
    private static final ThreadLocal<BlockPos.MutableBlockPos> POSITION =
            ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

    private ParticleLightQueryPosition() {
    }

    public static BlockPos.MutableBlockPos at(double x, double y, double z) {
        return POSITION.get().set(x, y, z);
    }
}
