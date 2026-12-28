/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

import org.junit.jupiter.api.Test;

import java.math.BigInteger;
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
    void numericFastPathsPreserveExactIntegersAndCrossTypeDecimalSemantics() {
        assertTrue(ConfigProfileChangeSet.valuesEqual(1234567, 1234567L));
        assertFalse(ConfigProfileChangeSet.valuesEqual(Long.MAX_VALUE, Long.MAX_VALUE - 1));
        assertTrue(ConfigProfileChangeSet.valuesEqual(Long.MIN_VALUE, BigInteger.valueOf(Long.MIN_VALUE)));
        assertFalse(ConfigProfileChangeSet.valuesEqual(BigInteger.ONE.shiftLeft(64), 0L));
        assertTrue(ConfigProfileChangeSet.valuesEqual(-0.0f, 0.0f));
        assertTrue(ConfigProfileChangeSet.valuesEqual(Double.NaN, Double.NaN));
        assertFalse(ConfigProfileChangeSet.valuesEqual(Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY));
        assertTrue(ConfigProfileChangeSet.valuesEqual(0.1f, 0.1d));
        assertFalse(ConfigProfileChangeSet.valuesEqual(0.1d, Math.nextUp(0.1d)));
    }

    @Test
    void mergeCopiesOnlyChangedOwnersAndKeepsStoredOverridesAndMissingOwners() {
        var unchanged = new ConfigProfileEntry("keep", "Saved", Map.of("value", 999));
        var edited = new ConfigProfileEntry("edit", "Saved", Map.of("unknown", true, "unchanged", 7));
        var before = List.of(new ConfigProfileEntry("keep", "Keep", Map.of("value", 1)),
                new ConfigProfileEntry("edit", "Edit", Map.of("unchanged", 2, "changed", 3)),
                new ConfigProfileEntry("missing", "Missing", Map.of("value", 4, "other", 5)));
        var current = List.of(new ConfigProfileEntry("keep", "Keep", Map.of("value", 1L)),
                new ConfigProfileEntry("edit", "Edit", Map.of("unchanged", 2L, "changed", 6, "new", 8)),
                new ConfigProfileEntry("missing", "Missing", Map.of("value", 4, "other", 9)));
        var merged = ConfigProfileChangeSet.merge(List.of(unchanged, edited), before, current);
        assertSame(unchanged, merged.getFirst());
        assertEquals(Map.of("unknown", true, "unchanged", 7, "changed", 6, "new", 8), merged.get(1).values());
        assertEquals(current.get(2), merged.get(2));
        assertEquals(Map.of("unknown", true, "unchanged", 7), edited.values());
        assertTrue(ConfigProfileChangeSet.merge(List.of(), before, before).isEmpty());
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
