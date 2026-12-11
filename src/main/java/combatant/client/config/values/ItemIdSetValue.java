/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.LoadResult;
import combatant.client.config.model.MutationResult;
import combatant.client.util.logging.DebugLog;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Stores item IDs in {@code namespace:path} form.
 */
public class ItemIdSetValue extends ConfigValue<Set<String>> {

    public ItemIdSetValue(String name) {
        super(name, new LinkedHashSet<>());
    }

    public ItemIdSetValue(String name, Set<String> def) {
        super(name, normalizeCopy(def));
    }

    protected static LinkedHashSet<String> normalizeCopy(Set<String> source) {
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
        s = s.trim().toLowerCase(Locale.ROOT);
        if (!s.contains(":")) s = "minecraft:" + s;
        return s;
    }

    @Override
    public MutationResult set(Set<String> v) {
        MutationResult result = super.set(v);
        log("set()", get());
        return result;
    }

    @Override
    protected Set<String> normalizeValue(Set<String> candidate) {
        return normalizeCopy(candidate);
    }

    private String normalize(String s) {
        return normalizeStatic(s);
    }

    @Override
    public Object toJson() {
        log("toJson()", value);
        return new java.util.ArrayList<>(value);
    }

    @Override
    public LoadResult fromJson(Object json) {
        if (!(json instanceof List<?> list)) {
            log("fromJson()", get());
            return LoadResult.ignored();
        }
        LinkedHashSet<String> copy = new LinkedHashSet<>();
        for (Object o : list) {
            if (o instanceof String s) {
                String norm = normalize(s);
                if (norm != null) copy.add(norm);
            }
        }
        LoadResult result = applyLoaded(copy);
        log("fromJson()", get());
        return result;
    }

    private void log(String stage, Set<String> data) {
        DebugLog.config("[ItemIdSetValue %s] %s -> %s", getName(), stage, data);
    }
}
