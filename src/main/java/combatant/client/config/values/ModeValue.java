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
import combatant.client.runtime.error.FailureIsolation;
import combatant.client.runtime.error.FailureRegistry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

public class ModeValue extends ConfigValue<String> implements SelectionValue<String> {

    private final List<String> options;
    private final Supplier<List<String>> dynamicOptions;
    private final Function<String, String> optionLabels;
    private Function<String, SettingStatus> optionStatusResolver;

    public ModeValue(String name, String def, String... opts) {
        super(name, def);
        this.options = new ArrayList<>(Arrays.asList(opts));
        this.dynamicOptions = null;
        this.optionLabels = null;

        // An invalid default falls back to the first option.
        if (!options.contains(def)) {
            this.value = options.get(0);
        }
    }

    /** Dynamic options retain an unavailable persisted choice until the source returns or the user resets it. */
    public ModeValue(String name, String def, Supplier<List<String>> options, Function<String, String> labels) {
        super(name, def);
        this.options = List.of();
        this.dynamicOptions = Objects.requireNonNull(options);
        this.optionLabels = Objects.requireNonNull(labels);
    }

    public ModeValue withOptionStatusResolver(Function<String, SettingStatus> resolver) {
        this.optionStatusResolver = resolver;
        return this;
    }

    @Override
    public ConfigValue<String> asConfigValue() {
        return this;
    }

    /** Returns live options from the provider (without injecting a missing persisted selection). */
    private List<String> liveOptions() {
        if (dynamicOptions == null) return List.copyOf(options);
        List<String> available = FailureIsolation.callSettingModel(
                this, "settings", getName(), "options", dynamicOptions, List.of());
        return available == null ? List.of() : List.copyOf(available);
    }

    @Override
    public boolean isSelectionAvailable() {
        return liveOptions().contains(value);
    }

    @Override
    public List<String> optionIds() {
        return getOptions();
    }

    public List<String> getOptions() {
        if (dynamicOptions == null) return List.copyOf(options);
        List<String> available = liveOptions();
        if (available.contains(value)) return available;
        List<String> withSelection = new ArrayList<>(available);
        if (value != null) withSelection.add(value);
        return List.copyOf(withSelection);
    }

    @Override
    public String selectedId() {
        return get();
    }

    @Override
    public String optionLabel(String option) {
        if (optionLabels == null) return null;
        return FailureIsolation.callSettingModel(
                this, "settings", getName(), "option_label", () -> optionLabels.apply(option), null);
    }

    @Override
    public SettingStatus optionStatus(String optionId) {
        if (optionId == null || !optionIds().contains(optionId)) {
            SettingReason reason = SettingReason.literal("Unknown option");
            return new SettingStatus(
                    false, false, List.of(reason),
                    false, List.of(reason),
                    FailureRegistry.State.HEALTHY, null);
        }
        if (optionStatusResolver == null) return SettingStatus.healthy(true);
        SettingStatus status = optionStatusResolver.apply(optionId);
        return status != null ? status : SettingStatus.healthy(true);
    }

    @Override
    public MutationResult selectById(String optionId, MutationPolicy policy) {
        if (optionId == null) {
            return MutationResult.invalid(SettingReason.literal("Option ID must not be null"));
        }
        MutationPolicy effective = policy != null ? policy : MutationPolicy.INTERNAL;
        boolean known = dynamicOptions != null
                ? (effective == MutationPolicy.PERSISTENCE_LOAD ? validDynamic(optionId) : optionIds().contains(optionId))
                : options.contains(optionId);
        if (!known) {
            return MutationResult.invalid(SettingReason.literal("Unknown option: " + optionId));
        }
        if (effective == MutationPolicy.INTERACTIVE) {
            SettingStatus status = optionStatus(optionId);
            if (!status.visible()) {
                return MutationResult.prohibited(SettingReason.literal("Option is hidden"));
            }
            if (!status.editable()) {
                SettingReason reason = status.primaryEditRefusal();
                return MutationResult.prohibited(reason != null ? reason : SettingReason.literal("Option is not editable"));
            }
        }
        if (Objects.equals(get(), optionId)) {
            return MutationResult.unchanged();
        }
        set(optionId);
        return MutationResult.applied();
    }

    public boolean addOption(String option) {
        if (dynamicOptions != null) throw new UnsupportedOperationException("Provider-owned options");
        String normalized = normalizeOption(option);
        if (normalized.isEmpty() || options.contains(normalized)) return false;
        options.add(normalized);
        changed();
        return true;
    }

    public int addOptions(Collection<String> values) {
        if (values == null || values.isEmpty()) return 0;
        int added = 0;
        for (String value : values) {
            if (addOption(value)) added++;
        }
        return added;
    }

    public boolean removeOption(String option) {
        if (dynamicOptions != null) throw new UnsupportedOperationException("Provider-owned options");
        String normalized = normalizeOption(option);
        if (normalized.isEmpty()) return false;
        if (Objects.equals(value, normalized)) return false;
        if (!options.remove(normalized)) return false;
        changed();
        return true;
    }

    public void next() {
        List<String> available = getOptions();
        if (available.isEmpty()) return;
        int i = available.indexOf(value);
        set(available.get((i + 1) % available.size()));
    }

    @Override
    public Object toJson() {
        return value;
    }

    @Override
    public void fromJson(Object json) {
        if (json instanceof String s) {
            selectById(s, MutationPolicy.PERSISTENCE_LOAD);
        }
    }

    @Override
    protected String normalizeValue(String candidate) {
        if (!(dynamicOptions != null ? validDynamic(candidate) : options.contains(candidate)))
            throw new IllegalArgumentException("Unknown mode: " + getName());
        return candidate;
    }

    private static boolean validDynamic(String value) {
        return value != null && !value.isBlank() && value.length() <= 512;
    }

    private static String normalizeOption(String option) {
        return option == null ? "" : option.trim();
    }
}
