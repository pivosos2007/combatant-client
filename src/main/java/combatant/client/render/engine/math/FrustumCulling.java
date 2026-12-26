/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.math;

import combatant.client.mixininterface.IFrustumIntersectionAccess;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import org.joml.FrustumIntersection;

/**
 * Primitive-bounds frustum test matching {@link Frustum#isVisible(AABB)} including camera
 * subtraction and float narrowing. Falls back to vanilla AABB allocation when the accessor
 * mixin is unavailable (for example in isolated tests).
 */
public final class FrustumCulling {
    private FrustumCulling() {
    }

    public static boolean isVisible(Frustum frustum,
                                    double minX, double minY, double minZ,
                                    double maxX, double maxY, double maxZ) {
        if (frustum == null) return true;
        if (frustum instanceof IFrustumIntersectionAccess access) {
            FrustumIntersection intersection = access.combatant$frustumIntersection();
            if (intersection != null) {
                return isVisible(intersection, frustum.getCamX(), frustum.getCamY(), frustum.getCamZ(),
                        minX, minY, minZ, maxX, maxY, maxZ);
            }
        }
        return frustum.isVisible(new AABB(minX, minY, minZ, maxX, maxY, maxZ));
    }

    static boolean isVisible(FrustumIntersection intersection,
                             double camX, double camY, double camZ,
                             double minX, double minY, double minZ,
                             double maxX, double maxY, double maxZ) {
        int result = intersection.intersectAab(
                (float) (minX - camX), (float) (minY - camY), (float) (minZ - camZ),
                (float) (maxX - camX), (float) (maxY - camY), (float) (maxZ - camZ));
        return result == FrustumIntersection.INSIDE || result == FrustumIntersection.INTERSECT;
    }
}
