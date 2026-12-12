/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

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

    protected static Set<String> normalizedIds(Set<String> source) {
        LinkedHashSet<String> copy = new LinkedHashSet<>();
        if (source != null) {
            for (String id : source) {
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

    @Override
    public void set(Set<String> v) {
        if (v == value) return;
        Set<String> next = normalizedIds(v);
        if (sameOrder(value, next)) return;
        value = next;
        changed();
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
        set(next);
        return true;
    }

    public boolean removeId(String id) {
        String key = normalizeStatic(id);
        if (key == null || !value.contains(key)) return false;
        var next = new LinkedHashSet<>(value);
        next.remove(key);
        set(next);
        return true;
    }

    @Override
    public Object toJson() {
        return new java.util.ArrayList<>(value);
    }

    @Override
    public void fromJson(Object json) {
        if (json instanceof List<?> list) {
            LinkedHashSet<String> copy = new LinkedHashSet<>();
            for (Object o : list) {
                if (o instanceof String s) copy.add(s);
            }
            set(copy);
        }
    }
}
