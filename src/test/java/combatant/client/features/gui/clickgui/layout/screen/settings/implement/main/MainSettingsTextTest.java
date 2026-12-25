/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.main;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MainSettingsTextTest {

    @Test
    void humanizeSplitsCamelCaseAndSeparators() {
        assertEquals("Inventory swap policy", MainSettingsText.humanize("inventorySwapPolicy"));
        assertEquals("Swap policy", MainSettingsText.humanize("swap_policy"));
        assertEquals("Show food values in tooltip", MainSettingsText.humanize("showFoodValuesInTooltip"));
        assertEquals("Grim strict", MainSettingsText.humanize("grim_strict"));
        assertEquals("TAA FXAA", MainSettingsText.humanize("TAA FXAA"));
        assertEquals("Backdoor allow local http when server local",
                MainSettingsText.humanize("backdoorAllowLocalHttpWhenServerLocal"));
        assertEquals("", MainSettingsText.humanize(null));
        assertEquals("", MainSettingsText.humanize("  "));
    }

    @Test
    void keysFollowDocumentedLayoutConvention() {
        assertEquals("clickgui.settings.main.visual.description",
                MainSettingsText.sectionDescriptionKey("Visual"));
        assertEquals("clickgui.settings.main.setting.visual.boldText.description",
                MainSettingsText.settingDescriptionKey("Visual", "boldText"));
        assertEquals("clickgui.settings.main.setting.geardiff.enabled.description",
                MainSettingsText.settingDescriptionKey("geardiff", "enabled"));
    }

    @Test
    void builtInFallbacksAreConciseAndSectionSpecific() {
        List<String> sections = MainSettingsText.builtInSectionIds();
        assertTrue(sections.containsAll(List.of("visual", "security", "inventory", "runtime", "food", "geardiff")));
        assertFalse(MainSettingsText.fallbackSettingDescription("visual", "boldText").isBlank());
        assertNotEquals(MainSettingsText.fallbackSettingDescription("food", "enabled"),
                MainSettingsText.fallbackSettingDescription("geardiff", "enabled"));
        assertEquals("Font family used for Chat text.",
                MainSettingsText.fallbackSettingDescription("visual", "textFamily_chat"));
        assertEquals("Custom font file used for Display text.",
                MainSettingsText.fallbackSettingDescription("visual", "textPath_display"));
        assertEquals("Custom thing",
                MainSettingsText.fallbackSettingDescription("unknown", "customThing"));
        assertEquals("", MainSettingsText.fallbackSettingDescription("visual", ""));
    }
}
