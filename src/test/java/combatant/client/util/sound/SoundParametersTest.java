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

final class SoundParametersTest {
    @Test
    void combinedGainPreservesOrdinaryMultiplication() {
        assertEquals(0.125f, SoundParameters.effectiveGain(0.5f, 0.25f));
        assertEquals(6.0f, SoundParameters.effectiveGain(2.0f, 3.0f));
    }

    @Test
    void combinedGainSaturatesOnlyOnOverflow() {
        assertEquals(Float.MAX_VALUE, SoundParameters.effectiveGain(Float.MAX_VALUE, 2.0f));
        assertEquals(Float.MAX_VALUE, SoundParameters.effectiveGain(Float.MAX_VALUE, 1.0f));
        assertEquals(Float.MAX_VALUE * 0.5f, SoundParameters.effectiveGain(Float.MAX_VALUE, 0.5f));
    }

    @Test
    void muteRemainsZeroAtEitherGainExtreme() {
        assertEquals(0.0f, SoundParameters.effectiveGain(0.0f, Float.MAX_VALUE));
        assertEquals(0.0f, SoundParameters.effectiveGain(Float.MAX_VALUE, 0.0f));
    }

    @Test
    void invalidControlInputsCannotReachTheFiniteGainProduct() {
        assertThrows(IllegalArgumentException.class, () -> SoundParameters.finite(Double.NaN, "gain"));
        assertThrows(IllegalArgumentException.class, () -> SoundParameters.finite(Double.POSITIVE_INFINITY, "gain"));
        assertThrows(IllegalArgumentException.class, () -> SoundParameters.finite(Double.MAX_VALUE, "gain"));
    }
}
