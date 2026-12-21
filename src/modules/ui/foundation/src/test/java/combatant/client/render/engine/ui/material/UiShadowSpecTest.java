/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import combatant.client.render.engine.ui.geometry.UiRect;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiShadowSpecTest {
    private static final UiRect BOX = UiRect.of(10, 20, 100, 40);

    @Test
    void outerSupportIncludesSignedSpreadOffsetAndBlur() {
        var shadow = new UiShadowSpec(12f, 3f, 5f, -2f, .4f, UiShadowSpec.Side.OUTER);
        assertEquals(UiRect.of(0, 3, 130, 70), shadow.support(BOX));
        var contracted = new UiShadowSpec(4f, -8f, -2f, 1f, 1f, UiShadowSpec.Side.OUTER);
        assertEquals(UiRect.of(12, 25, 92, 32), contracted.support(BOX));
    }

    @Test
    void innerSupportNeverEscapesSourceAndCollapsedMaskIsWellDefined() {
        var inner = new UiShadowSpec(12f, 3f, 5f, -2f, .4f, UiShadowSpec.Side.INNER);
        assertSame(BOX, inner.support(BOX));
        assertSame(BOX, new UiShadowSpec(5f, 21f, 0f, 0f, 1f, UiShadowSpec.Side.INNER).support(BOX));
        assertNull(new UiShadowSpec(5f, -21f, 0f, 0f, 1f, UiShadowSpec.Side.OUTER).support(BOX));
    }

    @Test
    void emptyAndInvalidEffectsDoNotScheduleGeometry() {
        assertNull(new UiShadowSpec(0, 0, 0, 0, 1, null).support(BOX));
        assertNull(new UiShadowSpec(10, 5, 1, 1, 0, null).support(BOX));
        assertNull(new UiShadowSpec(10, 0, 0, 0, 1, null).support(UiRect.of(0, 0, 0, 1)));
        var normalized = new UiShadowSpec(Float.NaN, -4f, Float.POSITIVE_INFINITY, -2f, 2f, null);
        assertEquals(new UiShadowSpec(0, -4, 0, -2, 1, UiShadowSpec.Side.OUTER), normalized);
    }

    @Test
    void glowSideIsIndependentOfFalloffAndExistingDefaultsStayOuter() {
        var outer = new UiGlowSpec(1f, 2f, 8f, .5f, UiGlowSpec.Falloff.GAUSSIAN);
        var inner = new UiGlowSpec(1f, 2f, 8f, .5f, UiGlowSpec.Falloff.GAUSSIAN, UiGlowSpec.Side.INNER);
        assertEquals(UiGlowSpec.Side.OUTER, outer.side());
        assertEquals(UiGlowSpec.Side.INNER, inner.side());
        assertEquals(outer.falloff(), inner.falloff());
        assertEquals(outer.intensity(), inner.intensity());
        assertNotEquals(outer, inner);
        assertEquals(outer, new UiGlowSpec(1f, 2f, 8f, .5f, UiGlowSpec.Falloff.GAUSSIAN, null));
    }
}
