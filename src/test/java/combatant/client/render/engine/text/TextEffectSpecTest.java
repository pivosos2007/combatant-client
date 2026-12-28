/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.text;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TextEffectSpecTest {
    @Test
    void blankAndDisabledNamesShareTheNoneConstant() {
        assertSame(TextEffectSpec.NONE, TextEffectSpec.of(null, 4.0f));
        assertSame(TextEffectSpec.NONE, TextEffectSpec.of("", 4.0f));
        assertSame(TextEffectSpec.NONE, TextEffectSpec.of("   ", 4.0f));
        assertSame(TextEffectSpec.NONE, TextEffectSpec.of("none", 4.0f));
        assertSame(TextEffectSpec.NONE, TextEffectSpec.of(" NONE ", 4.0f));
        assertSame(TextEffectSpec.NONE, TextEffectSpec.of("off", 4.0f));
        assertSame(TextEffectSpec.NONE, TextEffectSpec.of("FALSE", 4.0f));
        assertFalse(TextEffectSpec.NONE.enabled());
    }

    @Test
    void namedEffectsNormalizeAndClampSpeed() {
        TextEffectSpec wave = TextEffectSpec.of("  WaVe  ", 0.0f);
        assertEquals("wave", wave.kind());
        assertEquals(0.01f, wave.speed(), 0.0f);
        assertEquals(0.0f, wave.phase(), 0.0f);
        assertEquals(1.0f, wave.intensity(), 0.0f);
        assertTrue(wave.perGlyph());
        assertTrue(wave.enabled());
        assertEquals(0.02f, wave.timeBase(2.0f), 1.0e-6f);
        assertEquals(0.02f + 2 * 0.55f, wave.glyphPhase(2.0f, 2, 0.55f), 1.0e-6f);

        TextEffectSpec flow = TextEffectSpec.of("flow", 2.0f);
        assertEquals("flow", flow.kind());
        assertEquals(2.0f, flow.speed(), 0.0f);
    }

    @Test
    void withPhaseReusesInstanceWhenPhaseIsUnchangedOrEffectDisabled() {
        TextEffectSpec enabled = TextEffectSpec.of("wave", 1.0f);
        assertSame(enabled, enabled.withPhase(0.0f));

        TextEffectSpec phased = enabled.withPhase(0.5f);
        assertNotSame(enabled, phased);
        assertEquals(0.5f, phased.phase(), 0.0f);
        assertEquals(enabled.kind(), phased.kind());
        assertEquals(enabled.speed(), phased.speed(), 0.0f);
        assertEquals(enabled.intensity(), phased.intensity(), 0.0f);
        assertEquals(enabled.perGlyph(), phased.perGlyph());
        assertSame(phased, phased.withPhase(0.5f));
        assertEquals(1.5f, phased.timeBase(1.0f), 1.0e-6f);

        TextEffectSpec nanPhase = enabled.withPhase(Float.NaN);
        assertSame(nanPhase, nanPhase.withPhase(Float.NaN));

        assertSame(TextEffectSpec.NONE, TextEffectSpec.NONE.withPhase(0.75f));
        TextEffectSpec zeroIntensity = new TextEffectSpec("wave", 1.0f, 0.0f, 0.0f, true);
        assertFalse(zeroIntensity.enabled());
        assertSame(zeroIntensity, zeroIntensity.withPhase(0.75f));
    }
}
