/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.LoadResult;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class SetValue extends ConfigValue<Set<String>> {

    public SetValue(String name) {
        super(name, new LinkedHashSet<>());
    }

    public SetValue(String name, Set<String> def) {
        super(name, new LinkedHashSet<>(def));
    }

    @Override
    protected Set<String> normalizeValue(Set<String> candidate) {
        return candidate == null ? new LinkedHashSet<>() : new LinkedHashSet<>(candidate);
    }

    @Override
    public Object toJson() {
        return new ArrayList<>(value); // JSON array
    }

    @Override
    public LoadResult fromJson(Object json) {
        if (!(json instanceof List<?> list)) return LoadResult.ignored();
        LinkedHashSet<String> copy = new LinkedHashSet<>();
        for (Object o : list) {
            if (o instanceof String s) copy.add(s);
        }
        return applyLoaded(copy);
    }
}
