/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class UiHaloGlowColorTest {
    @Test
    void omittedPaintCarriesLifecycleAlphaInsteadOfTransparentBlack() {
        assertEquals(0x80FFFFFF, UiShapeRenderer.haloGlowColor(UiProps.EMPTY, 0, 0.5f));
        assertEquals(0xFFFFFFFF, UiShapeRenderer.haloGlowColor(UiProps.EMPTY, 0, 1.0f));
    }

    @Test
    void authoredColorAndFillApplyInheritedAlpha() {
        assertEquals(0x40FF0000, UiShapeRenderer.haloGlowColor(
                new UiProps(Map.of("color", "#FFFF0000")), 0, 0.25f));
        assertEquals(0x40204060, UiShapeRenderer.haloGlowColor(
                new UiProps(Map.of("fill", "#FF204060")), 0x40204060, 1.0f));
    }
}
