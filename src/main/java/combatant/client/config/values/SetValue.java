/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.LoadResult;
import combatant.client.config.model.MutationResult;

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
        return Collections.unmodifiableSet(copyEntries(candidate));
    }

    /** Adds one exact string to the native model; null and existing entries are no-ops. */
    public final boolean addEntry(String entry) {
        requireNativeModel();
        if (entry == null || value.contains(entry)) return false;
        if (editGate() != null) return false;
        var next = new LinkedHashSet(value);
        next.add(entry);
        publish(next);
        return true;
    }

    /** Removes one exact string from the native model without changing the order of survivors. */
    public final boolean removeEntry(String entry) {
        requireNativeModel();
        if (entry == null || !value.contains(entry)) return false;
        if (editGate() != null) return false;
        var next = new LinkedHashSet(value);
        next.remove(entry);
        publish(next);
        return true;
    }

    private void requireNativeModel() {
        if (!supportsAtomicUiEdits()) throw new UnsupportedOperationException("External string set authority");
    }

    /** Takes ownership of a detached candidate before notifying synchronous observers. */
    private void publish(LinkedHashSet next) {
        if (sameOrder(value, next)) return;
        value = Collections.unmodifiableSet(next);
        changed();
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

    /** Order-sensitive replacement: a pure reorder is a change and publishes once. */
    @Override
    public MutationResult set(Set<String> candidate) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        var next = Collections.unmodifiableSet(copyEntries(candidate));
        if (sameOrder(value, next)) return MutationResult.unchanged();
        writeValue(next);
        String incident = changed();
        return incident != null
                ? MutationResult.failedAfterMutation(combatant.client.config.model.Reason.of("value.observer_failed", getName(), incident), incident)
                : MutationResult.applied();
    }

    @Override
    public Object toJson() {
        return new ArrayList<>(value);
    }

    @Override
    public LoadResult fromJson(Object json) {
        checkOwnerThread();
        if (disposed()) return LoadResult.failed(combatant.client.config.model.Reason.of("value.disposed", getName()), null);
        if (!combatant.client.config.model.SettingFailure.canRun(this)) {
            var reason = combatant.client.config.model.SettingFailure.healthReason(this);
            return LoadResult.failed(reason != null ? reason : combatant.client.config.model.Reason.of("value.unhealthy", getName()), null);
        }
        if (!(json instanceof List<?> list)) return LoadResult.ignored();
        LinkedHashSet<String> copy = new LinkedHashSet<>();
        for (Object o : list) {
            if (o instanceof String s) copy.add(s);
        }
        var next = Collections.unmodifiableSet(copy);
        if (sameOrder(value, next)) return LoadResult.unchanged();
        writeValue(next);
        String incident = notifyChanged();
        if (incident != null) {
            return LoadResult.failedAfterMutation(combatant.client.config.model.Reason.of("value.observer_failed", getName(), incident), incident);
        }
        return LoadResult.applied();
    }
}
