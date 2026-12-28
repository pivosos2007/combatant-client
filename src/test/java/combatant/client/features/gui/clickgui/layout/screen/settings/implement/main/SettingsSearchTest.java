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

class SettingsSearchTest {

    private static List<SettingsSearch.SectionDoc> docs() {
        var inventory = new SettingsSearch.SectionDoc("inventory", "Inventory",
                "Inventory swap policy, delays, visibility and search scope.", List.of(
                new SettingsSearch.SettingDoc("inventorySwapPolicy", "Inventory swap policy",
                        "Swap timing policy matched to the server's anti-cheat.",
                        List.of("none", "vulcan", "grim_strict", "legit")),
                new SettingsSearch.SettingDoc("inventorySwapVisibility", "Swap visibility",
                        "Whether swaps are silent or show a visible swap.",
                        List.of("normal", "silent")),
                new SettingsSearch.SettingDoc("multitask", "Multitask",
                        "Keep inventory actions running while other modules are active.", List.of())
        ));
        var security = new SettingsSearch.SectionDoc("security", "Security",
                "Backdoor protection for untrusted packs.", List.of(
                new SettingsSearch.SettingDoc("backdoorProtection", "Backdoor protection",
                        "Master switch for untrusted pack protection.", List.of())
        ));
        var runtime = new SettingsSearch.SectionDoc("runtime", "System",
                "Debug logging and Discord presence.", List.of(
                new SettingsSearch.SettingDoc("debug", "Debug logging",
                        "Logging verbosity for client diagnostics.",
                        List.of("off", "error_only", "info", "all"))
        ));
        return List.of(inventory, security, runtime);
    }

    @Test
    void blankOrMissingQueryReturnsNoMatches() {
        assertTrue(SettingsSearch.search("", docs()).isEmpty());
        assertTrue(SettingsSearch.search("   ", docs()).isEmpty());
        assertTrue(SettingsSearch.search(null, docs()).isEmpty());
        assertTrue(SettingsSearch.search("inventory", null).isEmpty());
        assertTrue(SettingsSearch.search("inventory", List.of()).isEmpty());
    }

    @Test
    void sectionTitleAndIdMatchProduceSectionLevelResult() {
        List<SettingsSearch.Match> byTitle = SettingsSearch.search("security", docs());
        assertFalse(byTitle.isEmpty());
        SettingsSearch.Match first = byTitle.get(0);
        assertTrue(first.sectionLevel());
        assertEquals("security", first.sectionId());
        assertNull(first.settingKey());
        assertEquals(0, first.rank());

        List<SettingsSearch.Match> byId = SettingsSearch.search("runtime", docs());
        assertTrue(byId.stream().anyMatch(m -> m.sectionLevel() && m.sectionId().equals("runtime")));
    }

    @Test
    void settingTitleDescriptionAndOptionMatchesAreFound() {
        List<SettingsSearch.Match> title = SettingsSearch.search("visibility", docs());
        assertTrue(title.stream().anyMatch(m -> !m.sectionLevel()
                && m.settingKey().equals("inventorySwapVisibility")));

        List<SettingsSearch.Match> description = SettingsSearch.search("anti-cheat", docs());
        assertTrue(description.stream().anyMatch(m -> !m.sectionLevel()
                && m.settingKey().equals("inventorySwapPolicy")));

        List<SettingsSearch.Match> option = SettingsSearch.search("grim_strict", docs());
        assertTrue(option.stream().anyMatch(m -> !m.sectionLevel()
                && m.settingKey().equals("inventorySwapPolicy")));

        List<SettingsSearch.Match> multiWord = SettingsSearch.search("swap policy", docs());
        assertTrue(multiWord.stream().anyMatch(m -> !m.sectionLevel()
                && m.settingKey().equals("inventorySwapPolicy")));
    }

    @Test
    void matchingIsCaseInsensitiveAndRanksBetterMatchesFirst() {
        List<SettingsSearch.Match> results = SettingsSearch.search("  VERBOSITY  ", docs());
        assertFalse(results.isEmpty());
        assertEquals("debug", results.get(0).settingKey());
        for (int i = 1; i < results.size(); i++) {
            assertTrue(results.get(i - 1).rank() <= results.get(i).rank());
        }
        assertEquals(SettingsSearch.NO_MATCH, SettingsSearch.rankOf("zzzz", "zzzz", "inventory"));
        assertTrue(SettingsSearch.search("does-not-exist", docs()).isEmpty());
    }

    @Test
    void rankLevelsAreStable() {
        assertEquals(0, SettingsSearch.rankOf("swap", "swap", "swap"));
        assertEquals(1, SettingsSearch.rankOf("swap", "swap", "swap policy"));
        assertEquals(2, SettingsSearch.rankOf("swap", "swap", "inventory swap policy"));
        assertEquals(3, SettingsSearch.rankOf("inventorypol", "inventorypol", "inventory_policy"));
        assertEquals(4, SettingsSearch.rankOf("invpol", "invpol", "inventory policy"));
        assertEquals(SettingsSearch.NO_MATCH, SettingsSearch.rankOf("xyz", "xyz", "inventory"));
        assertEquals(SettingsSearch.NO_MATCH, SettingsSearch.rankOf("swap", "swap", ""));
    }
}
