/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.values.TargetFilterValue;
import combatant.client.features.relations.CategoryType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static combatant.client.config.values.TargetFilters.*;
import static combatant.client.config.values.TargetFilterFlag.*;
import static org.junit.jupiter.api.Assertions.*;

class TargetFiltersTest {
    private static TargetFilterValue filters() {
        return TargetFilterValue.builder("targets", false).defaultTo(PLAYERS_ONLY, false).build();
    }

    private static boolean player(TargetFilterValue filters, CategoryType category, boolean naked) {
        return filters.accepts(true, category, naked, Disposition.FRIENDLY, false, false);
    }

    private static boolean mob(TargetFilterValue filters, Disposition disposition, boolean marked) {
        return filters.accepts(false, CategoryType.DEFAULT, false, disposition, marked, false);
    }

    @Test
    void everyPlayerSelectionCombinesAsUnionAndSupersedesHiddenExclusions() {
        List<TargetFilterFlag> only = List.of(ONLY_FRIENDS, ONLY_STAFF, ONLY_ENEMIES, ONLY_TEAMMATES, ONLY_OTHER_PLAYERS);
        List<TargetFilterFlag> ignore = List.of(IGNORE_FRIENDS, IGNORE_STAFF, IGNORE_ENEMIES, IGNORE_TEAMMATES, IGNORE_OTHER_PLAYERS);
        List<CategoryType> categories = List.of(CategoryType.FRIEND, CategoryType.STAFF, CategoryType.ENEMY,
                CategoryType.BEDWARS_SELF, CategoryType.DEFAULT);
        for (int selection = 0; selection < 32; selection++) {
            for (int exclusions = 0; exclusions < 32; exclusions++) {
                TargetFilterValue filters = filters();
                for (int i = 0; i < 5; i++) {
                    filters.set(only.get(i), (selection & (1 << i)) != 0);
                    filters.set(ignore.get(i), (exclusions & (1 << i)) != 0);
                }
                for (int i = 0; i < 5; i++) {
                    boolean expected = selection != 0 ? (selection & (1 << i)) != 0 : (exclusions & (1 << i)) == 0;
                    assertEquals(expected, player(filters, categories.get(i), false),
                            "selection=" + selection + ", exclusions=" + exclusions + ", category=" + categories.get(i));
                }
                assertEquals(player(filters, CategoryType.ENEMY, false), player(filters, CategoryType.BEDWARS_ENEMY, false));
                assertTrue(mob(filters, Disposition.HOSTILE, false));
                assertEquals(selection == 0, filters.optionVisible(IGNORE_FRIENDS));
            }
        }
    }

    @Test
    void mobSelectionsCombineAndMarkedExclusionsRemainIndependent() {
        List<TargetFilterFlag> only = List.of(ONLY_HOSTILE, ONLY_NEUTRAL, ONLY_FRIENDLY);
        List<TargetFilterFlag> ignore = List.of(IGNORE_HOSTILE, IGNORE_NEUTRAL, IGNORE_FRIENDLY);
        for (int selection = 0; selection < 8; selection++) {
            for (int exclusions = 0; exclusions < 8; exclusions++) {
                TargetFilterValue filters = filters();
                filters.set(IGNORE_MARKED, true);
                for (int i = 0; i < 3; i++) {
                    filters.set(only.get(i), (selection & (1 << i)) != 0);
                    filters.set(ignore.get(i), (exclusions & (1 << i)) != 0);
                }
                for (int i = 0; i < 3; i++) {
                    boolean expected = selection != 0 ? (selection & (1 << i)) != 0 : (exclusions & (1 << i)) == 0;
                    assertEquals(expected, mob(filters, Disposition.values()[i], false));
                    assertFalse(mob(filters, Disposition.values()[i], true));
                }
            }
        }
    }

    @Test
    void disablingSectionsRestoresTheirCandidatesWithoutResettingOptions() {
        TargetFilterValue filters = filters();
        filters.set(ONLY_STAFF, true);
        assertFalse(player(filters, CategoryType.FRIEND, false));
        filters.set(PLAYERS_ENABLED, false);
        assertTrue(player(filters, CategoryType.FRIEND, false));
        assertTrue(mob(filters, Disposition.NEUTRAL, false));
        assertFalse(filters.optionVisible(ONLY_STAFF));
        assertTrue(filters.optionVisible(PLAYERS_ENABLED));
        filters.set(PLAYERS_ENABLED, true);
        assertFalse(player(filters, CategoryType.FRIEND, false));
        assertTrue(player(filters, CategoryType.STAFF, false));

        filters.set(PLAYERS_ENABLED, false);
        filters.set(IGNORE_FRIENDLY, true);
        assertFalse(mob(filters, Disposition.FRIENDLY, false));
        filters.set(MOBS_ENABLED, false);
        assertTrue(mob(filters, Disposition.FRIENDLY, false));
        filters.set(IGNORE_MARKED, true);
        assertFalse(mob(filters, Disposition.FRIENDLY, true));
        filters.set(MARKED_ENABLED, false);
        assertTrue(mob(filters, Disposition.FRIENDLY, true));
    }

