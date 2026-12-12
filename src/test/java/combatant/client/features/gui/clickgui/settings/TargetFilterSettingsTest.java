/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.MutationPolicy;
import combatant.client.config.SettingDef;
import combatant.client.config.SettingGroup;
import combatant.client.config.common.impl.TargetFilters;
import combatant.client.config.values.OptionGroupValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.modules.combat.AutoAttack;
import combatant.client.features.module.modules.combat.KillAura;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static combatant.client.config.common.impl.TargetFilters.*;
import static org.junit.jupiter.api.Assertions.*;

class TargetFilterSettingsTest {

    private static List<SettingDef> sectionDefs(OptionGroupValue value) {
        return TargetFilters.sections("targets", value, false).definitions();
    }

    @Test
    void sectionsSharePersistenceAndHonorModuleAndOptionVisibility() {
        OptionGroupValue value = TargetFilters.value("autoattack_toggles", Map.of(PLAYERS_ONLY, false), false);
        AtomicBoolean enemyMode = new AtomicBoolean(true);
        SettingGroup group = TargetFilters.sections("targets", value, false).visibleWhen(enemyMode::get);
        List<SettingDef> defs = group.definitions();

        assertEquals(4, defs.size());
        assertEquals("targets", defs.getFirst().getId());
        for (SettingDef def : defs) assertSame(value, def.value());

        SettingDef players = defs.get(1);
        assertEquals(PLAYERS_ENABLED, players.visibleOptionIds().getFirst());
        assertTrue(players.isOptionVisible(IGNORE_STAFF));
        assertFalse(players.isOptionVisible(ONLY_HOSTILE));

        value.set(ONLY_STAFF, true);
        assertFalse(players.isOptionVisible(IGNORE_STAFF));
        assertTrue(players.isOptionVisible(ONLY_STAFF));
        assertTrue(defs.get(2).evaluateStatus("test").visible());

        value.set(PLAYERS_ONLY, true);
        assertFalse(defs.get(2).evaluateStatus("test").visible());

        enemyMode.set(false);
        for (SettingDef def : defs) assertFalse(def.evaluateStatus("test").visible());

        enemyMode.set(true);
        assertTrue(players.evaluateStatus("test").visible());
    }

    @Test
    void renderedOptionListsStayInsideTheirOwnGroups() {
        OptionGroupValue value = TargetFilters.value("targets", Map.of(PLAYERS_ONLY, false), false);
        List<SettingDef> defs = sectionDefs(value);
        for (int i = 0; i < Section.values().length; i++) {
            assertTrue(Section.values()[i].keys.containsAll(defs.get(i).visibleOptionIds()));
            for (int other = i + 1; other < defs.size(); other++) {
                assertTrue(Collections.disjoint(defs.get(i).visibleOptionIds(), defs.get(other).visibleOptionIds()));
            }
        }
    }

    @Test
    void playerExclusionsDisappearImmediatelyAndHiddenOptionsCannotBeToggled() {
        OptionGroupValue value = TargetFilters.value("targets", Map.of(PLAYERS_ONLY, false), false);
        SettingDef players = sectionDefs(value).get(1);

        assertFalse(players.visibleOptionIds().contains(ONLY_FRIENDS));
        assertFalse(players.toggleOption("test", ONLY_FRIENDS, MutationPolicy.INTERACTIVE).isApplied());
        assertTrue(players.toggleOption("test", IGNORE_FRIENDS, MutationPolicy.INTERACTIVE).isApplied());
        assertTrue(players.visibleOptionIds().contains(ONLY_FRIENDS));
        assertTrue(players.toggleOption("test", ONLY_FRIENDS, MutationPolicy.INTERACTIVE).isApplied());

        for (String key : List.of(IGNORE_FRIENDS, IGNORE_STAFF, IGNORE_ENEMIES, IGNORE_TEAMMATES, IGNORE_OTHER_PLAYERS)) {
            assertFalse(players.visibleOptionIds().contains(key));
            boolean previous = value.get(key);
            assertFalse(players.toggleOption("test", key, MutationPolicy.INTERACTIVE).isApplied());
            assertEquals(previous, value.get(key));
        }

        assertTrue(players.toggleOption("test", ONLY_STAFF, MutationPolicy.INTERACTIVE).isApplied());
        assertTrue(players.toggleOption("test", ONLY_ENEMIES, MutationPolicy.INTERACTIVE).isApplied());
        assertTrue(value.get(ONLY_FRIENDS) && value.get(ONLY_STAFF) && value.get(ONLY_ENEMIES));

        assertTrue(players.toggleOption("test", PLAYERS_ENABLED, MutationPolicy.INTERACTIVE).isApplied());
        assertEquals(List.of(PLAYERS_ENABLED), players.visibleOptionIds());
        assertFalse(players.toggleOption("test", ONLY_FRIENDS, MutationPolicy.INTERACTIVE).isApplied());

        assertTrue(players.toggleOption("test", PLAYERS_ENABLED, MutationPolicy.INTERACTIVE).isApplied());
        assertTrue(players.visibleOptionIds().contains(ONLY_FRIENDS));
        assertFalse(players.visibleOptionIds().contains(IGNORE_FRIENDS));
    }

