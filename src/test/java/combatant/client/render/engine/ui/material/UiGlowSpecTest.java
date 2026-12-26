/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class UiGlowSpecTest {
    @Test
    void legacyAndInvalidValues() {
        assertEquals(new UiGlowSpec(1.1f, 0f, 8f, 1f, UiGlowSpec.Falloff.LINEAR), UiGlowSpec.linear(1.1f, 8f));
        assertEquals(new UiGlowSpec(0f, 0f, 0f, 0f, UiGlowSpec.Falloff.LINEAR),
                new UiGlowSpec(Float.NaN, -1f, Float.POSITIVE_INFINITY, Float.NaN, null));
        assertEquals(1f, new UiGlowSpec(0f, 4f, 8f, 2f, UiGlowSpec.Falloff.GAUSSIAN).intensity());
        assertEquals(0f, new UiGlowSpec(0f, 4f, 8f, -2f, UiGlowSpec.Falloff.GAUSSIAN).intensity());
    }

    @Test
    void shaderProfileIdsAndScriptNames() {
        assertEquals(0, UiGlowSpec.Falloff.LINEAR.shaderId());
        assertEquals(1, UiGlowSpec.Falloff.SMOOTH.shaderId());
        assertEquals(2, UiGlowSpec.Falloff.GAUSSIAN.shaderId());
        assertEquals(3, UiGlowSpec.Falloff.EXPONENTIAL.shaderId());
        assertEquals(4, UiGlowSpec.Falloff.CORE_HALO.shaderId());
        assertEquals(UiGlowSpec.Falloff.CORE_HALO, UiGlowSpec.Falloff.parse("core-halo"));
        assertEquals(UiGlowSpec.Falloff.LINEAR, UiGlowSpec.Falloff.parse("unknown"));
    }
}
