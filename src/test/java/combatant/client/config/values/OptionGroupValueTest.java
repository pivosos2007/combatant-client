/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.MutationPolicy;
import combatant.client.config.MutationResult;
import combatant.client.config.common.impl.TargetFilters;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static combatant.client.config.common.impl.TargetFilters.*;
import static org.junit.jupiter.api.Assertions.*;

class OptionGroupValueTest {

    @Test
    void snapshotIsUnmodifiableUnknownKeysRejectedAndNotificationsConsistent() {
        Map<String, Boolean> defaults = new LinkedHashMap<>();
        defaults.put("alpha", true);
        defaults.put("beta", false);
        OptionGroupValue group = new OptionGroupValue("test_group", defaults);

        AtomicInteger notifications = new AtomicInteger();
        group.subscribe(rev -> notifications.incrementAndGet());

        assertThrows(UnsupportedOperationException.class, () -> group.snapshot().put("gamma", true));
        assertThrows(UnsupportedOperationException.class, () -> group.get().put("gamma", true));

        MutationResult unknown = group.set("unknown", true, MutationPolicy.INTERACTIVE);
        assertEquals(MutationResult.Status.INVALID, unknown.status());
        assertFalse(group.containsOption("unknown"));
        assertEquals(0, notifications.get());

        MutationResult unchanged = group.set("alpha", true, MutationPolicy.INTERACTIVE);
        assertEquals(MutationResult.Status.UNCHANGED, unchanged.status());
        assertEquals(0, notifications.get());

        MutationResult applied = group.set("beta", true, MutationPolicy.INTERACTIVE);
        assertEquals(MutationResult.Status.APPLIED, applied.status());
        assertTrue(group.get("beta"));
        assertEquals(1, notifications.get());

        group.fromJson(Map.of("alpha", false, "beta", false, "ignored_unknown", true));
        assertFalse(group.get("alpha"));
        assertFalse(group.get("beta"));
        assertFalse(group.containsOption("ignored_unknown"));
        assertEquals(2, notifications.get());

        // Same JSON again must not emit a redundant notification
        group.fromJson(Map.of("alpha", false, "beta", false));
        assertEquals(2, notifications.get());
    }

    @Test
    void dynamicGroupSyncsKeysAndPublishesChangesOnlyOnDiff() {
        OptionGroupValue dynamic = OptionGroupValue.dynamic("actions", key -> key.indexOf(':') > 0);
        AtomicInteger notifications = new AtomicInteger();
        dynamic.subscribe(rev -> notifications.incrementAndGet());

        dynamic.syncOptions(Set.of("combat:pearl", "combat:gapple"), true);
        assertEquals(1, notifications.get());
        assertTrue(dynamic.get("combat:pearl"));
        assertTrue(dynamic.get("combat:gapple"));

        dynamic.syncOptions(Set.of("combat:pearl", "combat:gapple"), true);
        assertEquals(1, notifications.get());

        assertEquals(MutationResult.Status.INVALID,
                dynamic.set("invalid_without_colon", true, MutationPolicy.INTERNAL).status());
        assertEquals(1, notifications.get());
    }

    @Test
    void oldProfilesRetainExclusionsAndGainEnabledSections() {
        OptionGroupValue value = TargetFilters.value("killaura_toggles", Map.of(PLAYERS_ONLY, false), false);
        value.fromJson(Map.of(IGNORE_FRIENDS, false, IGNORE_STAFF, true, IGNORE_MARKED, true));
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
        OptionGroupValue source = TargetFilters.value("targets", Map.of(), false);
        source.set(PLAYERS_ENABLED, false);
        source.set(ONLY_FRIENDS, true);
        source.set(ONLY_ENEMIES, true);
        source.set(ONLY_HOSTILE, true);
        source.set(IGNORE_MARKED, true);
        OptionGroupValue loaded = TargetFilters.value("targets", Map.of(), false);
        loaded.fromJson(source.toJson());
        assertEquals(source.toJson(), loaded.toJson());
    }

    @Test
    void playerOnlyModulesPreserveConfiguredIntentWhileEnforcingEffectiveState() {
        OptionGroupValue value = TargetFilters.value("autoWebTargets", Map.of(), true);
        value.fromJson(Map.of(PLAYERS_ONLY, false, MOBS_ONLY, true));
        assertFalse(value.configured(PLAYERS_ONLY));
        assertTrue(value.configured(MOBS_ONLY));
        assertTrue(value.get(PLAYERS_ONLY));
        assertFalse(value.get(MOBS_ONLY));
        assertFalse(sectionVisible(Section.MOBS, value::get, true));
        assertFalse(optionVisible(Section.GENERAL, PLAYERS_ONLY, value::get, true));
        assertFalse(optionVisible(Section.GENERAL, MOBS_ONLY, value::get, true));
        assertEquals(List.of(VISIBLE_ONLY, IGNORE_INVISIBLE),
                TargetFilters.sections("targets", value, true).definitions().getFirst().visibleOptionIds());
    }
}
