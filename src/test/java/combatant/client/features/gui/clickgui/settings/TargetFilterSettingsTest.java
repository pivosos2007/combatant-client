/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.SettingDef;
import combatant.client.config.values.TargetFilterFlag;
import combatant.client.config.values.TargetFilterValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.modules.combat.AutoAttack;
import combatant.client.features.module.modules.combat.KillAura;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static combatant.client.config.values.TargetFilters.*;
import static combatant.client.config.values.TargetFilterFlag.*;
import static org.junit.jupiter.api.Assertions.*;

class TargetFilterSettingsTest {
    private static List<GroupSetting> groups(TargetFilterValue value) {
        return SettingFactory.fromDefs(List.of(SettingDef.group("targets", value))).stream()
                .map(GroupSetting.class::cast).toList();
    }

    @Test
    void sectionsSharePersistenceAndHonorModuleAndOptionVisibility() {
        TargetFilterValue value = new TargetFilterValue("autoattack_toggles", Map.of(PLAYERS_ONLY, false), false);
        AtomicBoolean enemyMode = new AtomicBoolean(true);
        List<Setting> settings = SettingFactory.fromDefs(List.of(
                SettingDef.group("targets", value).visibleWhen(enemyMode::get)));
        assertEquals(4, settings.size());
        assertEquals("targets", settings.getFirst().getId());
        for (Setting setting : settings) assertSame(value, setting.getConfigValue());
        GroupSetting players = (GroupSetting) settings.get(1);
        assertEquals(PLAYERS_ENABLED.settingId(), value.getAll().keySet().stream().filter(players::isOptionVisible).findFirst().orElseThrow());
        assertTrue(players.isOptionVisible(IGNORE_STAFF.settingId()));
        assertFalse(players.isOptionVisible(ONLY_HOSTILE.settingId()));
        value.set(ONLY_STAFF, true);
        assertFalse(players.isOptionVisible(IGNORE_STAFF.settingId()));
        assertTrue(players.isOptionVisible(ONLY_STAFF.settingId()));
        assertTrue(settings.get(2).isVisible());
        value.set(PLAYERS_ONLY, true);
        assertFalse(settings.get(2).isVisible());
        enemyMode.set(false);
        for (Setting setting : settings) assertFalse(setting.isVisible());
        enemyMode.set(true);
        assertTrue(players.isVisible());
    }

    @Test
    void renderedOptionListsStayInsideTheirOwnGroups() {
        TargetFilterValue value = new TargetFilterValue("targets", Map.of(PLAYERS_ONLY, false), false);
        List<GroupSetting> groups = groups(value);
        for (int i = 0; i < Section.values().length; i++) {
            assertTrue(Section.values()[i].flags().stream().map(TargetFilterFlag::settingId).toList().containsAll(groups.get(i).visibleOptionIds()));
            for (int other = i + 1; other < groups.size(); other++) {
                assertTrue(java.util.Collections.disjoint(groups.get(i).visibleOptionIds(), groups.get(other).visibleOptionIds()));
            }
        }
    }

    @Test
    void playerExclusionsDisappearImmediatelyAndHiddenOptionsCannotBeClicked() {
        TargetFilterValue value = new TargetFilterValue("targets", Map.of(PLAYERS_ONLY, false), false);
        GroupSetting players = groups(value).get(1);
        assertFalse(players.visibleOptionIds().contains(ONLY_FRIENDS.settingId()));
        assertFalse(players.toggleOption(ONLY_FRIENDS.settingId()));
        assertTrue(players.toggleOption(IGNORE_FRIENDS.settingId()));
        assertTrue(players.visibleOptionIds().contains(ONLY_FRIENDS.settingId()));
        assertTrue(players.toggleOption(ONLY_FRIENDS.settingId()));
        for (TargetFilterFlag key : List.of(IGNORE_FRIENDS, IGNORE_STAFF, IGNORE_ENEMIES, IGNORE_TEAMMATES, IGNORE_OTHER_PLAYERS)) {
            assertFalse(players.visibleOptionIds().contains(key.settingId()));
            boolean previous = value.get(key);
            assertFalse(players.toggleOption(key.settingId()));
            assertEquals(previous, value.get(key));
        }
        assertTrue(players.toggleOption(ONLY_STAFF.settingId()));
        assertTrue(players.toggleOption(ONLY_ENEMIES.settingId()));
        assertTrue(value.get(ONLY_FRIENDS) && value.get(ONLY_STAFF) && value.get(ONLY_ENEMIES));
        assertTrue(players.toggleOption(PLAYERS_ENABLED.settingId()));
        assertEquals(List.of(PLAYERS_ENABLED.settingId()), players.visibleOptionIds());
        assertFalse(players.toggleOption(ONLY_FRIENDS.settingId()));
        assertTrue(players.toggleOption(PLAYERS_ENABLED.settingId()));
        assertTrue(players.visibleOptionIds().contains(ONLY_FRIENDS.settingId()));
        assertFalse(players.visibleOptionIds().contains(IGNORE_FRIENDS.settingId()));
    }

