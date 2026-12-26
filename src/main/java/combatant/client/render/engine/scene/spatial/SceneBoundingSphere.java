/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.spatial;

import net.minecraft.world.phys.AABB;

/**
 * Immutable world-space sphere used by projected-size and LOD policies.
 *
 * @param x finite world-space center X in world units
 * @param y finite world-space center Y in world units
 * @param z finite world-space center Z in world units
 * @param radius finite nonnegative radius in world units
 */
public record SceneBoundingSphere(double x, double y, double z, double radius) {
    public SceneBoundingSphere {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !Double.isFinite(radius) || radius < 0.0) {
            throw new IllegalArgumentException("Invalid scene bounding sphere");
        }
    }

    /**
     * Computes a sphere from the box midpoint and half-diagonal.
     * For a finite, non-inverted box, the sphere encloses its corners, subject to
     * floating-point rounding. This method clamps negative extents to zero rather
     * than validating box ordering.
     *
     * @param bounds world-space box; null yields a zero-radius sphere at the origin
     * @return bounding sphere
     * @throws IllegalArgumentException if the computed center or radius is non-finite
     */
    public static SceneBoundingSphere from(AABB bounds) {
        if (bounds == null) return new SceneBoundingSphere(0.0, 0.0, 0.0, 0.0);
        double x = (bounds.minX + bounds.maxX) * 0.5;
        double y = (bounds.minY + bounds.maxY) * 0.5;
        double z = (bounds.minZ + bounds.maxZ) * 0.5;
        double hx = Math.max(0.0, bounds.maxX - bounds.minX) * 0.5;
        double hy = Math.max(0.0, bounds.maxY - bounds.minY) * 0.5;
        double hz = Math.max(0.0, bounds.maxZ - bounds.minZ) * 0.5;
        return new SceneBoundingSphere(x, y, z, Math.sqrt(hx * hx + hy * hy + hz * hz));
    }
}
