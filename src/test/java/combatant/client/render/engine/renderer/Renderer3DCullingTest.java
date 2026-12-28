/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class Renderer3DCullingTest {
    @Test
    void inFrontOfLookMatchesNormalizedDotAndDistanceGuard() {
        Vec3 look = new Vec3(0.0, 0.0, -1.0);
        assertTrue(Renderer3D.Culling.inFrontOfLook(0.0, 0.0, -10.0, look, 0.05));
        assertFalse(Renderer3D.Culling.inFrontOfLook(0.0, 0.0, 10.0, look, 0.05));
        assertTrue(Renderer3D.Culling.inFrontOfLook(0.0, 0.0, 0.0, look, 0.99));

        Vec3 unnormalized = new Vec3(0.0, 0.0, -5.0);
        assertTrue(Renderer3D.Culling.inFrontOfLook(1.0, 0.0, -1.0, unnormalized, 0.7));
        assertFalse(Renderer3D.Culling.inFrontOfLook(1.0, 0.0, -1.0, unnormalized, 4.0));
        assertFalse(Renderer3D.Culling.inFrontOfLook(-1.0, 0.0, 1.0, look, 0.5));
    }
}
