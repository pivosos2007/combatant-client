/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class ConfigProfileDiffAndChangeSetTest {

    private static ConfigProfileSnapshot snapshot(ConfigProfileType type, List<ConfigProfileEntry> entries) {
        return new ConfigProfileSnapshot(
                new ConfigProfileMeta("id", "Name", type, "me", 1L, 2L, 1),
                entries);
    }

    @Test
    void numericallyEquivalentTypesProduceNoDiffOrChangeSetChurn() {
        Map<String, Object> leftValues = new LinkedHashMap<>();
        leftValues.put("intLong", 5);
        leftValues.put("floatDouble", 1.5f);
        leftValues.put("nanVal", Double.NaN);
        leftValues.put("signedZero", -0.0d);
        leftValues.put("nestedList", List.of(10, 2.25f));
        leftValues.put("nestedMap", Map.of("k", 99));

        Map<String, Object> rightValues = new LinkedHashMap<>();
        rightValues.put("intLong", 5L);
        rightValues.put("floatDouble", 1.5d);
        rightValues.put("nanVal", Float.NaN);
        rightValues.put("signedZero", 0.0d);
        rightValues.put("nestedList", List.of(10L, 2.25d));
        rightValues.put("nestedMap", Map.of("k", (short) 99));

        List<ConfigProfileEntry> left = List.of(new ConfigProfileEntry("m:x", "X", leftValues));
        List<ConfigProfileEntry> right = List.of(new ConfigProfileEntry("m:x", "X", rightValues));

        ConfigProfileDiff diff = new ConfigProfileDiffEngine().compare(
                snapshot(ConfigProfileType.MODULES, left),
                snapshot(ConfigProfileType.MODULES, right));
        assertTrue(diff.isEmpty(), "Numerically equal values must not produce diff entries");
        assertFalse(ConfigProfileChangeSet.hasChanges(left, right));
    }

    @Test
    void detectsRealNumericDifferencesNaNTypeMismatchesAndThemeDeletions() {
        Map<String, Object> base = new LinkedHashMap<>();
        base.put("count", 5);
        base.put("nan", Double.NaN);
        base.put("textOrNum", 5);
        base.put("nested", Map.of("v", 1.0d));

        Map<String, Object> changed = new LinkedHashMap<>();
        changed.put("count", 6L);
        changed.put("nan", 0.0d);
        changed.put("textOrNum", "5");
        changed.put("nested", Map.of("v", 1.5d));

        List<ConfigProfileEntry> baseline = List.of(
                new ConfigProfileEntry("m:x", "X", base),
                new ConfigProfileEntry("theme:dark", "Dark", Map.of("accent", "#FFFFFF")));
        List<ConfigProfileEntry> current = List.of(
                new ConfigProfileEntry("m:x", "X", changed));

        ConfigProfileDiff diff = new ConfigProfileDiffEngine().compare(
                snapshot(ConfigProfileType.THEMES, baseline),
                snapshot(ConfigProfileType.THEMES, current));
        assertFalse(diff.isEmpty());
        assertEquals(2, diff.entries().size());
        assertEquals(4, diff.entries().get(0).values().size());
        assertEquals(ConfigProfileDiff.Kind.REMOVED, diff.entries().get(1).values().getFirst().kind());

        assertTrue(ConfigProfileChangeSet.hasChanges(baseline, current));
        List<ConfigProfileEntry> merged = ConfigProfileChangeSet.merge(baseline, baseline, current);
        assertEquals(1, merged.size());
        assertEquals(6L, merged.getFirst().values().get("count"));

        // Theme deletion alone triggers hasChanges and removes theme on merge.
        List<ConfigProfileEntry> onlyThemeRemoved = List.of(new ConfigProfileEntry("m:x", "X", base));
        assertTrue(ConfigProfileChangeSet.hasChanges(baseline, onlyThemeRemoved));
        assertEquals(1, ConfigProfileChangeSet.merge(baseline, baseline, onlyThemeRemoved).size());
    }
}
