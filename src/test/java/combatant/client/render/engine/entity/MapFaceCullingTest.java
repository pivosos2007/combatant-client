/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.entity;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class MapFaceCullingTest {
    private static final double X = 4.5;
    private static final double Y = 64.5;
    private static final double Z = 7.5;

    @Test
    void frontHalfPlaneIsVisibleForAllOrientations() {
        assertFalse(MapFaceCulling.shouldCull(Direction.NORTH, X, Y, Z, new Vec3(X, Y, Z - 1)));
        assertFalse(MapFaceCulling.shouldCull(Direction.SOUTH, X, Y, Z, new Vec3(X, Y, Z + 1)));
        assertFalse(MapFaceCulling.shouldCull(Direction.WEST, X, Y, Z, new Vec3(X - 1, Y, Z)));
        assertFalse(MapFaceCulling.shouldCull(Direction.EAST, X, Y, Z, new Vec3(X + 1, Y, Z)));
        assertFalse(MapFaceCulling.shouldCull(Direction.DOWN, X, Y, Z, new Vec3(X, Y - 1, Z)));
        assertFalse(MapFaceCulling.shouldCull(Direction.UP, X, Y, Z, new Vec3(X, Y + 1, Z)));
    }

    @Test
    void strictlyBackHalfPlaneIsCulledForAllOrientations() {
        assertTrue(MapFaceCulling.shouldCull(Direction.NORTH, X, Y, Z, new Vec3(X, Y, Z + 1)));
        assertTrue(MapFaceCulling.shouldCull(Direction.SOUTH, X, Y, Z, new Vec3(X, Y, Z - 1)));
        assertTrue(MapFaceCulling.shouldCull(Direction.WEST, X, Y, Z, new Vec3(X + 1, Y, Z)));
        assertTrue(MapFaceCulling.shouldCull(Direction.EAST, X, Y, Z, new Vec3(X - 1, Y, Z)));
        assertTrue(MapFaceCulling.shouldCull(Direction.DOWN, X, Y, Z, new Vec3(X, Y + 1, Z)));
        assertTrue(MapFaceCulling.shouldCull(Direction.UP, X, Y, Z, new Vec3(X, Y - 1, Z)));
    }

    @Test
    void onlyTheFacingAxisDecidesVisibility() {
        Vec3 sidewaysFront = new Vec3(X + 20, Y - 20, Z - 0.001);
        Vec3 sidewaysBack = new Vec3(X - 20, Y + 20, Z + 0.001);
        assertFalse(MapFaceCulling.shouldCull(Direction.NORTH, X, Y, Z, sidewaysFront));
        assertTrue(MapFaceCulling.shouldCull(Direction.NORTH, X, Y, Z, sidewaysBack));
        assertFalse(MapFaceCulling.shouldCull(Direction.EAST, X, Y, Z, new Vec3(X + 0.001, Y + 20, Z + 20)));
        assertTrue(MapFaceCulling.shouldCull(Direction.EAST, X, Y, Z, new Vec3(X - 0.001, Y + 20, Z + 20)));
    }

    @Test
    void exactPlaneAndMissingGeometryStayVisible() {
        assertFalse(MapFaceCulling.shouldCull(Direction.NORTH, X, Y, Z, new Vec3(X, Y, Z)));
        assertFalse(MapFaceCulling.shouldCull(Direction.UP, X, Y, Z, new Vec3(X, Y, Z)));
        assertFalse(MapFaceCulling.shouldCull(null, X, Y, Z, new Vec3(X, Y, Z + 1)));
        assertFalse(MapFaceCulling.shouldCull(Direction.NORTH, X, Y, Z, null));
        assertFalse(MapFaceCulling.shouldCull(Direction.NORTH, X, Y, Double.NaN, new Vec3(X, Y, Z + 1)));
        assertFalse(MapFaceCulling.shouldCull(Direction.NORTH, X, Y, Z, new Vec3(X, Y, Double.POSITIVE_INFINITY)));
    }
}
