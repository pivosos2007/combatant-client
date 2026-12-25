/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SignTextCullingTest {
    @Test
    void wallSignSideIsHiddenOnlyFromBehindItsFacingPlane() {
        Vec3 center = new Vec3(4.0, 64.0, 7.0);
        assertTrue(SignTextCulling.wallTextVisible(Direction.NORTH, center, new Vec3(4.0, 64.0, 6.0)));
        assertFalse(SignTextCulling.wallTextVisible(Direction.NORTH, center, new Vec3(4.0, 64.0, 8.0)));
        assertTrue(SignTextCulling.wallTextVisible(Direction.SOUTH, center, new Vec3(4.0, 64.0, 8.0)));
        assertFalse(SignTextCulling.wallTextVisible(Direction.SOUTH, center, new Vec3(4.0, 64.0, 6.0)));
        assertTrue(SignTextCulling.wallTextVisible(Direction.WEST, center, new Vec3(3.0, 64.0, 7.0)));
        assertFalse(SignTextCulling.wallTextVisible(Direction.WEST, center, new Vec3(5.0, 64.0, 7.0)));
        assertTrue(SignTextCulling.wallTextVisible(Direction.EAST, center, new Vec3(5.0, 64.0, 7.0)));
        assertFalse(SignTextCulling.wallTextVisible(Direction.EAST, center, new Vec3(3.0, 64.0, 7.0)));
        assertTrue(SignTextCulling.wallTextVisible(Direction.UP, center, new Vec3(4.0, 100.0, 7.0)));
        assertTrue(SignTextCulling.wallTextVisible(Direction.DOWN, center, new Vec3(4.0, 0.0, 7.0)));
    }

    @Test
    void standingSignFrontAndBackAreOppositeHalfPlanes() {
        Vec3 center = new Vec3(8.5, 65.0, 8.5);
        Vec3 south = new Vec3(8.5, 65.0, 9.5);
        Vec3 north = new Vec3(8.5, 65.0, 7.5);
        assertTrue(SignTextCulling.standingTextVisible(0, center, south, true));
        assertFalse(SignTextCulling.standingTextVisible(0, center, south, false));
        assertFalse(SignTextCulling.standingTextVisible(0, center, north, true));
        assertTrue(SignTextCulling.standingTextVisible(0, center, north, false));
        assertTrue(SignTextCulling.standingTextVisible(8, center, north, true));
        assertFalse(SignTextCulling.standingTextVisible(8, center, north, false));
        assertFalse(SignTextCulling.standingTextVisible(8, center, south, true));
        assertTrue(SignTextCulling.standingTextVisible(8, center, south, false));
        assertTrue(SignTextCulling.standingTextVisible(4, center, new Vec3(7.5, 65.0, 8.5), true));
        assertFalse(SignTextCulling.standingTextVisible(4, center, new Vec3(9.5, 65.0, 8.5), true));
    }

    @Test
    void rotationRotatesTheVisibilityBoundary() {
        Vec3 center = Vec3.ZERO;
        Vec3 east = new Vec3(1.0, 0.0, 0.0);
        assertFalse(SignTextCulling.isBehindLine(0.0, center, east));
        assertTrue(SignTextCulling.isBehindLine(Math.PI, center, east));
        assertTrue(SignTextCulling.standingTextVisible(0, center, east, true));
        assertFalse(SignTextCulling.standingTextVisible(8, center, east, true));
    }

    @Test
    void invalidOrNonFiniteGeometryFailsOpen() {
        assertFalse(SignTextCulling.isBehindLine(Double.NaN, Vec3.ZERO, new Vec3(1.0, 0.0, 0.0)));
        assertTrue(SignTextCulling.wallTextVisible(null, Vec3.ZERO, Vec3.ZERO));
        assertTrue(SignTextCulling.wallTextVisible(Direction.NORTH, null, Vec3.ZERO));
        assertTrue(SignTextCulling.standingTextVisible(0, Vec3.ZERO, null, true));
        assertFalse(SignTextCulling.shouldCull(null, null, true, Vec3.ZERO));
    }
}
