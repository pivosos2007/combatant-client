/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.LoadResult;
import combatant.client.config.model.MutationResult;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

public class BooleanMapValue extends ConfigValue<Map<String, Boolean>> {

    private final Map<String, Boolean> defaults = new LinkedHashMap<>();
    private Map<String, String> legacyKeys = Map.of();

    public BooleanMapValue(String name, Map<String, Boolean> defaults) {
        super(name, immutableCopy(defaults));
        this.defaults.putAll(value);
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

    /** Immutable ordered snapshot. All writes go through set/fromJson. */
    public Map<String, Boolean> getAll() {
        return value;
    }

    public boolean get(String key) {
        return value.getOrDefault(key, false);
    }

    public MutationResult set(String key, boolean val) {
        Objects.requireNonNull(key, "Group option");
        var next = new LinkedHashMap(value);
        next.put(key, val);
        return mutate(next);
    }


    /** Unknown subclasses must explicitly opt in to the atomic UI model contract. */
    public boolean supportsAtomicUiEdits() {
        return getClass() == BooleanMapValue.class;
    }

    /** Model-level constraint, independent of host permissions. Called only on the owner thread. */
    public boolean isOptionWritable(String key) {
        return value.containsKey(key);
    }

    @Override protected final Map<String, Boolean> normalizeValue(Map<String, Boolean> candidate) {
        return normalizeOwned(new LinkedHashMap<>(Objects.requireNonNull(candidate)));
    }

    private Map<String, Boolean> normalizeOwned(Map<String, Boolean> candidate) {
        normalizeOptions(candidate);
        validateOptions(candidate);
        return Collections.unmodifiableMap(candidate);
    }

    /** Pure whole-value normalization, before publication. Do not retain the owned candidate. */
    protected void normalizeOptions(Map<String, Boolean> candidate) { }

    private static Map<String, Boolean> immutableCopy(Map<String, Boolean> candidate) {
        var copy = new LinkedHashMap<>(Objects.requireNonNull(candidate));
        validateOptions(copy);
        return Collections.unmodifiableMap(copy);
    }

    private static void validateOptions(Map<String, Boolean> candidate) {
        for (var entry : candidate.entrySet()) {
            Objects.requireNonNull(entry.getKey());
            Objects.requireNonNull(entry.getValue());
        }
    }

    

    @Override
    public Object toJson() {
        return new LinkedHashMap<>(value);
    }

    @Override
    public LoadResult fromJson(Object json) {
        var next = new LinkedHashMap(defaults);
        if (json instanceof Map map) {
            for (var rawEntry : map.entrySet()) {
                if (!(rawEntry instanceof Map.Entry)) continue;
                var entry = (Map.Entry) rawEntry;
                if (entry.getKey() instanceof String key &&
                        entry.getValue() instanceof Boolean b &&
                        defaults.containsKey(key)) {
                    next.put(key, b);
                }
            }
        }
        return applyLoaded(normalizeOwned(next));
    }

    @Override
    public String toDisplay() {
        return value.toString();
    }
}
