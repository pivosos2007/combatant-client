/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.LoadResult;
import combatant.client.config.model.Reason;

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
    protected Set<String> normalizeValue(Set<String> candidate) {
        if (candidate == null) return Collections.unmodifiableSet(new LinkedHashSet<>());
        return Collections.unmodifiableSet(validatedEntries(candidate));
    }

    @Override
    protected boolean matchesCurrentValue(Set<String> current, Set<String> next) {
        return sameOrder(current, next);
    }

    private static LinkedHashSet<String> validatedEntries(Set<?> source) {
        var copy = new LinkedHashSet<String>();
        for (Object element : source) {
            if (!(element instanceof String entry)) {
                throw new IllegalArgumentException("Text-list entries must be strings");
            }
            copy.add(entry);
        }
        return copy;
    }

    /** Adds one exact string to the native model; null and existing entries are no-ops. */
    public final boolean addEntry(String entry) {
        requireNativeModel();
        if (entry == null || value.contains(entry)) return false;
        var next = new LinkedHashSet(value);
        next.add(entry);
        return set(next).isApplied();
    }

    /** Removes one exact string from the native model without changing the order of survivors. */
    public final boolean removeEntry(String entry) {
        requireNativeModel();
        if (entry == null || !value.contains(entry)) return false;
        var next = new LinkedHashSet(value);
        next.remove(entry);
        return set(next).isApplied();
    }

    private void requireNativeModel() {
        if (!supportsAtomicUiEdits()) throw new UnsupportedOperationException("External string set authority");
    }

    private static boolean sameOrder(Set before, Set after) {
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
    public LoadResult fromJson(Object json) {
        if (!(json instanceof List<?> list)) return LoadResult.ignored();
        var next = new LinkedHashSet<String>();
        for (Object element : list) {
            if (!(element instanceof String entry)) {
                return LoadResult.invalid(Reason.of("value.invalid", getName(),
                        "entry " + String.valueOf(element)));
            }
            next.add(entry);
        }
        return applyLoaded(Collections.unmodifiableSet(next));
    }
}
