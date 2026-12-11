/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.util.logging.DebugLog;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Stores item or registry IDs in normalized {@code namespace:path} form.
 *
 * <p>{@link #get()} returns an unmodifiable view; all mutations must go through
 * {@link #set(Set)}, {@link #add(String)}, {@link #remove(String)}, or {@link #clear()}.
 */
public class ItemIdSetValue extends ConfigValue<Set<String>> {

    public ItemIdSetValue(String name) {
        super(name, new LinkedHashSet<>());
    }

    public ItemIdSetValue(String name, Set<String> def) {
        super(name, normalizeCopy(def));
    }

    private static LinkedHashSet<String> normalizeCopy(Set<String> source) {
        LinkedHashSet<String> copy = new LinkedHashSet<>();
        if (source == null) return copy;

        for (String s : source) {
            String norm = normalizeStatic(s);
            if (norm != null) copy.add(norm);
        }
        return copy;
    }

    protected static String normalizeStatic(String s) {
        if (s == null || s.isBlank()) return null;
        s = s.trim().toLowerCase();
        if (!s.contains(":")) s = "minecraft:" + s;
        return s;
    }

    @Override
    public Set<String> get() {
        return Collections.unmodifiableSet(value);
    }

    @Override
    protected Set<String> normalizeValue(Set<String> candidate) {
        return normalizeCopy(candidate);
    }

    @Override
    public void set(Set<String> v) {
        super.set(v);
        log("set()", value);
    }

    public boolean add(String id) {
        String norm = normalizeStatic(id);
        if (norm == null || !value.add(norm)) return false;
        changed();
        return true;
    }

    public boolean remove(String id) {
        String norm = normalizeStatic(id);
        if (norm == null || !value.remove(norm)) return false;
        changed();
        return true;
    }

    public boolean clear() {
        if (value.isEmpty()) return false;
        value.clear();
        changed();
        return true;
    }

    @Override
    public Object toJson() {
        log("toJson()", value);
        return new java.util.ArrayList<>(value);
    }

    @Override
    public void fromJson(Object json) {
        if (json instanceof List<?> list) {
            LinkedHashSet<String> copy = new LinkedHashSet<>();
            for (Object o : list) {
                if (o instanceof String s) {
                    String norm = normalizeStatic(s);
                    if (norm != null) copy.add(norm);
                }
            }
            value = copy;
            changed();
            log("fromJson()", value);
        }
    }

    private void log(String stage, Set<String> data) {
        DebugLog.config("[ItemIdSetValue %s] %s -> %s", getName(), stage, data);
    }
}
