/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.SettingDef;
import combatant.client.features.gui.clickgui.settings.SettingFactory;
import combatant.client.config.model.LoadResult;
import combatant.client.config.model.MutationResult;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static combatant.client.config.values.TargetFilters.*;
import static combatant.client.config.values.TargetFilterFlag.*;
import static org.junit.jupiter.api.Assertions.*;

class TargetFilterValueTest {
    @Test
    void oldProfilesRetainExclusionsAndGainEnabledSections() {
        TargetFilterValue value = TargetFilterValue.builder("killaura_toggles", false)
                .defaultTo(PLAYERS_ONLY, false)
                .build();
        value.fromJson(Map.of("ignore_friends", false, "ignore_staff", true, "ignore_entities", true));
        assertEquals("killaura_toggles", value.getName());
        assertFalse(value.get(PLAYERS_ONLY));
        assertFalse(value.get(IGNORE_FRIENDS));
        assertTrue(value.get(IGNORE_STAFF));
        assertTrue(value.get(IGNORE_MARKED));
        assertTrue(value.get(IGNORE_TEAMMATES));
        assertTrue(value.get(PLAYERS_ENABLED));
        assertTrue(value.get(MOBS_ENABLED));
        assertTrue(value.get(MARKED_ENABLED));
        assertFalse(value.get(ONLY_STAFF));
    }

    @Test
    void disabledGroupsAndTheirSelectionsRoundTripTogether() {
        TargetFilterValue source = new TargetFilterValue("targets", false);
        source.set(PLAYERS_ENABLED, false);
        source.set(ONLY_FRIENDS, true);
        source.set(ONLY_ENEMIES, true);
        source.set(ONLY_HOSTILE, true);
        source.set(IGNORE_MARKED, true);
        TargetFilterValue loaded = new TargetFilterValue("targets", false);
        loaded.fromJson(source.toJson());
        assertEquals(source.toJson(), loaded.toJson());
        assertEquals(source.get().states(), loaded.get().states());
    }

    @Test
    void playerOnlyModulesCannotBeSwitchedToMobsByImportedProfiles() {
        TargetFilterValue value = new TargetFilterValue("autoWebTargets", true);
        value.fromJson(Map.of("players_only", false, "mobs_only", true));
        assertTrue(value.get(PLAYERS_ONLY));
        assertFalse(value.get(MOBS_ONLY));
        assertFalse(value.configured(PLAYERS_ONLY));
        assertTrue(value.configured(MOBS_ONLY));
        assertEquals(MutationResult.Outcome.PROHIBITED, value.set(MOBS_ONLY, true).outcome());
        assertTrue(value.configured(MOBS_ONLY));
        assertFalse(value.sectionVisible(Section.MOBS));
        assertFalse(value.optionVisible(PLAYERS_ONLY));
        assertFalse(value.optionVisible(MOBS_ONLY));
    }

    @Test
    void settingFactoryExpandsRegisteredSemanticSections() {
        TargetFilterValue value = new TargetFilterValue("targets", false);
        SettingDef def = SettingDef.group("targets", value);
        List<combatant.client.features.gui.clickgui.settings.Setting> expanded =
                SettingFactory.fromDefs(null, List.of(def));
        assertEquals(Section.values().length, expanded.size());
        assertEquals("targets", expanded.get(0).getId());
        assertEquals("targets_players", expanded.get(1).getId());
        assertEquals("targets_mobs", expanded.get(2).getId());
        assertEquals("targets_marked", expanded.get(3).getId());
        for (var setting : expanded) assertSame(value, setting.getConfigValue());
    }

    @Test
    void persistedFormStoresConfiguredIntentNotForcedEffectiveValue() {
        TargetFilterValue value = TargetFilterValue.builder("autoWebTargets", true)
                .defaultTo(PLAYERS_ONLY, false)
                .defaultTo(MOBS_ONLY, true)
                .build();
        assertFalse(value.configured(PLAYERS_ONLY));
        assertTrue(value.get(PLAYERS_ONLY));
        assertTrue(value.configured(MOBS_ONLY));
        assertFalse(value.get(MOBS_ONLY));
        @SuppressWarnings("unchecked")
        Map<String, Boolean> json = (Map<String, Boolean>) value.toJson();
        assertFalse(json.get(PLAYERS_ONLY.settingId()));
        assertTrue(json.get(MOBS_ONLY.settingId()));
        TargetFilterValue reloaded = new TargetFilterValue("autoWebTargets", true);
        assertEquals(LoadResult.Status.APPLIED, reloaded.fromJson(json).status());
        assertFalse(reloaded.configured(PLAYERS_ONLY));
        assertTrue(reloaded.configured(MOBS_ONLY));
        assertTrue(reloaded.get(PLAYERS_ONLY));
        assertFalse(reloaded.get(MOBS_ONLY));
    }
}
