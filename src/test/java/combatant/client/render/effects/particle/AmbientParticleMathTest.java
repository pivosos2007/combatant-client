/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.particle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class AmbientParticleMathTest {
    @Test
    void spriteFadeIsSymmetricAndBounded() {
        assertEquals(0f, AmbientParticleMath.spriteAlpha(-1), 0f);
        assertEquals(1f, AmbientParticleMath.spriteAlpha(1), 0f);
        assertEquals(0f, AmbientParticleMath.spriteAlpha(2), 0f);
        for (int i = 0; i <= 1000; i++) {
            double t = i / 1000.0;
            assertEquals(AmbientParticleMath.spriteAlpha(t), AmbientParticleMath.spriteAlpha(2 - t), 1e-6f);
        }
    }

    @Test
    void dashFadeAndProfileRemainFiniteAtBoundaries() {
        for (double life : new double[]{0.35, 0.8, 1.5, 3}) {
            assertEquals(0f, AmbientParticleMath.dashAlpha(0, life), 0f);
            assertEquals(0f, AmbientParticleMath.dashAlpha(life, life), 0f);
            for (int i = 0; i <= 1000; i++) {
                float alpha = AmbientParticleMath.dashAlpha(i * life / 1000, life);
                assertTrue(Float.isFinite(alpha) && alpha >= 0 && alpha <= 1);
            }
        }
        for (float belly : new float[]{0.16f, 0.26f, 0.36f}) {
            for (int i = 0; i <= 1000; i++) {
                float width = AmbientParticleMath.dashWidth(i / 1000f, belly);
                assertTrue(Float.isFinite(width) && width >= 0 && width <= 1);
            }
            assertEquals(0f, AmbientParticleMath.dashWidth(0, belly), 0f);
            assertEquals(0.16f, AmbientParticleMath.dashWidth(1, belly), 1e-6f);
        }
        assertEquals(1f, AmbientParticleMath.headGlow(0), 0f);
        assertEquals(0f, AmbientParticleMath.headGlow(0.55f), 0f);
    }
}
