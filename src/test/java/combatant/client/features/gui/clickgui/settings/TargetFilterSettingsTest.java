/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.model.MutationResult;
import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.values.OptionGroupValue;
import combatant.client.config.values.OptionGroupValue.OptionChange;
import combatant.client.config.values.OptionGroupValue.OptionHandle;
import combatant.client.config.values.OptionGroupValue.OptionSection;
import combatant.client.config.values.TargetFilterFlag;
import combatant.client.config.values.TargetFilterValue;
import combatant.client.features.module.modules.combat.AutoAttack;
import combatant.client.features.module.modules.combat.KillAura;
import combatant.client.features.module.modules.visuals.WorldTweaks;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static combatant.client.config.values.TargetFilterFlag.*;
import static org.junit.jupiter.api.Assertions.*;

class TargetFilterSettingsTest {

    private static OptionSection section(TargetFilterValue value, TargetFilterFlag.Section wanted) {
        return value.sections().stream()
                .filter(section -> section.key().equals(wanted.key()))
                .findFirst().orElseThrow();
    }

    private static List<TargetFilterFlag> visibleFlags(TargetFilterValue value, OptionSection section) {
        List<TargetFilterFlag> visible = new ArrayList<>();
        for (TargetFilterFlag flag : TargetFilterFlag.values()) {
            if (section.options().contains(value.option(flag)) && value.option(flag).visible()) {
                visible.add(flag);
            }
        }
        return visible;
    }

    private static OptionHandle handle(TargetFilterValue value, TargetFilterFlag flag) {
        return value.option(flag);
    }

    @Test
    void sectionsSharePersistenceAndHonorVisibilityTransitions() {
        TargetFilterValue value = TargetFilterValue.builder("autoattack_toggles", false)
                .defaultTo(PLAYERS_ONLY, false)
                .build();
        assertEquals(List.of("", "players", "mobs", "marked"),
                value.sections().stream().map(OptionSection::key).toList());
        assertEquals(TargetFilterFlag.Section.values().length, value.sections().size());
        Set<String> seen = new HashSet<>();
        for (OptionSection section : value.sections()) {
            TargetFilterFlag.Section expected = TargetFilterFlag.Section.values()[value.sections().indexOf(section)];
            assertEquals(expected.flags().stream().map(TargetFilterFlag::settingId).toList(),
                    section.options().stream().map(OptionHandle::id).toList());
            assertTrue(seen.addAll(section.options().stream().map(OptionHandle::id).toList()),
                    "sections must not duplicate members");
        }
        assertEquals(TargetFilterFlag.values().length, seen.size());
        for (TargetFilterFlag flag : TargetFilterFlag.values()) {
            assertSame(handle(value, flag), value.options().get(flag.ordinal()));
        }

        OptionSection general = section(value, TargetFilterFlag.Section.GENERAL);
        OptionSection players = section(value, TargetFilterFlag.Section.PLAYERS);
        OptionSection mobs = section(value, TargetFilterFlag.Section.MOBS);
        assertTrue(handle(value, PLAYERS_ONLY).visible());
        assertTrue(handle(value, MOBS_ONLY).visible());
        assertFalse(handle(value, ONLY_STAFF).visible());
        assertTrue(handle(value, IGNORE_STAFF).visible());

        assertTrue(value.set(ONLY_STAFF, true).isApplied());
        assertFalse(handle(value, IGNORE_STAFF).visible());
        assertTrue(handle(value, ONLY_STAFF).visible());
        assertTrue(players.visible());

        assertTrue(value.set(PLAYERS_ONLY, true).isApplied());
        assertFalse(handle(value, MOBS_ONLY).visible());
        assertFalse(mobs.visible());
        assertFalse(handle(value, IGNORE_FRIENDS).visible());
        assertTrue(value.sectionVisible(TargetFilterFlag.Section.PLAYERS));

        assertTrue(value.set(PLAYERS_ONLY, false).isApplied());
        assertTrue(mobs.visible());
        assertTrue(general.visible());
    }

