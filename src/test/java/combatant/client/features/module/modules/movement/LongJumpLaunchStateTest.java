/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class LongJumpLaunchStateTest {
    @Test
    void pendingLaunchOverridesTheVanillaJumpAndKeepsTheHorizontalImpulse() {
        LongJumpLaunchState launch = new LongJumpLaunchState();
        Vec3 horizontal = new Vec3(0.56, 0.0, 0.0);
        launch.begin(1.0, horizontal);

        assertTrue(launch.pending());
        assertEquals(1.0, launch.overrideJumpMotion(0.42), 1.0E-9);
        assertEquals(horizontal, launch.horizontal());
        assertTrue(launch.consume());
        assertFalse(launch.pending());
        assertFalse(launch.consume(), "a launch must be consumed only once");
        assertEquals(0.42, launch.overrideJumpMotion(0.42), 1.0E-9);
    }

    @Test
    void completedLaunchStopsModifyingJumpAndMove() {
        LongJumpLaunchState launch = new LongJumpLaunchState();
        launch.begin(0.9, new Vec3(0.1, 0.0, 0.1));
        assertTrue(launch.consume());
        assertNull(launch.horizontal());
        assertEquals(0.37, launch.overrideJumpMotion(0.37), 1.0E-9);
    }

    @Test
    void nonFiniteLaunchDataIsIgnored() {
        LongJumpLaunchState launch = new LongJumpLaunchState();
        launch.begin(Double.NaN, new Vec3(Double.NaN, 0.0, 0.0));
        assertTrue(launch.pending());
        assertNull(launch.horizontal());
        assertEquals(0.42, launch.overrideJumpMotion(0.42), 1.0E-9);

        launch.reset();
        launch.begin(1.0, new Vec3(0.2, 0.0, 0.0));
        launch.reset();
        assertFalse(launch.pending());
        assertNull(launch.horizontal());
        assertEquals(0.42, launch.overrideJumpMotion(0.42), 1.0E-9);
    }
}