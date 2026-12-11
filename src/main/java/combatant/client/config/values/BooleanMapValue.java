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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Closed boolean selection. Members are the keys supplied at construction.
 * Reads expose a read-only view; unknown members are rejected before any write.
 */
public class BooleanMapValue extends ConfigValue<Map<String, Boolean>> {

    private final Map<String, Boolean> defaults = new LinkedHashMap<>();
    // The backing map instance never changes, so one wrapper serves every read without copying.
    private final Map<String, Boolean> readOnlyView = Collections.unmodifiableMap(value);
    private Map<String, String> legacyKeys = Map.of();

    public BooleanMapValue(String name, Map<String, Boolean> defaults) {
        super(name, new LinkedHashMap<>());
        if (defaults != null) this.defaults.putAll(defaults);
        value.putAll(this.defaults);
    }

    public BooleanMapValue legacyKeys(Map<String, String> keys) {
        if (keys == null) keys = Map.of();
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

    /** Read-only live view in declaration order: it reflects later mutations and rejects every write. */
    public Map<String, Boolean> getAll() {
        return readOnlyView;
    }

    public boolean contains(String key) {
        return key != null && value.containsKey(key);
    }

    public boolean get(String key) {
        Boolean stored = key == null ? null : value.get(key);
        return stored != null && stored;
    }

    public MutationResult set(String key, boolean val) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        if (key == null || !value.containsKey(key)) {
            return MutationResult.invalid(Reason.of("value.unknown_member", getName(), String.valueOf(key)));
        }
        if (Boolean.valueOf(val).equals(value.get(key))) return MutationResult.unchanged();
        value.put(key, val);
        changed();
        return MutationResult.applied();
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
            if (!(entry.getKey() instanceof String key) || !defaults.containsKey(key)) continue;
            if (!(entry.getValue() instanceof Boolean enabled)) {
                return LoadResult.invalid(Reason.of("value.invalid_member", getName(), key));
            }
            next.put(key, enabled);
        }
        return replaceMembers(next);
    }

    /** Replaces the member table. Subclasses with dynamic membership use this after building a validated map. */
    protected final LoadResult replaceMembers(Map<String, Boolean> next) {
        LinkedHashMap<String, Boolean> copy = new LinkedHashMap<>();
        if (next != null) {
            for (var entry : next.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) {
                    return LoadResult.invalid(Reason.of("value.invalid_member", getName(), String.valueOf(entry.getKey())));
                }
                copy.put(entry.getKey(), entry.getValue());
            }
        }
        if (value.equals(copy)) return LoadResult.unchanged();
        value.clear();
        value.putAll(copy);
        changed();
        return LoadResult.applied();
    }

    protected final Map<String, Boolean> copyMembers() {
        return new LinkedHashMap<>(value);
    }

    @Override
    public String toDisplay() {
        return value.toString();
    }
}