    @Test
    void playerSelectionTransitionsMatchTheModel() {
        TargetFilterValue value = TargetFilterValue.builder("targets", false)
                .defaultTo(PLAYERS_ONLY, false)
                .build();
        OptionSection players = section(value, TargetFilterFlag.Section.PLAYERS);
        assertFalse(handle(value, ONLY_FRIENDS).visible());
        assertTrue(handle(value, IGNORE_FRIENDS).visible());
        assertTrue(value.set(IGNORE_FRIENDS, false).isApplied());
        assertTrue(handle(value, ONLY_FRIENDS).visible());
        assertTrue(value.set(ONLY_FRIENDS, true).isApplied());
        for (TargetFilterFlag key : List.of(IGNORE_FRIENDS, IGNORE_STAFF, IGNORE_ENEMIES,
                IGNORE_TEAMMATES, IGNORE_OTHER_PLAYERS)) {
            assertFalse(handle(value, key).visible(), key.settingId());
        }
        assertTrue(value.get(ONLY_FRIENDS));
        assertTrue(value.set(ONLY_STAFF, true).isApplied());
        assertTrue(value.set(ONLY_ENEMIES, true).isApplied());
        assertTrue(value.get(ONLY_FRIENDS) && value.get(ONLY_STAFF) && value.get(ONLY_ENEMIES));

        assertTrue(value.set(PLAYERS_ENABLED, false).isApplied());
        assertEquals(List.of(PLAYERS_ENABLED), visibleFlags(value, players));
        assertTrue(value.set(PLAYERS_ENABLED, true).isApplied());
        assertTrue(handle(value, ONLY_FRIENDS).visible());
        assertFalse(handle(value, IGNORE_FRIENDS).visible());
    }

    @Test
    void conflictingImportedFlagsRemainResolvable() {
        TargetFilterValue value = new TargetFilterValue("targets", false);
        for (TargetFilterFlag[] pair : List.of(
                new TargetFilterFlag[]{ONLY_NAKED, IGNORE_NAKED},
                new TargetFilterFlag[]{ONLY_MARKED, IGNORE_MARKED})) {
            assertTrue(value.set(pair[1], true).isApplied());
            assertFalse(handle(value, pair[0]).visible());
            assertTrue(value.set(pair[0], true).isApplied(),
                    "direct writes must not be blocked by visibility alone");
            assertTrue(value.configured(pair[0]));
            assertTrue(value.configured(pair[1]));
            assertTrue(handle(value, pair[0]).visible());
            assertFalse(handle(value, pair[1]).visible());
            assertTrue(value.set(pair[0], false).isApplied());
            assertTrue(handle(value, pair[1]).visible());
            assertFalse(handle(value, pair[0]).visible());
            assertTrue(value.set(pair[1], false).isApplied());
        }

        TargetFilterValue imported = new TargetFilterValue("targets", false);
        imported.fromJson(Map.of(
                "only_naked", true, "ignore_naked", true,
                "only_marked", true, "ignore_entities", true));
        assertTrue(imported.get(ONLY_NAKED) && imported.get(IGNORE_NAKED));
        assertTrue(imported.get(ONLY_MARKED) && imported.get(IGNORE_MARKED));
        assertTrue(imported.optionVisible(ONLY_NAKED));
        assertFalse(imported.optionVisible(IGNORE_NAKED));
        assertTrue(imported.set(ONLY_NAKED, false).isApplied());
        assertTrue(imported.optionVisible(IGNORE_NAKED));
    }

