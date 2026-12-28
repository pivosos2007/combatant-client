/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class JumpCirclesTransitionTest {
    @Test
    void risingMatchesLegacyMotionOrHeightThreshold() {
        assertFalse(JumpCircles.Transition.rising(-0.2, 1.0, 1.0));
        assertFalse(JumpCircles.Transition.rising(0.0, 1.0, 1.0));
        assertTrue(JumpCircles.Transition.rising(0.001, 1.0, 1.0));
        assertFalse(JumpCircles.Transition.rising(0.0, 1.01, 1.0));
        assertTrue(JumpCircles.Transition.rising(0.0, 1.05, 1.0));
        assertTrue(JumpCircles.Transition.rising(0.0, 1.0, 0.97));
        assertTrue(JumpCircles.Transition.rising(-1.0, 1.05, 1.0));
    }

    @Test
    void heightThresholdIsStrictlyGreaterThanTwoHundredths() {
        assertFalse(JumpCircles.Transition.rising(0.0, 0.02, 0.0));
        assertTrue(JumpCircles.Transition.rising(0.0, Math.nextUp(0.02), 0.0));
    }
}
