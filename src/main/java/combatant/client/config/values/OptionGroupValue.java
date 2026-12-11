/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.MutationPolicy;
import combatant.client.config.MutationResult;
import combatant.client.config.SettingReason;
import combatant.client.config.SettingStatus;
import combatant.client.runtime.error.FailureRegistry;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Typed multi-selection boolean option group with compact bitset storage,
 * read-only snapshots, validated mutations, and consistent change notifications.
 */
public final class OptionGroupValue extends ConfigValue<Map<String, Boolean>> {

    private final boolean dynamicKeys;
    private final Predicate<String> keyValidator;
    private final List<String> keys;
    private final Map<String, Integer> indexByKey;
    private final BitSet defaults;
    private final BitSet state;
    private Map<String, String> legacyKeys = Map.of();
    private BiFunction<String, Boolean, Boolean> effectiveOverride;
    private Function<String, SettingStatus> optionStatusResolver;
    private Function<Object, Object> legacyJsonMapper;
    private Map<String, Boolean> cachedSnapshot;

    public OptionGroupValue(String name, Map<String, Boolean> defaults) {
        super(name, Map.of());
        this.dynamicKeys = false;
        this.keyValidator = null;
        this.keys = new ArrayList<>();
        this.indexByKey = new LinkedHashMap<>();
        this.defaults = new BitSet();
        this.state = new BitSet();
        if (defaults != null) {
            for (Map.Entry<String, Boolean> entry : defaults.entrySet()) {
                String key = Objects.requireNonNull(entry.getKey(), "option key");
                if (key.isBlank()) {
                    throw new IllegalArgumentException("Option key must not be blank");
                }
                int idx = indexByKey.computeIfAbsent(key, k -> {
                    int next = keys.size();
                    keys.add(k);
                    return next;
                });
                boolean enabled = Boolean.TRUE.equals(entry.getValue());
                this.defaults.set(idx, enabled);
                this.state.set(idx, enabled);
            }
        }
        refreshBaseValue();
    }

    private OptionGroupValue(String name, Predicate<String> keyValidator) {
        super(name, Map.of());
        this.dynamicKeys = true;
        this.keyValidator = Objects.requireNonNull(keyValidator, "keyValidator");
        this.keys = new ArrayList<>();
        this.indexByKey = new LinkedHashMap<>();
        this.defaults = new BitSet();
        this.state = new BitSet();
        refreshBaseValue();
    }

    /**
     * Creates an option group whose option set is populated dynamically at runtime
     * (for example, discovered HUD actions).
     */
    public static OptionGroupValue dynamic(String name, Predicate<String> keyValidator) {
        return new OptionGroupValue(name, keyValidator);
    }

    public boolean isDynamic() {
        return dynamicKeys;
    }

    public List<String> optionIds() {
        return Collections.unmodifiableList(keys);
    }

    public boolean containsOption(String key) {
        return key != null && indexByKey.containsKey(key);
    }

    /**
     * Attaches an effective-value transform without mutating stored configured intent
     * (for example, enforcing fixed invariants on domain-owned filter groups).
     */
    public OptionGroupValue withEffectiveOverride(BiFunction<String, Boolean, Boolean> override) {
        this.effectiveOverride = override;
        this.cachedSnapshot = null;
        refreshBaseValue();
        return this;
    }

    /**
     * Attaches a per-option status resolver controlling visibility, editability, and applicability.
     */
    public OptionGroupValue withOptionStatusResolver(Function<String, SettingStatus> resolver) {
        this.optionStatusResolver = resolver;
        return this;
    }

    public OptionGroupValue withLegacyJsonMapper(Function<Object, Object> mapper) {
        this.legacyJsonMapper = mapper;
        return this;
    }

    public SettingStatus optionStatus(String key) {
        if (!containsOption(key)) {
            SettingReason reason = SettingReason.literal("Unknown option");
            return new SettingStatus(
                    false,
                    false,
                    List.of(reason),
                    false,
                    List.of(reason),
                    FailureRegistry.State.HEALTHY,
                    null);
        }
        if (optionStatusResolver == null) {
            return SettingStatus.healthy(true);
        }
        SettingStatus status = optionStatusResolver.apply(key);
        return status != null ? status : SettingStatus.healthy(true);
    }

    public boolean isOptionVisible(String key) {
        return containsOption(key) && optionStatus(key).visible();
    }

