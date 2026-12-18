/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.style;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiThemeTest {
    @Test
    void explicitMinimumIntegerColorIsNotTreatedAsMissing() {
        UiTheme theme = new UiTheme("test", 1);
        assertEquals(0x12345678, theme.color("missing", 0x12345678));
        theme.setColor("midnight", Integer.MIN_VALUE);
        assertEquals(Integer.MIN_VALUE, theme.color("midnight", 0));
    }
}
