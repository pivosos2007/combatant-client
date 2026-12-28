/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.modules;

import combatant.client.features.gui.clickgui.ClickGuiSearch;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.ModuleSubcategoryRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ModulesMenuResolverTest {
    @ModuleInfo(id = "menu_probe", displayName = "Zoom", aliases = {"FieldOfView"},
            category = ModuleCategory.MISC, subcategory = ModuleSubcategory.UTILITY)
    static class Probe extends Module {
        int reads;
        @Override public String getDisplayName() { reads++; return "Zoom"; }
    }

    @ModuleInfo(id = "menu_alpha", displayName = "Alpha", category = ModuleCategory.MISC,
            subcategory = ModuleSubcategory.UTILITY)
    static class Alpha extends Module {
        @Override public String getDisplayName() { return "Alpha"; }
    }

    @AfterEach void resetSearch() { ClickGuiSearch.deactivate(); }

    @Test void reusesSortedResultsUntilTheQueryOrRegistryChanges() {
        var probe = new Probe();
        var alpha = new Alpha();
        List<Module> modules = List.of(probe, alpha);
        var rows = new ModulesMenuResolver.Rows(ModulesMenuCategory.OTHER);
        var utility = ModuleSubcategoryRegistry.resolve(probe);
        assertEquals(List.of(alpha, probe), rows.resolve(modules, 1, utility));
        int initialReads = probe.reads;
        for (int frame = 0; frame < 120; frame++) rows.resolve(modules, 1, utility);
        assertEquals(initialReads, probe.reads);
        ClickGuiSearch.setActive(true);
        for (char ch : "field_of".toCharArray()) ClickGuiSearch.append(ch);
        assertEquals(List.of(probe), rows.resolve(modules, 1, null));
        assertTrue(rows.resolve(List.of(alpha), 2, null).isEmpty());
        ClickGuiSearch.deactivate();
        assertEquals(List.of(alpha), rows.resolve(List.of(alpha), 2, null));
    }

    @Test void clippedRowsCannotInterceptHeaderOrFooterClicks() {
        var hit = ModulesMenuPanel.ModuleHit.clipped("id", 0, 15, 60, 20, 22, 32, true);
        assertEquals(22, hit.y());
        assertEquals(10, hit.h());
        assertNull(ModulesMenuPanel.ModuleHit.clipped("id", 0, 2, 60, 20, 22, 32, true));
    }

    @Test void aliasCacheAndFilterModeRespectQueryUpdates() {
        var probe = new Probe();
        var alpha = new Alpha();
        List<Module> modules = List.of(probe, alpha);
        var rows = new ModulesMenuResolver.Rows(ModulesMenuCategory.OTHER);

        assertNull(rows.matchedAlias(probe));
        ClickGuiSearch.focus();
        for (char ch : "field".toCharArray()) ClickGuiSearch.append(ch);
        assertEquals(List.of(probe), rows.resolve(modules, 1, null));
        assertEquals("FieldOfView", rows.matchedAlias(probe));
        assertSame(rows.matchedAlias(probe), rows.matchedAlias(probe));

        ClickGuiSearch.setFilterMode(ClickGuiSearch.FilterMode.ENABLED);
        assertTrue(rows.resolve(modules, 1, null).isEmpty());
        ClickGuiSearch.setFilterMode(ClickGuiSearch.FilterMode.ALL);
        assertEquals(List.of(probe), rows.resolve(modules, 1, null));

        ClickGuiSearch.clearQuery();
        assertNull(rows.matchedAlias(probe));
    }

    @Test void keyboardPanelAndRowHelpersWrapAndSkipEmptyPanels() {
        assertEquals(2, ModulesMenuScreen.findNextPanelWithRows(0, 1, 4, i -> i == 2 || i == 3));
        assertEquals(3, ModulesMenuScreen.findNextPanelWithRows(0, -1, 4, i -> i == 2 || i == 3));
        assertEquals(-1, ModulesMenuScreen.findNextPanelWithRows(0, 1, 4, i -> false));

        assertEquals(2, ModulesMenuScreen.stepFocusedIndex(0, 3, combatant.client.input.InputKeys.UP));
        assertEquals(0, ModulesMenuScreen.stepFocusedIndex(2, 3, combatant.client.input.InputKeys.DOWN));
        assertEquals(0, ModulesMenuScreen.stepFocusedIndex(2, 3, combatant.client.input.InputKeys.HOME));
        assertEquals(2, ModulesMenuScreen.stepFocusedIndex(0, 3, combatant.client.input.InputKeys.END));
        assertEquals(-1, ModulesMenuScreen.stepFocusedIndex(0, 0, combatant.client.input.InputKeys.DOWN));
    }
}
