/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.shockwave;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RippleAnimationTest {
    @Test
    void radiusHasStableEndpointsAndFiniteOvershoot() {
        for (RippleAnimation.Easing easing : RippleAnimation.Easing.values()) {
            assertEquals(0.0f, RippleAnimation.radius(0.0f, easing));
            assertEquals(1.0f, RippleAnimation.radius(1.0f, easing));
            for (int i = 0; i <= 1000; i++) {
                float radius = RippleAnimation.radius(i / 1000.0f, easing);
                assertTrue(Float.isFinite(radius) && radius >= 0.0f && radius < 1.5f);
            }
        }
        assertTrue(RippleAnimation.radius(0.15f, RippleAnimation.Easing.ELASTIC) > 1.0f);
        assertTrue(RippleAnimation.radius(0.6f, RippleAnimation.Easing.BACK_OUT) > 1.0f);
        assertEquals(0.5f, RippleAnimation.radius(0.5f, RippleAnimation.Easing.LINEAR));
    }

    @Test
    void envelopeFadesInAndOutWithNoDiscontinuityAtPlateau() {
        assertEquals(0.0f, RippleAnimation.envelope(0.0f));
        assertEquals(1.0f, RippleAnimation.envelope(0.18f), 1e-6f);
        assertEquals(1.0f, RippleAnimation.envelope(0.5f), 1e-6f);
        assertEquals(1.0f, RippleAnimation.envelope(0.7f), 1e-6f);
        assertEquals(0.5f, RippleAnimation.envelope(0.85f), 1e-6f);
        assertEquals(0.0f, RippleAnimation.envelope(1.0f));
        for (int i = 0; i <= 1000; i++) {
            float value = RippleAnimation.envelope(i / 1000.0f);
            assertTrue(value >= 0.0f && value <= 1.0f);
        }
    }
}
