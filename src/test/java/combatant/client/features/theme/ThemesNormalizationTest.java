/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.theme;

import combatant.client.features.theme.Themes.ThemeEntry;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class ThemesNormalizationTest {
    @Test
    void presetEntryNormalizesCaseAndWhitespaceUnderTurkishLocale() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            ThemeEntry prism = Themes.presetEntry("  PRISM  ");
            assertNotNull(prism);
            assertEquals("prism", prism.getId());
            assertNull(Themes.presetEntry(null));
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    void normalizeAngleAndMixAngleHandleNonFiniteAndOutOfRangeValues() {
        assertEquals(90.0f, Themes.normalizeAngle(Float.NaN), 0.001f);
        assertEquals(90.0f, Themes.normalizeAngle(Float.POSITIVE_INFINITY), 0.001f);
        assertEquals(90.0f, Themes.normalizeAngle(Float.NEGATIVE_INFINITY), 0.001f);
        assertEquals(270.0f, Themes.normalizeAngle(-90.0f), 0.001f);
        assertEquals(45.0f, Themes.normalizeAngle(765.0f), 0.001f);

        // Shortest arc across 0/360 seam (350 -> 10 wraps through 0 at t=0.5).
        assertEquals(0.0f, Themes.mixAngle(350.0f, 10.0f, 0.5f), 0.001f);
        // Large negative difference < -540 wraps cleanly via shortest arc.
        assertEquals(0.0f, Themes.mixAngle(710.0f, -350.0f, 0.5f), 0.001f);
        // Non-finite fallback angle (90) interpolates cleanly.
        assertEquals(135.0f, Themes.mixAngle(Float.NaN, 180.0f, 0.5f), 0.001f);
    }

    @Test
    void fromProfileValuesNormalizesIdAndSanitizesGradientAngles() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            ThemeEntry entry = Themes.fromProfileValues(
                    "  CUSTOM_PRISM  ",
                    "Custom Prism",
                    Map.of(
                            "windowGradientEnabled", true,
                            "windowGradientAngle", Float.NaN,
                            "headerGradientAngle", -45.0f,
                            "surfaceGradientAngle", 405.0f
                    )
            );
            assertEquals("custom_prism", entry.getId());
            assertTrue(Float.isFinite(entry.windowGradient().angleDeg()));
            assertTrue(entry.windowGradient().angleDeg() >= 0.0f && entry.windowGradient().angleDeg() < 360.0f);
            assertEquals(315.0f, entry.headerGradient().angleDeg(), 0.001f);
            assertEquals(45.0f, entry.surfaceGradient().angleDeg(), 0.001f);
        } finally {
            Locale.setDefault(previous);
        }
    }
}
