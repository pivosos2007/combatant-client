/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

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
    public void set(Set<String> v) {
        LinkedHashSet<String> next = v == null ? new LinkedHashSet<>() : new LinkedHashSet<>(v);
        if (value.equals(next)) return;
        value = next;
        changed();
    }

    @Override
    public Object toJson() {
        return new ArrayList<>(value); // JSON array
    }

    @Override
    public void fromJson(Object json) {
        if (json instanceof List<?> list) {
            LinkedHashSet<String> copy = new LinkedHashSet<>();
            for (Object o : list) {
                if (o instanceof String s)
                    copy.add(s);
            }
            if (!value.equals(copy)) {
                value = copy;
                changed();
            }
        }
    }
}
