/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

import combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendMode;
import combatant.client.render.engine.ui.effect.UiCompositeSpec.AlphaEncoding;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiCompositeSpecTest {
    @Test
    void admitsAllStandardModesButNotOpticalResponses() {
        int modes = 0;
        for (var mode : UiBackdropBlendMode.values()) {
            if (mode.isStandardColorBlend()) {
                var op = new UiCompositeSpec.Blend(mode, .75f);
                assertEquals(mode.shaderId(), op.shaderId());
                assertEquals(.75f, op.strength());
                modes++;
            } else {
                assertThrows(IllegalArgumentException.class, () -> new UiCompositeSpec.Blend(mode, 1f));
            }
        }
        assertEquals(16, modes);
    }

    @Test
    void sourceOverAtZeroBlendStrengthIsNotAnIdentity() {
        var blend = new UiCompositeSpec(new UiCompositeSpec.Blend(UiBackdropBlendMode.DIFFERENCE, 0f), 1f);
        assertFalse(blend.identity());
        assertTrue(new UiCompositeSpec(blend.operation(), 0f).identity());
        assertTrue(new UiCompositeSpec(new UiCompositeSpec.DestinationInvert(0f), 1f).identity());
        assertFalse(new UiCompositeSpec(new UiCompositeSpec.DestinationInvert(.5f), 1f).identity());
        assertNotEquals(blend.operation().shaderId(), new UiCompositeSpec.DestinationInvert(1f).shaderId());
    }

    @Test
    void alphaEncodingIsIndependentForBothInputs() {
        var values = AlphaEncoding.values();
        for (int s = 0; s < values.length; s++) {
            for (int d = 0; d < values.length; d++) {
                int word = AlphaEncoding.pack(values[s], values[d]);
                assertEquals(s, word & 3);
                assertEquals(d, (word >> 2) & 3);
            }
        }
    }

    @Test
    void finiteAnimationValuesClampButNonfiniteValuesFail() {
        assertEquals(1f, new UiCompositeSpec.DestinationInvert(2f).strength());
        assertEquals(0f, new UiCompositeSpec.DestinationInvert(-1f).strength());
        assertThrows(IllegalArgumentException.class, () -> new UiCompositeSpec.DestinationInvert(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> new UiCompositeSpec(
                new UiCompositeSpec.DestinationInvert(1f), Float.POSITIVE_INFINITY));
    }
}
