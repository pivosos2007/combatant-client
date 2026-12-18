/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

import org.junit.jupiter.api.Test;

import static combatant.client.render.engine.ui.effect.UiSpatialEffect.Kind.*;
import static combatant.client.render.engine.ui.effect.UiSpatialEffect.Placement.*;
import static org.junit.jupiter.api.Assertions.*;

final class UiSpatialEffectTest {
    @Test
    void resolvesSignedSubpixelDisplacementAndIndependentAxisScale() {
        var effect = new UiSpatialEffect(SHADOW, OUTER, new UiCoverageFilter(3f, 1f),
                -1.25f, 2.5f, 0x80aabbcc, 0.6f);
        var result = effect.resolve(800, 600, 400f, 400f);
        assertEquals(-2.5f, result.offsetX());
        assertEquals(-3.75f, result.offsetY());
        assertEquals(6f, result.support().radiusX());
        assertEquals(4.5f, result.support().radiusY());
        assertEquals(2f, result.support().spreadX());
        assertEquals(effect, result.effect());
    }

    @Test
    void positiveInnerSpreadErodesOriginalCoverageToEnlargeInnerPaint() {
        var result = new UiSpatialEffect(GLOW, INNER, new UiCoverageFilter(2f, 3f),
                0f, 0f, 0xffffffff, 1f).resolve(320, 180, 160f, 180f);
        assertEquals(-6f, result.support().spreadX());
        assertEquals(-3f, result.support().spreadY());
        assertEquals(4f, result.support().radiusX());
    }

    @Test
    void inactivePaintDoesNotRequireFiltering() {
        var filter = new UiCoverageFilter(2f, 0f);
        assertFalse(new UiSpatialEffect(SHADOW, OUTER, filter, 0f, 0f, 0x00ffffff, 1f).active());
        assertFalse(new UiSpatialEffect(GLOW, INNER, filter, 0f, 0f, 0xffffffff, 0f).active());
        assertFalse(new UiSpatialEffect(GLOW, INNER, filter, 0f, 0f, 0x01000000, 0.01f).active());
        assertTrue(new UiSpatialEffect(GLOW, INNER, filter, 0f, 0f, 0x010000ff, 0.01f).active());
        assertTrue(new UiSpatialEffect(SHADOW, INNER, filter, 0f, 0f, 0xff000000, 1f).active());
    }

    @Test
    void rejectsNonfiniteParametersUnboundedIntensityAndOversizedPhysicalSupport() {
        var filter = new UiCoverageFilter(0f, 0f);
        assertThrows(IllegalArgumentException.class,
                () -> new UiSpatialEffect(SHADOW, OUTER, filter, Float.NaN, 0f, -1, 1f));
        assertThrows(IllegalArgumentException.class,
                () -> new UiSpatialEffect(SHADOW, INNER, filter, 0f, 0f, -1, 1.1f));
        assertThrows(IllegalArgumentException.class,
                () -> new UiSpatialEffect(GLOW, INNER, filter, 0f, 0f, -1, 16.1f));
        assertEquals(16f, new UiSpatialEffect(GLOW, INNER, filter, 0f, 0f, -1, 16f).intensity());
        assertThrows(IllegalArgumentException.class,
                () -> new UiSpatialEffect(SHADOW, OUTER, filter, 101f, 0f, -1, 1f).resolve(200, 200, 100f, 100f));
        assertThrows(IllegalArgumentException.class,
                () -> new UiSpatialEffect(GLOW, INNER, new UiCoverageFilter(513f, 0f),
                        0f, 0f, -1, 1f).resolve(200, 200, 100f, 100f));
    }
}
