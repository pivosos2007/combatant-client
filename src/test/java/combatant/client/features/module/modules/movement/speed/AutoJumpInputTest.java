/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement.speed;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AutoJumpInputTest {
    @Test
    void groundedRequestSetsTheInputFlagBeforeTheJumpIsApplied() {
        AutoJumpInput jump = new AutoJumpInput();
        jump.request(0.4f, new Vec3(0.28, 0.0, 0.0));

        assertFalse(jump.onPlayerJump(), "jump power must not be overridden before the input flag is sent");
        assertTrue(jump.requestInput(true, true));
        assertTrue(jump.onPlayerJump());
        assertFalse(jump.onPlayerJump(), "a single request may override jump power only once");
        assertTrue(jump.hasMotionOverride());
        assertEquals(0.4f, jump.motion());
        assertTrue(jump.needsHorizontalCorrection());
        assertEquals(new Vec3(0.28, 0.0, 0.0), jump.horizontal());
        jump.markHorizontalCorrected();
        assertFalse(jump.needsHorizontalCorrection(), "horizontal compensation must not repeat within one tick");
    }

    @Test
    void deniedOrAirborneInputDropsTheRequestInsteadOfLeakingIt() {
        AutoJumpInput jump = new AutoJumpInput();
        jump.request(Float.NaN, new Vec3(0.1, 0.0, 0.0));
        assertFalse(jump.requestInput(false, true));
        assertFalse(jump.onPlayerJump());

        jump.request(Float.NaN, new Vec3(0.1, 0.0, 0.0));
        assertFalse(jump.requestInput(true, false));
        assertFalse(jump.onPlayerJump());

        assertFalse(jump.requestInput(true, true), "a stale request cannot activate a later tick");
        assertFalse(jump.hasMotionOverride(), "NaN keeps vanilla jump power");
    }

    @Test
    void tickResetDiscardsPendingMotionAndHorizontalCompensation() {
        AutoJumpInput jump = new AutoJumpInput();
        jump.request(0.37f, new Vec3(1.0, 0.0, 0.0));
        assertTrue(jump.requestInput(true, true));
        assertTrue(jump.onPlayerJump());
        jump.reset();

        assertFalse(jump.onPlayerJump());
        assertFalse(jump.hasMotionOverride());
        assertNull(jump.horizontal());
        assertFalse(jump.needsHorizontalCorrection());
    }

    @Test
    void nonFiniteHorizontalIsIgnored() {
        AutoJumpInput jump = new AutoJumpInput();
        jump.request(0.4f, new Vec3(Double.NaN, 0.0, 0.0));
        assertTrue(jump.requestInput(true, true));
        assertTrue(jump.onPlayerJump());
        assertFalse(jump.needsHorizontalCorrection());
    }
}