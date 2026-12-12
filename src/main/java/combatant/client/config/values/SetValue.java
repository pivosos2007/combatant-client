/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Stores distinct strings in insertion order. Native model reads return an immutable snapshot
 * that remains valid after subsequent mutations. Strings retain their exact contents.
 */
public class SetValue extends ConfigValue<Set<String>> {

    public SetValue(String name) {
        this(name, null);
    }

    public SetValue(String name, Set<String> def) {
        super(name, Collections.unmodifiableSet(copyEntries(def)));
    }

    private static LinkedHashSet<String> copyEntries(Set<String> source) {
        var copy = new LinkedHashSet<String>();
        if (source != null) {
            for (String entry : source) {
                if (entry != null) copy.add(entry);
            }
        }
        return copy;
    }

    /** External adapters may override the storage contract and are not revision-fenced native models. */
    public final boolean supportsAtomicUiEdits() {
        return getClass() == SetValue.class;
    }

    @Override
    public void set(Set<String> v) {
        if (v == value) return;
        publish(copyEntries(v));
    }

    /** Adds one exact string to the native model; null and existing entries are no-ops. */
    public final boolean addEntry(String entry) {
        requireNativeModel();
        if (entry == null || value.contains(entry)) return false;
        var next = new LinkedHashSet<>(value);
        next.add(entry);
        publish(next);
        return true;
    }

    /** Removes one exact string from the native model without changing the order of survivors. */
    public final boolean removeEntry(String entry) {
        requireNativeModel();
        if (entry == null || !value.contains(entry)) return false;
        var next = new LinkedHashSet<>(value);
        next.remove(entry);
        publish(next);
        return true;
    }

    private void requireNativeModel() {
        if (!supportsAtomicUiEdits()) throw new UnsupportedOperationException("External string set authority");
    }

    /** Takes ownership of a detached candidate before notifying synchronous observers. */
    private void publish(LinkedHashSet<String> next) {
        if (sameOrder(value, next)) return;
        value = Collections.unmodifiableSet(next);
        changed();
    }

    private static boolean sameOrder(Set<String> before, Set<String> after) {
        if (before.size() != after.size()) return false;
        var left = before.iterator();
        var right = after.iterator();
        while (left.hasNext()) {
            if (!left.next().equals(right.next())) return false;
        }
        return true;
    }

    @Override
    public Object toJson() {
        return new ArrayList<>(value);
    }

    @Override
    public void fromJson(Object json) {
        if (json instanceof List<?> list) {
            var copy = new LinkedHashSet<String>();
            for (Object entry : list) {
                if (entry instanceof String text) copy.add(text);
            }
            set(copy);
        }
    }
}
