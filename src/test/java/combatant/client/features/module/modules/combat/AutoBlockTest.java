/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AutoBlockTest {
    private static final AABB PLAYER = new AABB(-0.3, 0, -0.3, 0.3, 1.8, 0.3);
    private static final Vec3 LOOK = new Vec3(0, -0.8, 0.6);
    private static final Vec3 FRONT = new Vec3(0, 1.5, 5);

    @Test
    void clipsToFirstImpactRatherThanCheckingForWallsBehindThePlayer() {
        Vec3 hit = AutoBlock.threatHit(PLAYER, LOOK, FRONT, new Vec3(0, 0, -8));
        assertEquals(0.3, hit.z, 1.0e-6);
        assertNull(AutoBlock.threatHit(PLAYER, LOOK, FRONT, new Vec3(0, 0, -4)));
    }

    @Test
    void ignoresUnblockableAndNonIntersectingPaths() {
        assertNull(AutoBlock.threatHit(PLAYER, LOOK, new Vec3(0, 1, -3), new Vec3(0, 0, 6)));
        assertNull(AutoBlock.threatHit(PLAYER, LOOK, FRONT, new Vec3(0, 0, 8)));
        assertNull(AutoBlock.threatHit(PLAYER, LOOK, FRONT, new Vec3(2, 0, -8)));
        assertNull(AutoBlock.threatHit(PLAYER, LOOK, FRONT, Vec3.ZERO));
    }
}