    @Test
    void fixedPlayersOnlyDistinguishesIntentFromEffectiveStateAndProhibitsWrites() {
        TargetFilterValue value = TargetFilterValue.builder("autoWebTargets", true)
                .defaultTo(PLAYERS_ONLY, false)
                .defaultTo(MOBS_ONLY, true)
                .build();
        assertFalse(value.configured(PLAYERS_ONLY));
        assertTrue(value.get(PLAYERS_ONLY));
        assertTrue(value.configured(MOBS_ONLY));
        assertFalse(value.get(MOBS_ONLY));
        assertNotNull(handle(value, PLAYERS_ONLY).disabledReason());
        assertNotNull(handle(value, MOBS_ONLY).disabledReason());
        assertFalse(handle(value, PLAYERS_ONLY).writable());
        assertFalse(handle(value, MOBS_ONLY).writable());

        MutationResult playersWrite = value.set(PLAYERS_ONLY, false);
        MutationResult mobsWrite = value.set(MOBS_ONLY, true);
        assertEquals(MutationResult.Outcome.PROHIBITED, playersWrite.outcome());
        assertEquals(MutationResult.Outcome.PROHIBITED, mobsWrite.outcome());
        assertEquals("target_filters.fixed_players", playersWrite.reason().code());
        assertEquals("target_filters.fixed_players", mobsWrite.reason().code());
        MutationResult bulk = value.applySelection(List.of(
                new OptionChange(handle(value, PLAYERS_ONLY), false),
                new OptionChange(handle(value, MOBS_ONLY), true)));
        assertEquals(MutationResult.Outcome.PROHIBITED, bulk.outcome());
        assertFalse(value.configured(PLAYERS_ONLY));
        assertTrue(value.configured(MOBS_ONLY));

        assertTrue(value.set(VISIBLE_ONLY, true).isApplied());
        assertFalse(value.configured(PLAYERS_ONLY));
        assertTrue(value.configured(MOBS_ONLY));
        assertTrue(value.get(PLAYERS_ONLY));
        assertFalse(value.get(MOBS_ONLY));
        assertFalse(value.sectionVisible(TargetFilterFlag.Section.MOBS));
        assertFalse(value.optionVisible(PLAYERS_ONLY));
        assertFalse(value.optionVisible(MOBS_ONLY));

        TargetFilterValue reloaded = new TargetFilterValue("autoWebTargets", true);
        reloaded.fromJson(value.toJson());
        assertFalse(reloaded.configured(PLAYERS_ONLY));
        assertTrue(reloaded.configured(MOBS_ONLY));
        assertTrue(reloaded.get(PLAYERS_ONLY));
        assertFalse(reloaded.get(MOBS_ONLY));
        assertTrue(reloaded.configured(VISIBLE_ONLY));
    }

    @Test
    void groupAndMemberNotificationsPublishOncePerAcceptedChange() throws Exception {
        TargetFilterValue value = new TargetFilterValue("targets", true);
        List<Long> revisions = new ArrayList<>();
        List<List<TargetFilterValue.State>> states = new ArrayList<>();
        try (AutoCloseable ignored = value.subscribe(rev -> {
            revisions.add(rev);
            states.add(value.get().states());
        })) {
            assertTrue(value.set(ONLY_STAFF, true).isApplied());
            assertEquals(List.of(1L), revisions);
            assertEquals(MutationResult.Outcome.UNCHANGED, value.set(ONLY_STAFF, true).outcome());
            assertEquals(1, revisions.size());

            MutationResult batch = value.applyChanges(List.of(
                    new TargetFilterValue.Change(VISIBLE_ONLY, true),
                    new TargetFilterValue.Change(IGNORE_INVISIBLE, true)));
            assertTrue(batch.isApplied());
            assertEquals(List.of(1L, 2L), revisions);
            assertTrue(value.get(VISIBLE_ONLY));

            int beforeRejected = revisions.size();
            MutationResult rejected = value.applyChanges(List.of(
                    new TargetFilterValue.Change(VISIBLE_ONLY, false),
                    new TargetFilterValue.Change(PLAYERS_ONLY, false),
                    new TargetFilterValue.Change(MOBS_ONLY, true)));
            assertEquals(MutationResult.Outcome.PROHIBITED, rejected.outcome());
            assertTrue(value.get(VISIBLE_ONLY), "partial batch must not commit");
            assertEquals(beforeRejected, revisions.size());

            MutationResult duplicate = value.applyChanges(List.of(
                    new TargetFilterValue.Change(VISIBLE_ONLY, false),
                    new TargetFilterValue.Change(VISIBLE_ONLY, true)));
            assertEquals(MutationResult.Outcome.INVALID, duplicate.outcome());
            assertEquals(beforeRejected, revisions.size());

            TargetFilterValue foreign = new TargetFilterValue("other", false);
            MutationResult invalidHandle = value.applySelection(List.of(
                    new OptionChange(foreign.option(VISIBLE_ONLY), false)));
            assertEquals(MutationResult.Outcome.INVALID, invalidHandle.outcome());
            assertEquals(beforeRejected, revisions.size());

            assertEquals(MutationResult.Outcome.INVALID,
                    value.applySelection(List.of(new OptionChange(null, true))).outcome());
            assertEquals(beforeRejected, revisions.size());

            assertTrue(value.set(ONLY_STAFF, false).isApplied());
            assertEquals(beforeRejected + 1, revisions.size());
            assertTrue(revisions.equals(List.of(1L, 2L, 3L)));
            assertEquals(states.size(), revisions.size());
        }
    }