    @Test
    void armorAndMarkedPairsHideInBothDirectionsWithoutLockingImportedConflicts() {
        TargetFilterValue value = new TargetFilterValue("targets", Map.of(), false);
        List<GroupSetting> groups = groups(value);
        for (TargetFilterFlag[] pair : List.of(new TargetFilterFlag[]{ONLY_NAKED, IGNORE_NAKED}, new TargetFilterFlag[]{ONLY_MARKED, IGNORE_MARKED})) {
            GroupSetting group = pair[0].equals(ONLY_NAKED) ? groups.get(1) : groups.get(3);
            assertTrue(group.toggleOption(pair[1].settingId()));
            assertFalse(group.visibleOptionIds().contains(pair[0].settingId()));
            assertFalse(group.toggleOption(pair[0].settingId()));
            assertTrue(group.toggleOption(pair[1].settingId()));
            assertTrue(group.toggleOption(pair[0].settingId()));
            assertFalse(group.visibleOptionIds().contains(pair[1].settingId()));
            assertFalse(group.toggleOption(pair[1].settingId()));
            value.set(pair[1], true);
            assertTrue(group.visibleOptionIds().contains(pair[0].settingId()));
            assertTrue(group.toggleOption(pair[0].settingId()));
            assertTrue(group.visibleOptionIds().contains(pair[1].settingId()));
            value.set(pair[1], false);
        }
    }

    @Test
    void mobSelectionsAndScopeChangesUpdateRenderedOptions() {
        TargetFilterValue value = new TargetFilterValue("targets", Map.of(PLAYERS_ONLY, false), false);
        List<GroupSetting> groups = groups(value);
        GroupSetting scope = groups.get(0);
        GroupSetting mobs = groups.get(2);
        assertTrue(mobs.toggleOption(IGNORE_FRIENDLY.settingId()));
        assertFalse(mobs.visibleOptionIds().contains(ONLY_FRIENDLY.settingId()));
        assertTrue(mobs.toggleOption(ONLY_HOSTILE.settingId()));
        assertTrue(mobs.visibleOptionIds().contains(ONLY_FRIENDLY.settingId()));
        assertFalse(mobs.visibleOptionIds().contains(IGNORE_HOSTILE.settingId()));
        assertFalse(mobs.visibleOptionIds().contains(IGNORE_NEUTRAL.settingId()));
        assertFalse(mobs.visibleOptionIds().contains(IGNORE_FRIENDLY.settingId()));
        assertTrue(scope.toggleOption(PLAYERS_ONLY.settingId()));
        assertFalse(scope.visibleOptionIds().contains(MOBS_ONLY.settingId()));
        assertFalse(scope.toggleOption(MOBS_ONLY.settingId()));
        assertFalse(mobs.isVisible());
        assertFalse(mobs.toggleOption(ONLY_HOSTILE.settingId()));
        assertTrue(scope.toggleOption(PLAYERS_ONLY.settingId()));
        assertTrue(mobs.isVisible());
        assertTrue(mobs.toggleOption(MOBS_ENABLED.settingId()));
        assertEquals(List.of(MOBS_ENABLED.settingId()), mobs.visibleOptionIds());
        GroupSetting marked = groups.get(3);
        assertTrue(marked.toggleOption(MARKED_ENABLED.settingId()));
        assertEquals(List.of(MARKED_ENABLED.settingId()), marked.visibleOptionIds());
    }

    @Test
    @SuppressWarnings("unchecked")
    void killAuraAndTriggerBotDeclarationsCreateFourFilteredControls() throws Exception {
        var definitions = Module.class.getDeclaredField("declaredSettingDefs");
        definitions.setAccessible(true);
        for (Module module : List.of(new KillAura(), new AutoAttack())) {
            List<SettingDef> defs = (List<SettingDef>) definitions.get(module);
            List<Setting> settings = SettingFactory.fromDefs(defs);
            List<GroupSetting> targets = settings.stream()
                    .filter(setting -> setting.getConfigValue() instanceof TargetFilterValue)
                    .map(GroupSetting.class::cast).toList();
            assertEquals(4, targets.size(), module.name());
            assertEquals(List.of(PLAYERS_ONLY.settingId(), MOBS_ONLY.settingId(), VISIBLE_ONLY.settingId(), IGNORE_INVISIBLE.settingId()), targets.get(0).visibleOptionIds());
            assertFalse(targets.get(1).visibleOptionIds().contains(ONLY_FRIENDS.settingId()));
            assertFalse(targets.get(1).visibleOptionIds().contains(ONLY_STAFF.settingId()));
            assertEquals(List.of(MARKED_ENABLED.settingId(), IGNORE_MARKED.settingId()), targets.get(3).visibleOptionIds());
        }
    }
}
