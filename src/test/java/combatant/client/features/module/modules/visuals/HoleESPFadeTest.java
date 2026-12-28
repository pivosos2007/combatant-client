/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class HoleESPFadeTest {
    @Test
    void distanceFactorMatchesLegacyEaseOutExpoCurve() {
        double maxSqr = 100.0;
        assertEquals(1.0f, HoleESP.Fade.factor(5.0, -3.0, 5.0, -3.0, maxSqr), 0.0f);
        assertEquals(0.0f, HoleESP.Fade.factor(15.0, -3.0, 5.0, -3.0, maxSqr), 0.0f);
        assertEquals(0.0f, HoleESP.Fade.factor(50.0, 50.0, 5.0, -3.0, maxSqr), 0.0f);

        float ratio = (float) (25.0 / maxSqr);
        float legacy = Math.clamp(1.0f - (float) (1.0 - Math.pow(2.0, -10.0f * ratio)), 0.0f, 1.0f);
        assertEquals(legacy, HoleESP.Fade.factor(8.0, 1.0, 5.0, -3.0, maxSqr), 0.0f);
        assertEquals((float) Math.pow(2.0, -2.5), HoleESP.Fade.factor(8.0, 1.0, 5.0, -3.0, maxSqr), 1.0e-7f);

        assertEquals(1.0f, HoleESP.Fade.easeOutExpo(1.0f), 0.0f);
        assertEquals(1.0f, HoleESP.Fade.easeOutExpo(2.0f), 0.0f);
        assertEquals(0.0f, HoleESP.Fade.easeOutExpo(0.0f), 0.0f);
    }

    @Test
    void alphaApplicationPreservesRgbAndClampsLikeLegacy() {
        int argb = 0x80123456;
        assertEquals(0x1E123456, HoleESP.Fade.applyAlpha(argb, 60, 0x80, 0.5f));
        assertEquals(0x00123456, HoleESP.Fade.applyAlpha(argb, 0, 0x80, 1.0f));
        assertEquals(0x80123456, HoleESP.Fade.applyAlpha(argb, 255, 0x80, 1.0f));
        assertEquals(0xFF123456, HoleESP.Fade.applyAlpha(0xFF123456, 255, 0xFF, 2.0f));
        assertEquals(0x7F123456, HoleESP.Fade.applyAlpha(0xFF123456, 255, 0xFF, 0.5f));
        assertEquals(0x00123456, HoleESP.Fade.applyAlpha(0xFF123456, 255, 0xFF, -1.0f));
    }
}
