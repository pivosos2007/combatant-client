/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.collapse;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CollapsePhysicsTest {
    private static final CollapsePhysics.Collision SLAB = new CollapsePhysics.Collision() {
        public double clip(double x, double y, double z, double half, int axis, double delta) {
            return CollapsePhysics.clipBox(x, y, z, half, axis, delta, -100, 0, -100, 100, 0.5, 100);
        }
        public boolean intersects(double x, double y, double z, double half) {
            return y - half < 0.5 && y + half > 0;
        }
    };

    @Test
    void settlesOnActualSlabSurface() {
        var body = new CollapsePhysics.Body(0, 3, 0, 0.05, 0.2, 0, 0.2, 2);
        body.release(SLAB);
        for (int i = 0; i < 600; i++) body.step(SLAB, 0.35);
        assertTrue(body.sleeping);
        assertEquals(0.55, body.y, 1e-6);
        assertEquals(0, body.vy, 1e-6);
    }

    @Test
    void waveDirectionAndLifetimeAreBounded() {
        assertEquals(0, CollapsePhysics.waveRelease(0, 0, 2, 0.35, false), 1e-8);
        assertEquals(0.35, CollapsePhysics.waveRelease(0, 0, 2, 0.35, true), 1e-8);
        assertEquals(0.175, CollapsePhysics.waveRelease(1, 0, 2, 0.35, false), 1e-8);
        assertEquals(0, CollapsePhysics.shrink(6, 6), 1e-8);
        assertEquals(1, CollapsePhysics.shrink(4, 6), 1e-8);
    }

    @Test
    void sweptBoxClipsWallWithoutTunneling() {
        double delta = CollapsePhysics.clipBox(0, 0.25, 0.5, 0.05, 0, 5,
                1, 0, 0, 2, 1, 1);
        assertEquals(0.95, delta, 1e-8);
        assertEquals(5, CollapsePhysics.clipBox(0, 2, 0.5, 0.05, 0, 5,
                1, 0, 0, 2, 1, 1), 1e-8);
    }
}
