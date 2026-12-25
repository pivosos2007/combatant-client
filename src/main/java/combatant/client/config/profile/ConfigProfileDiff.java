/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Describes differences from a current profile to a selected profile, grouped by owner.
 * This is a comparison result, not a mutation or an application plan.
 *
 * @param type the compared profile category; null defaults to {@link ConfigProfileType#MODULES}
 * @param entries the owner groups in comparison order; copied into an unmodifiable list, or empty for null
 */
public record ConfigProfileDiff(
        ConfigProfileType type,
        List<Entry> entries
) {
    public ConfigProfileDiff {
        if (type == null) type = ConfigProfileType.MODULES;
        List<Entry> copy = new ArrayList<>();
        if (entries != null) copy.addAll(entries);
        entries = Collections.unmodifiableList(copy);
    }

    /**
     * Returns whether there are no owner groups, rather than counting value differences.
     * @return true if the entry list is empty
     */
    public boolean isEmpty() {
        return entries.isEmpty();
    }

    /**
     * Counts all value differences across owner groups, including additions and removals.
     * @return the sum of the sizes of the per-owner value lists
     */
    public int valueChangeCount() {
        int count = 0;
        for (Entry entry : entries) count += entry.values().size();
        return count;
    }

    /** Direction of a key-level difference from the current to the selected profile. */
    public enum Kind {
        /** Present only in the selected profile. */
        ADDED,
        /** Present only in the current profile. */
        REMOVED,
        /** Present in both profiles but unequal according to the comparison. */
        CHANGED
    }

    /**
     * Groups value differences belonging to one profile owner.
     * @param ownerId the compared owner identity; null becomes empty
     * @param displayName the owner label; null or blank falls back to the owner identity
     * @param values the differences, shallow-copied into an unmodifiable list; null becomes empty
     */
    public record Entry(String ownerId, String displayName, List<Value> values) {
        public Entry {
            if (ownerId == null) ownerId = "";
            if (displayName == null || displayName.isBlank()) displayName = ownerId;
            List<Value> copy = new ArrayList<>();
            if (values != null) copy.addAll(values);
            values = Collections.unmodifiableList(copy);
        }
    }

    /**
     * A difference for one setting key. Values are retained by reference.
     * Use the kind, not a null value alone, to distinguish a missing key from a present null value.
     * @param key the compared setting key; null becomes empty
     * @param currentValue the value in the current profile, or null if absent
     * @param selectedValue the value in the selected profile, or null if absent
     * @param kind the direction of the difference; null defaults to {@link Kind#CHANGED}
     */
    public record Value(String key, Object currentValue, Object selectedValue, Kind kind) {
        public Value {
            if (key == null) key = "";
            if (kind == null) kind = Kind.CHANGED;
        }
    }
}
