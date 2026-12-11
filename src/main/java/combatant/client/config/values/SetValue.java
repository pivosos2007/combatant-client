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
 * Insertion-ordered string set configuration value.
 *
 * <p>{@link #get()} returns an unmodifiable view; all mutations must go through
 * {@link #set(Set)}, {@link #add(String)}, {@link #remove(String)}, or {@link #clear()}
 * so observers and revision counters remain consistent.
 */
public class SetValue extends ConfigValue<Set<String>> {

    public SetValue(String name) {
        super(name, new LinkedHashSet<>());
    }

    public SetValue(String name, Set<String> def) {
        super(name, copyOf(def));
    }

    private static LinkedHashSet<String> copyOf(Set<String> source) {
        LinkedHashSet<String> copy = new LinkedHashSet<>();
        if (source != null) {
            for (String s : source) {
                if (s != null) copy.add(s);
            }
        }
        return copy;
    }

    @Override
    public Set<String> get() {
        return Collections.unmodifiableSet(value);
    }

    @Override
    protected Set<String> normalizeValue(Set<String> candidate) {
        return copyOf(candidate);
    }

    public boolean add(String entry) {
        if (entry == null) return false;
        if (!value.add(entry)) return false;
        changed();
        return true;
    }

    public boolean remove(String entry) {
        if (entry == null) return false;
        if (!value.remove(entry)) return false;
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
        return new ArrayList<>(value);
    }

    @Override
    public void fromJson(Object json) {
        if (json instanceof List<?> list) {
            LinkedHashSet<String> copy = new LinkedHashSet<>();
            for (Object o : list) {
                if (o instanceof String s)
                    copy.add(s);
            }
            value = copy;
            changed();
        }
    }
}
