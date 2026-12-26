/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.config;

import combatant.client.config.profile.ConfigProfileDiff;
import combatant.client.config.profile.ConfigProfileType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ConfigProfilesWorkflowTest {

    @Test
    void deleteConfirmationReportsRemainingFractionAndExpiresCleanly() {
        var confirmation = new ProfileDeleteConfirmation();
        assertEquals(0f, confirmation.remainingFraction(ConfigProfileType.MODULES, "p1", 1000L));

        assertFalse(confirmation.click(ConfigProfileType.MODULES, "p1", 1000L));
        assertEquals(1f, confirmation.remainingFraction(ConfigProfileType.MODULES, "p1", 1000L), 0.0001f);
        assertEquals(0.5f, confirmation.remainingFraction(ConfigProfileType.MODULES, "p1",
                1000L + ProfileDeleteConfirmation.WINDOW_MS / 2L), 0.0001f);
        assertEquals(0f, confirmation.remainingFraction(ConfigProfileType.MODULES, "p2", 1500L));
        assertEquals(0f, confirmation.remainingFraction(ConfigProfileType.MODULES, "p1",
                1000L + ProfileDeleteConfirmation.WINDOW_MS));

        assertFalse(confirmation.click(ConfigProfileType.MODULES, "p1", 5000L));
        assertTrue(confirmation.click(ConfigProfileType.MODULES, "p1", 6000L));
        assertEquals(0f, confirmation.remainingFraction(ConfigProfileType.MODULES, "p1", 6000L));
    }

    @Test
    void diffFilterMatchesOwnerNamesAndIndividualValueKeys() {
        var killaura = new ConfigProfileDiff.Entry("killaura", "KillAura", List.of(
                new ConfigProfileDiff.Value("range", 3.0, 4.2, ConfigProfileDiff.Kind.CHANGED),
                new ConfigProfileDiff.Value("through_walls", false, true, ConfigProfileDiff.Kind.CHANGED)
        ));
        var esp = new ConfigProfileDiff.Entry("esp", "ESP", List.of(
                new ConfigProfileDiff.Value("alpha", 0.5, 0.8, ConfigProfileDiff.Kind.CHANGED),
                new ConfigProfileDiff.Value("box_range", 20, 40, ConfigProfileDiff.Kind.ADDED)
        ));
        var diff = new ConfigProfileDiff(ConfigProfileType.MODULES, List.of(killaura, esp));

        assertEquals(2, ConfigDiffPanelComponent.filterEntries(diff, "  ").size());
        assertEquals(List.of(killaura), ConfigDiffPanelComponent.filterEntries(diff, "aura"));

        List<ConfigProfileDiff.Entry> byKey = ConfigDiffPanelComponent.filterEntries(diff, "RANGE");
        assertEquals(2, byKey.size());
        assertEquals(1, byKey.get(0).values().size());
        assertEquals("range", byKey.get(0).values().get(0).key());
        assertEquals(1, byKey.get(1).values().size());
        assertEquals("box_range", byKey.get(1).values().get(0).key());

        assertTrue(ConfigDiffPanelComponent.filterEntries(null, "range").isEmpty());
        assertTrue(ConfigDiffPanelComponent.filterEntries(diff, "nonexistent").isEmpty());
    }
}
