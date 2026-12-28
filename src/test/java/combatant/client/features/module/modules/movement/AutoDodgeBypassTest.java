/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.events.impl.MovementInputEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoDodgeBypassTest {

    private static final Input IDLE = new Input(false, false, false, false, false, false, false);
    private static final Input SNEAKING = new Input(false, false, false, false, false, true, false);
    private static final Input SNEAK_SPRINT = new Input(true, false, false, false, false, true, true);

    @Test
    void dodgeInputNeverLeavesSprintOnWhileSneaking() {
        MovementInputEvent sneakSprint = new MovementInputEvent(SNEAK_SPRINT);
        AutoDodge.applyDodgeInput(sneakSprint, true, false, false, false);
        assertTrue(sneakSprint.isForward());
        assertTrue(sneakSprint.isSneak());
        assertFalse(sneakSprint.isSprint(),
                "dodging while sneaking must not send a sprint+sneak input");

        MovementInputEvent sneakOnly = new MovementInputEvent(SNEAKING);
        AutoDodge.applyDodgeInput(sneakOnly, true, false, false, false);
        assertTrue(sneakOnly.isSneak());
        assertFalse(sneakOnly.isSprint());

        MovementInputEvent forward = new MovementInputEvent(IDLE);
        AutoDodge.applyDodgeInput(forward, true, false, false, false);
        assertTrue(forward.isForward());
        assertTrue(forward.isSprint());
        assertFalse(forward.isSneak());

        MovementInputEvent sideways = new MovementInputEvent(IDLE);
        AutoDodge.applyDodgeInput(sideways, false, false, true, false);
        assertTrue(sideways.isLeft());
        assertFalse(sideways.isSprint());
    }

    @Test
    void cameraDodgeYawIsGcdAlignedAndAvoidsZeroPitchSnap() {
        double gcd = 0.15;
        float[] large = AutoDodge.normalizeDodgeRotation(0.0f, 0.0f, 45.0f, 0.0f, gcd);
        float deltaYaw = Mth.wrapDegrees(large[0]);
        assertEquals(0.0, Math.IEEEremainder(deltaYaw, 0.15), 2.0e-3);
        assertTrue(Math.abs(Math.IEEEremainder(deltaYaw, 0.5f)) > 0.01f,
                "yaw delta must not be an exact 0.5 degree multiple");
        assertEquals(0.15f, large[1], 1.0e-4f,
                "large yaw snap must include a GCD pitch nudge");

        float[] wrapped = AutoDodge.normalizeDodgeRotation(179.0f, 0.0f, -179.0f, 0.0f, gcd);
        assertEquals(0.0, Math.IEEEremainder(wrapped[0] - 179.0f, 0.15), 2.0e-3);
        float error = Mth.wrapDegrees(wrapped[0] - (-179.0f));
        assertTrue(Math.abs(error) < 0.2f, "aligned yaw must stay within one GCD step of target");

        float[] small = AutoDodge.normalizeDodgeRotation(0.0f, 0.0f, 0.2f, 0.0f, gcd);
        assertEquals(0.15f, small[0], 1.0e-4f);
        assertEquals(0.0f, small[1], 1.0e-4f);

        float[] pitchClamp = AutoDodge.normalizeDodgeRotation(
                10.0f, 89.95f, 10.0f, 95.0f, 0.15);
        assertTrue(pitchClamp[1] <= 90.0f && pitchClamp[1] >= -90.0f);

        float[] nonFinite = AutoDodge.normalizeDodgeRotation(
                Float.NaN, Float.NaN, Float.NaN, Float.NaN, gcd);
        assertTrue(Float.isFinite(nonFinite[0]));
        assertTrue(Float.isFinite(nonFinite[1]));
    }
}