    @Test
    void armorMarkedAndInvisibleRulesIntersectWithCategorySelections() {
        TargetFilterValue filters = filters();
        filters.set(ONLY_FRIENDS, true);
        filters.set(IGNORE_NAKED, true);
        assertFalse(player(filters, CategoryType.FRIEND, true));
        filters.set(ONLY_NAKED, true);
        assertTrue(player(filters, CategoryType.FRIEND, true));
        assertFalse(player(filters, CategoryType.FRIEND, false));
        assertFalse(filters.optionVisible(IGNORE_NAKED));
        filters.set(IGNORE_MARKED, true);
        filters.set(ONLY_MARKED, true);
        assertFalse(player(filters, CategoryType.FRIEND, true));
        assertTrue(filters.accepts(true, CategoryType.FRIEND, true, Disposition.FRIENDLY, true, true));
        filters.set(IGNORE_INVISIBLE, true);
        assertFalse(filters.accepts(true, CategoryType.FRIEND, true, Disposition.FRIENDLY, true, true));
        assertFalse(filters.optionVisible(IGNORE_MARKED));
    }

    @Test
    void contradictoryLoadedScopesHaveDeterministicVisiblePrecedence() {
        TargetFilterValue filters = filters();
        filters.set(MOBS_ONLY, true);
        assertFalse(player(filters, CategoryType.DEFAULT, false));
        assertFalse(filters.sectionVisible(Section.PLAYERS));
        filters.set(ONLY_STAFF, true);
        assertFalse(player(filters, CategoryType.STAFF, false));
        assertTrue(mob(filters, Disposition.HOSTILE, false));
        filters.set(PLAYERS_ONLY, true);
        assertTrue(player(filters, CategoryType.STAFF, false));
        assertFalse(mob(filters, Disposition.HOSTILE, false));
        assertTrue(filters.sectionVisible(Section.PLAYERS));
        assertFalse(filters.sectionVisible(Section.MOBS));
        assertFalse(filters.optionVisible(MOBS_ONLY));
        assertTrue(filters.optionVisible(PLAYERS_ONLY));
    }

    @Test
    void playerAndMobCategoriesCanBeSelectedTogether() {
        TargetFilterValue filters = filters();
        filters.set(ONLY_ENEMIES, true);
        filters.set(ONLY_HOSTILE, true);
        filters.set(IGNORE_MARKED, true);
        assertTrue(player(filters, CategoryType.ENEMY, false));
        assertFalse(player(filters, CategoryType.DEFAULT, false));
        assertTrue(mob(filters, Disposition.HOSTILE, false));
        assertFalse(mob(filters, Disposition.HOSTILE, true));
        assertFalse(mob(filters, Disposition.FRIENDLY, false));
        assertTrue(filters.sectionVisible(Section.PLAYERS));
        assertTrue(filters.sectionVisible(Section.MOBS));
        filters.set(ONLY_ENEMIES, false);
        assertTrue(player(filters, CategoryType.ENEMY, false));
        assertTrue(mob(filters, Disposition.HOSTILE, false));
    }

    @Test
    void everyMobFilterCombinationLeavesPlayerDecisionsUnchanged() {
        List<TargetFilterFlag> mobKeys = Section.MOBS.flags();
        TargetFilterValue filters = filters();
        for (boolean playerFiltersEnabled : List.of(false, true)) {
            filters.set(PLAYERS_ENABLED, playerFiltersEnabled);
            for (boolean enemiesOnly : List.of(false, true)) {
                filters.set(ONLY_ENEMIES, enemiesOnly);
                for (CategoryType category : CategoryType.values()) {
                    for (boolean naked : List.of(false, true)) {
                        boolean expected = player(filters, category, naked);
                        for (int mask = 0; mask < (1 << mobKeys.size()); mask++) {
                            for (int bit = 0; bit < mobKeys.size(); bit++) {
                                filters.set(mobKeys.get(bit), (mask & (1 << bit)) != 0);
                            }
                            assertEquals(expected, player(filters, category, naked),
                                    "mob mask=" + mask + ", player category=" + category);
                        }
                    }
                }
            }
        }
    }

    @Test
    void playerAndMobSectionSelectionsDoNotLeakAcrossBranches() {
        TargetFilterValue filters = filters();
        assertTrue(filters.accepts(true, CategoryType.DEFAULT, false, Disposition.FRIENDLY, false, false));
        assertTrue(filters.accepts(false, CategoryType.DEFAULT, false, Disposition.HOSTILE, false, false));
        for (var flag : Section.MOBS.flags()) {
            if (flag == TargetFilterFlag.MOBS_ENABLED) continue;
            filters.set(flag, true);
        }
        assertTrue(filters.accepts(true, CategoryType.DEFAULT, false, Disposition.FRIENDLY, false, false));
        for (var flag : Section.PLAYERS.flags()) {
            if (flag == TargetFilterFlag.PLAYERS_ENABLED) continue;
            filters.set(flag, false);
        }
        filters.set(TargetFilterFlag.IGNORE_FRIENDLY, false);
        assertTrue(filters.accepts(false, CategoryType.DEFAULT, false, Disposition.FRIENDLY, false, false));
    }

}
