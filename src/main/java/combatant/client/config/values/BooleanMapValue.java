/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.LoadResult;
import combatant.client.config.model.MutationResult;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

public class BooleanMapValue extends ConfigValue<Map<String, Boolean>> {

    private final Map<String, Boolean> defaults = new LinkedHashMap<>();
    private Map<String, String> legacyKeys = Map.of();

    public BooleanMapValue(String name, Map<String, Boolean> defaults) {
        super(name, new LinkedHashMap<>());
        this.defaults.putAll(defaults);
        value.putAll(defaults);
    }

    public BooleanMapValue legacyKeys(Map<String, String> keys) {
        if (!defaults.keySet().containsAll(keys.keySet())) {
            throw new IllegalArgumentException("Unknown group option");
        }
        legacyKeys = Map.copyOf(keys);
        return this;
    }

    public boolean hasLegacyKey(String key) {
        return legacyKeys.containsValue(key);
    }

    /** Returns null when no legacy boolean exists. The current grouped key takes precedence at the caller. */
    public Map<String, Boolean> migrateLegacy(Function<String, Object> lookup) {
        Map<String, Boolean> migrated = new LinkedHashMap<>();
        legacyKeys.forEach((option, key) -> {
            if (lookup.apply(key) instanceof Boolean enabled) migrated.put(option, enabled);
        });
        return migrated.isEmpty() ? null : migrated;
    }

    public Map<String, Boolean> getAll() {
        return value;
    }

    public boolean get(String key) {
        return value.getOrDefault(key, false);
    }

    public MutationResult set(String key, boolean val) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        Boolean previous = value.put(key, val);
        if (!Boolean.valueOf(val).equals(previous)) {
            changed();
            return MutationResult.applied();
        }
        return MutationResult.unchanged();
    }

    @Override
    public Object toJson() {
        return new LinkedHashMap<>(value);
    }

    @Override
    public LoadResult fromJson(Object json) {
        if (!(json instanceof Map<?, ?> map)) return LoadResult.ignored();
        LinkedHashMap<String, Boolean> next = new LinkedHashMap<>(defaults);
        for (var entry : map.entrySet()) {
            if (entry.getKey() instanceof String key &&
                    entry.getValue() instanceof Boolean b &&
                    defaults.containsKey(key)) {
                next.put(key, b);
            }
        }
        if (value.equals(next)) return LoadResult.unchanged();
        value.clear();
        value.putAll(next);
        changed();
        return LoadResult.applied();
    }

    @Override
    public String toDisplay() {
        return value.toString();
    }
}
