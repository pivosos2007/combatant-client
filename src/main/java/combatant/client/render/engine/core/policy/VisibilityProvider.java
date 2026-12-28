/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.core.policy;

import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

public interface VisibilityProvider {
    VisibilityProvider ALWAYS_VISIBLE = new VisibilityProvider() {
        @Override
        public boolean isBoxVisible(AABB box) {
            return true;
        }

        @Override
        public boolean isBoxVisible(AABB box, VisibilityQuery query) {
            return true;
        }

        @Override
        public boolean isBoxVisible(double minX, double minY, double minZ,
                                    double maxX, double maxY, double maxZ,
                                    @Nullable VisibilityQuery query) {
            return true;
        }

        @Override
        public String debugName() {
            return "always_visible";
        }
    };

    boolean isBoxVisible(AABB box);

    default boolean isBoxVisible(AABB box, VisibilityQuery query) {
        return isBoxVisible(box);
    }

    /**
     * Primitive-bounds variant for per-item culling. Providers backed by a primitive-capable
     * runtime override this to avoid constructing an AABB and query; the default preserves the
     * existing AABB/query contract for other implementations.
     */
    default boolean isBoxVisible(double minX, double minY, double minZ,
                                 double maxX, double maxY, double maxZ,
                                 @Nullable VisibilityQuery query) {
        AABB box = new AABB(minX, minY, minZ, maxX, maxY, maxZ);
        return isBoxVisible(box, query != null ? query : VisibilityQuery.worldOverlay(box));
    }

    default String debugName() {
        return getClass().getSimpleName();
    }
}
