/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.theme;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ThemeWaveTest {
    private static final ThemeWave.Mixer<Float> MIX = (a, b, t) -> a + (b - a) * t;

    @Test
    void originChangesBeforeFarCorner() {
        var wave = new ThemeWave<>(0f).retarget(1f, 1000, 0.1f, 0.2f, 16f / 9f);
        assertEquals(0f, wave.sample(1000, 0.1f, 0.2f, MIX), 0f);
        assertTrue(wave.sample(1300, 0.1f, 0.2f, MIX) > 0.99f);
        assertEquals(0f, wave.sample(1300, 1f, 1f, MIX), 0f);
        assertEquals(1f, wave.sample(2150, 1f, 1f, MIX), 0f);
    }

    @Test
    void overlappingSwitchPreservesEverySample() {
        var first = new ThemeWave<>(0f).retarget(1f, 0, 0.2f, 0.3f, 1.7f);
        var second = first.retarget(0.25f, 220, 0.9f, 0.8f, 1.7f);
        for (int x = 0; x <= 10; x++) {
            for (int y = 0; y <= 10; y++) {
                assertEquals(first.sample(220, x / 10f, y / 10f, MIX),
                        second.sample(220, x / 10f, y / 10f, MIX), 0f);
                assertEquals(0.25f, second.sample(1370, x / 10f, y / 10f, MIX), 0f);
            }
        }
    }

    @Test
    void pruningDoesNotChangeVisibleSamples() {
        var first = new ThemeWave<>(0f).retarget(1f, 0, 0f, 0f, 1f);
        var second = first.retarget(0.2f, 1000, 1f, 1f, 1f);
        var pruned = second.prune(1200);
        for (int x = 0; x <= 10; x++) {
            for (int y = 0; y <= 10; y++) {
                assertEquals(second.sample(1200, x / 10f, y / 10f, MIX),
                        pruned.sample(1200, x / 10f, y / 10f, MIX), 0f);
            }
        }
    }

    @Test
    void timedFallbackAndInvalidInputStayFinite() {
        var wave = new ThemeWave<>(0f).retarget(1f, 0, Float.NaN, Float.POSITIVE_INFINITY, -1f);
        assertEquals(0.5f, wave.sample(575, Float.NaN, Float.NaN, MIX), 0.00001f);
        assertTrue(Float.isFinite(wave.sample(575, 0.5f, 0.5f, MIX)));
    }

    @Test
    void continuousRetargetingSettlesWithoutStackGrowth() {
        var wave = new ThemeWave<>(0f);
        for (int i = 0; i < 10_000; i++) {
            wave = wave.retarget((float) (i & 1), i * 10L, 0.5f, 0.5f, 2f);
            assertTrue(Float.isFinite(wave.sample(i * 10L, 0.2f, 0.3f, MIX)));
        }
        assertEquals(1f, wave.sample(101_150, 0.2f, 0.3f, MIX), 0f);
    }

    @Test
    void impulseCrestMatchesPaletteMidpoint() {
        float aspect = 1.6f;
        var wave = new ThemeWave<>(0f).retarget(1f, 1000, .2f, .3f, aspect);
        assertTrue(wave.impulses(1000).isEmpty());
        var impulse = wave.impulses(1500).getFirst();
        assertEquals(.2f, impulse.x(), 0f);
        assertEquals(.3f, impulse.y(), 0f);
        assertEquals(aspect, impulse.aspect(), 0f);
        float x = impulse.x() + (impulse.radius() - .08f) / aspect;
        assertEquals(.5f, wave.sample(1500, x, impulse.y(), MIX), .00001f);
        assertTrue(wave.impulses(2150).isEmpty());
    }

    @Test
    void impulsesOverlapAndRetireIndependently() {
        var first = new ThemeWave<>(0f).retarget(1f, 0, .1f, .2f, 1f);
        var second = first.retarget(.5f, 200, .8f, .9f, 1f);
        var overlapping = second.impulses(500);
        assertTrue(overlapping.size() == 2);
        assertEquals(.8f, overlapping.getFirst().x(), 0f);
        assertEquals(first.impulses(500).getFirst().radius(), overlapping.get(1).radius(), 0f);
        assertTrue(second.prune(1150).impulses(1150).size() == 1);
        assertTrue(second.impulses(1350).isEmpty());
        var many = second;
        for (int i = 0; i < 10; i++) many = many.retarget((float)i, 300 + i * 10, .5f, .5f, 1f);
        assertTrue(many.impulses(500).size() == ThemeWave.MAX_IMPULSES);
    }
}