    public List<String> visibleOptionIds() {
        if (keys.isEmpty()) return List.of();
        List<String> visible = new ArrayList<>(keys.size());
        for (String key : keys) {
            if (isOptionVisible(key)) {
                visible.add(key);
            }
        }
        return Collections.unmodifiableList(visible);
    }

    public OptionGroupValue legacyKeys(Map<String, String> keys) {
        Objects.requireNonNull(keys, "keys");
        for (String option : keys.keySet()) {
            if (!indexByKey.containsKey(option)) {
                throw new IllegalArgumentException("Unknown group option: " + option);
            }
        }
        this.legacyKeys = Map.copyOf(keys);
        return this;
    }

    public boolean hasLegacyKey(String key) {
        return key != null && legacyKeys.containsValue(key);
    }

    /** Returns null when no legacy boolean exists. The current grouped key takes precedence at the caller. */
    public Map<String, Boolean> migrateLegacy(Function<String, Object> lookup) {
        if (legacyKeys.isEmpty() || lookup == null) return null;
        Map<String, Boolean> migrated = new LinkedHashMap<>();
        legacyKeys.forEach((option, key) -> {
            if (lookup.apply(key) instanceof Boolean enabled) {
                migrated.put(option, enabled);
            }
        });
        return migrated.isEmpty() ? null : migrated;
    }

    /** Returns the raw configured boolean intent for {@code key}, or {@code false} if unknown. */
    public boolean configured(String key) {
        Integer idx = key == null ? null : indexByKey.get(key);
        return idx != null && state.get(idx);
    }

    /** Returns the effective boolean state for {@code key}, or {@code false} if unknown. */
    public boolean get(String key) {
        Integer idx = key == null ? null : indexByKey.get(key);
        if (idx == null) return false;
        boolean raw = state.get(idx);
        if (effectiveOverride == null) return raw;
        Boolean effective = effectiveOverride.apply(key, raw);
        return effective != null ? effective : raw;
    }

