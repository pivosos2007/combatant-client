/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.module;

import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class SettingsPanelComponentHexTest {

    @Test
    void directHexEncodingMatchesStringFormatForArgbValues() {
        int[] values = {
                0, 1, 0xF, 0x10, 0xFF, 0x0000FFFF, 0x00FF00FF, 0x12345678,
                0x7FFFFFFF, 0x80000000, 0x80123456, 0xFFFFFFFF, 0xFFFF5656, 0xFF000000
        };
        for (int value : values) {
            assertEquals(String.format("#%08X", value), SettingsPanelComponent.hex(value),
                    "0x" + Integer.toHexString(value));
        }
        int seed = 0x13579BDF;
        for (int i = 0; i < 512; i++) {
            seed = seed * 1103515245 + 12345;
            assertEquals(String.format("#%08X", seed), SettingsPanelComponent.hex(seed));
        }
    }

    @Test
    void hexAlwaysHasHashAndEightUppercaseDigits() {
        assertEquals("#00000000", SettingsPanelComponent.hex(0));
        assertEquals("#FFFFFFFF", SettingsPanelComponent.hex(-1));
        assertEquals("#FF0A0B0C", SettingsPanelComponent.hex(0xFF0A0B0C));
        for (int value : new int[]{-1, 0, Integer.MIN_VALUE, Integer.MAX_VALUE, 0x00ABCDEF}) {
            String formatted = SettingsPanelComponent.hex(value);
            assertEquals(9, formatted.length());
            assertEquals('#', formatted.charAt(0));
            assertEquals(formatted.substring(1), formatted.substring(1).toUpperCase(Locale.ROOT));
        }
    }
}
