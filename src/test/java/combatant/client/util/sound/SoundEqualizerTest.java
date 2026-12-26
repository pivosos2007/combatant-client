/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.sound;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class SoundEqualizerTest {
    @Test
    void rejectsNaNInEveryParameterBeforeNativeUse() {
        for (int i = 0; i < 11; i++) {
            float[] values = {0, 200, 0, 500, 1, 0, 3000, 1, 0, 6000, 1};
            values[i] = Float.NaN;
            assertThrows(IllegalArgumentException.class, () -> new SoundEqualizer(
                    values[0], values[1], values[2], values[3], values[4], values[5],
                    values[6], values[7], values[8], values[9], values[10]));
        }
        assertThrows(IllegalArgumentException.class, () -> SoundEqualizer.FLAT.withWetMix(Float.NaN));
    }

    @Test
    void preservesClampingAndGainConversion() {
        SoundEqualizer equalizer = SoundEqualizer.FLAT
                .withLow(Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY)
                .withMid1(0, 100, 0)
                .withHigh(Float.POSITIVE_INFINITY, 20_000)
                .withWetMix(-1);
        assertEquals(-18.0f, equalizer.lowGainDb());
        assertEquals(800.0f, equalizer.lowCutoffHz());
        assertEquals(200.0f, equalizer.mid1CenterHz());
        assertEquals(0.01f, equalizer.mid1Width());
        assertEquals(18.0f, equalizer.highGainDb());
        assertEquals(16_000.0f, equalizer.highCutoffHz());
        assertEquals(0.0f, equalizer.wetMix());
        assertEquals(0.126f, equalizer.lowGainLinear());
        assertEquals(1.0f, equalizer.mid1GainLinear());
        assertEquals(7.943f, equalizer.highGainLinear());
    }
}