    /** Returns an unmodifiable snapshot of effective option states in declaration order. */
    public Map<String, Boolean> snapshot() {
        if (effectiveOverride == null && cachedSnapshot != null) {
            return cachedSnapshot;
        }
        Map<String, Boolean> map = new LinkedHashMap<>(keys.size());
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            boolean raw = state.get(i);
            boolean eff = effectiveOverride == null ? raw : Boolean.TRUE.equals(effectiveOverride.apply(key, raw));
            map.put(key, eff);
        }
        Map<String, Boolean> unmodifiable = Collections.unmodifiableMap(map);
        if (effectiveOverride == null) {
            cachedSnapshot = unmodifiable;
        }
        return unmodifiable;
    }

    /** Returns an unmodifiable snapshot of raw configured option states in declaration order. */
    public Map<String, Boolean> configuredSnapshot() {
        Map<String, Boolean> map = new LinkedHashMap<>(keys.size());
        for (int i = 0; i < keys.size(); i++) {
            map.put(keys.get(i), state.get(i));
        }
        return Collections.unmodifiableMap(map);
    }

    @Override
    public Map<String, Boolean> get() {
        return snapshot();
    }

    public MutationResult set(String key, boolean enabled) {
        return set(key, enabled, MutationPolicy.INTERNAL);
    }

    public MutationResult set(String key, boolean enabled, MutationPolicy policy) {
        MutationPolicy effectivePolicy = policy != null ? policy : MutationPolicy.INTERNAL;
        Integer idx = key == null ? null : indexByKey.get(key);
        if (idx == null) {
            if (dynamicKeys && key != null && keyValidator.test(key)) {
                idx = addDynamicKey(key, enabled);
                invalidateSnapshot();
                changed();
                return MutationResult.applied();
            }
            return MutationResult.invalid(SettingReason.literal("Unknown option: " + key));
        }
        if (effectivePolicy == MutationPolicy.INTERACTIVE) {
            SettingStatus status = optionStatus(key);
            if (!status.visible()) {
                return MutationResult.prohibited(SettingReason.literal("Option is hidden"));
            }
            if (!status.editable()) {
                SettingReason reason = status.primaryEditRefusal();
                return MutationResult.prohibited(reason != null ? reason : SettingReason.literal("Option is not editable"));
            }
        }
        if (state.get(idx) == enabled) {
            return MutationResult.unchanged();
        }
        state.set(idx, enabled);
        invalidateSnapshot();
        changed();
        return MutationResult.applied();
    }

    public MutationResult toggle(String key) {
        return toggle(key, MutationPolicy.INTERACTIVE);
    }

    public MutationResult toggle(String key, MutationPolicy policy) {
        if (!containsOption(key)) {
            return MutationResult.invalid(SettingReason.literal("Unknown option: " + key));
        }
        return set(key, !get(key), policy);
    }

    /** Synchronizes the option set of a dynamic option group, publishing {@link #changed()} only on actual diff. */
    public void syncOptions(Set<String> ids, boolean defaultEnabled) {
        if (!dynamicKeys) {
            throw new UnsupportedOperationException("syncOptions is only supported on dynamic OptionGroupValue");
        }
        Set<String> target = ids != null ? ids : Set.of();
        Map<String, Boolean> next = new LinkedHashMap<>();
        boolean mutated = false;
        for (int i = 0; i < keys.size(); i++) {
            String existing = keys.get(i);
            if (target.contains(existing)) {
                next.put(existing, state.get(i));
            } else {
                mutated = true;
            }
        }
        for (String id : target) {
            if (id != null && keyValidator.test(id) && !next.containsKey(id)) {
                next.put(id, defaultEnabled);
                mutated = true;
            }
        }
        if (!mutated) return;
        rebuildDynamicState(next);
        invalidateSnapshot();
        changed();
    }

    @Override
    public void set(Map<String, Boolean> candidate) {
        if (candidate == null) return;
        if (dynamicKeys) {
            Map<String, Boolean> next = new LinkedHashMap<>();
            for (Map.Entry<String, Boolean> entry : candidate.entrySet()) {
                if (entry.getKey() != null && keyValidator.test(entry.getKey()) && entry.getValue() != null) {
                    next.put(entry.getKey(), entry.getValue());
                }
            }
            if (next.equals(configuredSnapshot())) return;
            rebuildDynamicState(next);
            invalidateSnapshot();
            changed();
            return;
        }
        boolean mutated = false;
        for (Map.Entry<String, Boolean> entry : candidate.entrySet()) {
            Integer idx = entry.getKey() == null ? null : indexByKey.get(entry.getKey());
            if (idx == null || entry.getValue() == null) continue;
            if (state.get(idx) != entry.getValue()) {
                state.set(idx, entry.getValue());
                mutated = true;
            }
        }
        if (mutated) {
            invalidateSnapshot();
            changed();
        }
    }

    @Override
    public Object toJson() {
        return new LinkedHashMap<>(configuredSnapshot());
    }

    @Override
    public void fromJson(Object json) {
        Object input = legacyJsonMapper != null ? legacyJsonMapper.apply(json) : json;
        json = input;
        if (dynamicKeys) {
            Map<String, Boolean> next = new LinkedHashMap<>();
            if (json instanceof Map<?, ?> map) {
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    if (entry.getKey() instanceof String key
                            && keyValidator.test(key)
                            && entry.getValue() instanceof Boolean enabled) {
                        next.put(key, enabled);
                    }
                }
            }
            if (next.equals(configuredSnapshot())) return;
            rebuildDynamicState(next);
            invalidateSnapshot();
            changed();
            return;
        }
        BitSet next = (BitSet) defaults.clone();
        if (json instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getKey() instanceof String key && entry.getValue() instanceof Boolean enabled) {
                    Integer idx = indexByKey.get(key);
                    if (idx != null) {
                        next.set(idx, enabled);
                    }
                }
            }
        }
        if (next.equals(state)) return;
        state.clear();
        state.or(next);
        invalidateSnapshot();
        changed();
    }

    @Override
    public String toDisplay() {
        return snapshot().toString();
    }

    private int addDynamicKey(String key, boolean enabled) {
        int idx = keys.size();
        keys.add(key);
        indexByKey.put(key, idx);
        state.set(idx, enabled);
        return idx;
    }

    private void rebuildDynamicState(Map<String, Boolean> next) {
        keys.clear();
        indexByKey.clear();
        state.clear();
        int i = 0;
        for (Map.Entry<String, Boolean> entry : next.entrySet()) {
            keys.add(entry.getKey());
            indexByKey.put(entry.getKey(), i);
            state.set(i, Boolean.TRUE.equals(entry.getValue()));
            i++;
        }
    }

    private void invalidateSnapshot() {
        cachedSnapshot = null;
        refreshBaseValue();
    }

    private void refreshBaseValue() {
        this.value = snapshot();
    }
}
