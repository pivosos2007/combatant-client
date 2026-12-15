/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.LoadResult;
import combatant.client.config.model.MutationResult;
import combatant.client.config.model.Reason;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Stores item IDs in {@code namespace:path} form.
 */
public class ItemIdSetValue extends ConfigValue<Set<String>> {

    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9/._-]+");

    public ItemIdSetValue(String name) {
        super(name, normalizedIds(null));
    }

    public ItemIdSetValue(String name, Set<String> def) {
        super(name, normalizedIds(def));
    }

    protected static LinkedHashSet normalizeCopy(Set source) {
        return new LinkedHashSet(normalizedIds(source));
    }

    protected static Set normalizedIds(Set source) {
        LinkedHashSet<String> copy = new LinkedHashSet<>();
        if (source != null) {
            for (Object element : source) {
                if (!(element instanceof String id)) continue;
                String normalized = normalizeStatic(id);
                if (normalized != null) copy.add(normalized);
            }
        }
        return Collections.unmodifiableSet(copy);
    }

    protected static String normalizeStatic(String s) {
        if (s == null || s.isBlank()) return null;
        s = s.trim().toLowerCase(Locale.ROOT);
        if (!s.contains(":")) s = "minecraft:" + s;
        return s;
    }

    @Override
    public MutationResult set(Set<String> v) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        var next = Collections.unmodifiableSet(normalizeCopy(v));
        if (sameOrder(value, next)) return MutationResult.unchanged();
        writeValue(next);
        String incident = changed();
        return incident != null
                ? MutationResult.failedAfterMutation(Reason.of("value.observer_failed", getName(), incident), incident)
                : MutationResult.applied();
    }

    @Override
    protected Set<String> normalizeValue(Set<String> candidate) {
        return normalizeCopy(candidate);
    }
    /** Returns the normalized resource ID, or null if its syntax is invalid. */
    public static String canonicalId(String raw) {
        String id = normalizeStatic(raw);
        return id != null && ID.matcher(id).matches() ? id : null;
    }

    protected static boolean sameOrder(Set<String> before, Set<String> after) {
        if (before.size() != after.size()) return false;
        var a = before.iterator();
        var b = after.iterator();
        while (a.hasNext()) {
            if (!a.next().equals(b.next())) return false;
        }
        return true;
    }

    /** The returned ordered snapshot is immutable and survives subsequent edits. */
    @Override
    public Set<String> get() {
        return value;
    }

    public boolean containsId(String id) {
        String key = normalizeStatic(id);
        return key != null && value.contains(key);
    }

    public boolean addId(String id) {
        String key = normalizeStatic(id);
        if (key == null || value.contains(key)) return false;
        var next = new LinkedHashSet<>(value);
        next.add(key);
        return set(next).isApplied();
    }

    public boolean removeId(String id) {
        String key = normalizeStatic(id);
        if (key == null || !value.contains(key)) return false;
        var next = new LinkedHashSet<>(value);
        next.remove(key);
        return set(next).isApplied();
    }

    @Override
    public Object toJson() {
        return new java.util.ArrayList<>(value);
    }

    @Override
    public LoadResult fromJson(Object json) {
        checkOwnerThread();
        if (disposed()) return LoadResult.failed(combatant.client.config.model.Reason.of("value.disposed", getName()), null);
        if (!combatant.client.config.model.SettingFailure.canRun(this)) {
            var reason = combatant.client.config.model.SettingFailure.healthReason(this);
            return LoadResult.failed(reason != null ? reason : combatant.client.config.model.Reason.of("value.unhealthy", getName()), null);
        }
        if (!(json instanceof List<?> list)) {
            return LoadResult.ignored();
        }
        LinkedHashSet<String> copy = new LinkedHashSet<>();
        for (Object o : list) {
            if (o instanceof String s) {
                String norm = normalizeStatic(s);
                if (norm != null) copy.add(norm);
            }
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
