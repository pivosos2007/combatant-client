/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.style;

import combatant.client.render.engine.renderer.ui.runtime.debug.UiRuntimeValidation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiStyleNonFiniteTest {
    @Test
    void classTokensRejectNonFiniteNumbersThroughExistingFallbacks() {
        UiStyle style = new UiStyleParser().parse("gap-NaN p-Infinity opacity-NaN").style();
        assertEquals(0f, style.gap());
        assertEquals(0f, style.paddingLeft());
        assertEquals(1f, style.opacity());
    }

    @Test
    void inlineNonFiniteNumbersNeverReachResolvedStyle() {
        for (Object value : List.of(Double.NaN, Float.POSITIVE_INFINITY, "NaN", "Infinity")) {
            if (UiRuntimeValidation.enabled()) {
                assertThrows(IllegalArgumentException.class,
                        () -> new UiInlineStyle(Map.of("gap", value)).apply(UiStyle.DEFAULT));
                continue;
            }
            UiStyle style = new UiInlineStyle(Map.of("gap", value, "opacity", value)).apply(UiStyle.DEFAULT);
            assertEquals(0f, style.gap());
            assertEquals(1f, style.opacity());
        }
    }
}