    @Test
    void armorAndMarkedPairsHideInBothDirectionsWithoutLockingImportedConflicts() {
        OptionGroupValue value = TargetFilters.value("targets", Map.of(), false);
        List<SettingDef> defs = sectionDefs(value);
        for (String[] pair : List.of(new String[]{ONLY_NAKED, IGNORE_NAKED}, new String[]{ONLY_MARKED, IGNORE_MARKED})) {
            SettingDef def = pair[0].equals(ONLY_NAKED) ? defs.get(1) : defs.get(3);
            assertTrue(def.toggleOption("test", pair[1], MutationPolicy.INTERACTIVE).isApplied());
            assertFalse(def.visibleOptionIds().contains(pair[0]));
            assertFalse(def.toggleOption("test", pair[0], MutationPolicy.INTERACTIVE).isApplied());
            assertTrue(def.toggleOption("test", pair[1], MutationPolicy.INTERACTIVE).isApplied());
            assertTrue(def.toggleOption("test", pair[0], MutationPolicy.INTERACTIVE).isApplied());
            assertFalse(def.visibleOptionIds().contains(pair[1]));
            assertFalse(def.toggleOption("test", pair[1], MutationPolicy.INTERACTIVE).isApplied());

            value.set(pair[1], true);
            assertTrue(def.visibleOptionIds().contains(pair[0]));
            assertTrue(def.toggleOption("test", pair[0], MutationPolicy.INTERACTIVE).isApplied());
            assertTrue(def.visibleOptionIds().contains(pair[1]));
            value.set(pair[1], false);
        }
    }

    @Test
    void mobSelectionsAndScopeChangesUpdateVisibleOptions() {
        OptionGroupValue value = TargetFilters.value("targets", Map.of(PLAYERS_ONLY, false), false);
        List<SettingDef> defs = sectionDefs(value);
        SettingDef scope = defs.get(0);
        SettingDef mobs = defs.get(2);

        assertTrue(mobs.toggleOption("test", IGNORE_FRIENDLY, MutationPolicy.INTERACTIVE).isApplied());
        assertFalse(mobs.visibleOptionIds().contains(ONLY_FRIENDLY));
        assertTrue(mobs.toggleOption("test", ONLY_HOSTILE, MutationPolicy.INTERACTIVE).isApplied());
        assertTrue(mobs.visibleOptionIds().contains(ONLY_FRIENDLY));
        assertFalse(mobs.visibleOptionIds().contains(IGNORE_HOSTILE));
        assertFalse(mobs.visibleOptionIds().contains(IGNORE_NEUTRAL));
        assertFalse(mobs.visibleOptionIds().contains(IGNORE_FRIENDLY));

        assertTrue(scope.toggleOption("test", PLAYERS_ONLY, MutationPolicy.INTERACTIVE).isApplied());
        assertFalse(scope.visibleOptionIds().contains(MOBS_ONLY));
        assertFalse(scope.toggleOption("test", MOBS_ONLY, MutationPolicy.INTERACTIVE).isApplied());
        assertFalse(mobs.evaluateStatus("test").visible());
        assertFalse(mobs.toggleOption("test", ONLY_HOSTILE, MutationPolicy.INTERACTIVE).isApplied());

        assertTrue(scope.toggleOption("test", PLAYERS_ONLY, MutationPolicy.INTERACTIVE).isApplied());
        assertTrue(mobs.evaluateStatus("test").visible());
        assertTrue(mobs.toggleOption("test", MOBS_ENABLED, MutationPolicy.INTERACTIVE).isApplied());
        assertEquals(List.of(MOBS_ENABLED), mobs.visibleOptionIds());

        SettingDef marked = defs.get(3);
        assertTrue(marked.toggleOption("test", MARKED_ENABLED, MutationPolicy.INTERACTIVE).isApplied());
        assertEquals(List.of(MARKED_ENABLED), marked.visibleOptionIds());
    }

    @Test
    void killAuraAndAutoAttackDeclarationsCreateFourFilteredSectionsWithoutGuiReflection() {
        for (Module module : List.of(new KillAura(), new AutoAttack())) {
            List<SettingDef> targets = module.getDeclaredSettingDefs().stream()
                    .filter(def -> def.commonI18nKeys().contains("target"))
                    .toList();
            assertEquals(4, targets.size(), module.name());
            assertEquals(List.of(PLAYERS_ONLY, MOBS_ONLY, VISIBLE_ONLY, IGNORE_INVISIBLE), targets.get(0).visibleOptionIds());
            assertFalse(targets.get(1).visibleOptionIds().contains(ONLY_FRIENDS));
            assertFalse(targets.get(1).visibleOptionIds().contains(ONLY_STAFF));
            assertEquals(List.of(MARKED_ENABLED, IGNORE_MARKED), targets.get(3).visibleOptionIds());

            // Also verify SettingFactory maps them cleanly without special-casing
            List<Setting> built = SettingFactory.fromDefs(targets);
            assertEquals(4, built.size());
            for (Setting s : built) {
                assertInstanceOf(GroupSetting.class, s);
            }
        }
    }
}