    @Test
    void invalidPersistedMemberIdsAreIgnoredAndInvalidTypesRejected() {
        TargetFilterValue value = TargetFilterValue.builder("targets", false)
                .defaultTo(VISIBLE_ONLY, false)
                .build();
        assertEquals(combatant.client.config.model.LoadResult.Status.UNCHANGED,
                value.fromJson(Map.of("nonexistent_flag", true)).status());
        assertFalse(value.configured(VISIBLE_ONLY));

        combatant.client.config.model.LoadResult invalidType = value.fromJson(Map.of("visible_only", "yes"));
        assertEquals(combatant.client.config.model.LoadResult.Status.INVALID, invalidType.status());
        assertEquals("value.invalid_member", invalidType.reason().code());
        assertEquals(List.of("targets", "visible_only"), invalidType.reason().args());
        assertFalse(value.configured(VISIBLE_ONLY));

        assertTrue(value.set(VISIBLE_ONLY, true).isApplied());
        assertEquals(combatant.client.config.model.LoadResult.Status.IGNORED,
                value.fromJson("not-an-object").status());
    }

    @Test
    void realModuleDeclarationsUseTypedFilterSections() {
        KillAura killAura = new KillAura();
        TargetFilterValue auraFilters = assertInstanceOf(TargetFilterValue.class,
                killAura.getConfigValue("killaura_toggles"));
        assertEquals(4, auraFilters.sections().size());
        assertEquals(4, auraFilters.sections().getFirst().options().size());
        assertTrue(handle(auraFilters, PLAYERS_ONLY).visible());
        assertTrue(handle(auraFilters, MOBS_ONLY).visible());

        AutoAttack triggerBot = new AutoAttack();
        TargetFilterValue triggerFilters = assertInstanceOf(TargetFilterValue.class,
                triggerBot.getConfigValue("autoattack_toggles"));
        assertEquals(4, triggerFilters.sections().size());
        assertFalse(handle(triggerFilters, ONLY_FRIENDS).visible());
        assertTrue(triggerFilters.set(ONLY_FRIENDS, true).isApplied());
        assertFalse(handle(triggerFilters, IGNORE_FRIENDS).visible());

        WorldTweaks worldTweaks = new WorldTweaks();
        BooleanGroupValue liquids = assertInstanceOf(BooleanGroupValue.class,
                worldTweaks.getConfigValue("noFogLiquids"));
        List<BooleanGroupValue.Member> members = liquids.members();
        assertEquals(List.of("Water", "Lava", "Powder snow"),
                members.stream().map(BooleanGroupValue.Member::settingId).toList());
        assertTrue(liquids.get(members.get(0)));
        assertTrue(liquids.set(members.get(0), false).isApplied());
        assertFalse(liquids.get(members.get(0)));
    }
}
