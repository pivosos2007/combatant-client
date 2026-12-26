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
import combatant.client.config.model.SettingFailure;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.function.Function;

public class ModeValue extends ConfigValue<String> implements Selection<String> {

    private final List<String> options;
    private final Supplier<List<String>> dynamicOptions;
    private final Function<String, String> optionLabels;
    private final OptionRestrictionSet optionRestrictions = new OptionRestrictionSet(this, "option");
    private List<String> pendingOptions;

    public ModeValue(String name, String def, String... opts) {
        super(name, def);
        if (opts == null || opts.length == 0) {
            throw new IllegalArgumentException("ModeValue requires at least one option: " + name);
        }
        Set<String> seen = new HashSet<>();
        List<String> declared = new ArrayList<>(opts.length);
        for (String option : opts) {
            if (option == null || option.isBlank()) {
                throw new IllegalArgumentException("Blank mode option: " + name);
            }
            if (!seen.add(option)) {
                throw new IllegalArgumentException("Duplicate mode option '" + option + "': " + name);
            }
            declared.add(option);
        }
        if (def == null || !seen.contains(def)) {
            throw new IllegalArgumentException("Invalid mode default '" + def + "': " + name);
        }
        this.options = declared;
        this.dynamicOptions = null;
        this.optionLabels = null;
    }

    /** Dynamic options retain an unavailable persisted choice until the source returns or the user resets it. */
    public ModeValue(String name, String def, Supplier<List<String>> options, Function<String, String> labels) {
        super(name, def);
        this.options = List.of();
        this.dynamicOptions = Objects.requireNonNull(options);
        this.optionLabels = Objects.requireNonNull(labels);
    }

    public List<String> getOptions() {
        if (dynamicOptions == null) return List.copyOf(options);
        try {
            List<String> available = dynamicOptions.get();
            return available == null ? List.of() : List.copyOf(available);
        } catch (RuntimeException ex) {
            SettingFailure.report(this, "options", ex);
            return List.of();
        }
    }

    public String optionLabel(String option) {
        return optionLabels != null ? optionLabels.apply(option) : null;
    }

    public boolean addOption(String option) {
        if (dynamicOptions != null) throw new UnsupportedOperationException("Provider-owned options");
        if (editGate() != null) return false;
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
        if (editGate() != null) return false;
        String normalized = normalizeOption(option);
        if (normalized.isEmpty()) return false;
        if (Objects.equals(value, normalized)) return false;
        if (!options.remove(normalized)) return false;
        changed();
        return true;
    }

    public MutationResult next() {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        final List<String> available;
        if (dynamicOptions == null) {
            available = options;
        } else {
            try {
                available = dynamicOptions.get();
            } catch (RuntimeException ex) {
                return providerFailure(ex);
            }
            if (available == null) {
                return providerFailure(new IllegalStateException("Option provider returned null"));
            }
        }
        if (available.isEmpty()) {
            return MutationResult.prohibited(Reason.of("value.option_unavailable", getName(), String.valueOf(value)));
        }
        int i = available.indexOf(value);
        return set(available.get((i + 1) % available.size()));
    }

    /** Adds an interactive restriction for one option id; static modes require a declared option. */
    public ModeValue restrictOption(String optionId, combatant.client.config.model.Restriction restriction) {
        if (optionId == null || optionId.isBlank() || (dynamicOptions == null && !options.contains(optionId))) {
            throw new IllegalArgumentException("Unknown mode option '" + optionId + "': " + getName());
        }
        optionRestrictions.add(optionId, restriction);
        return this;
    }

    /** Hides one option from presentation without disabling interactive selection. */
    public ModeValue optionVisibleWhen(String optionId, java.util.function.BooleanSupplier visibleWhen) {
        if (optionId == null || optionId.isBlank() || (dynamicOptions == null && !options.contains(optionId))) {
            throw new IllegalArgumentException("Unknown mode option '" + optionId + "': " + getName());
        }
        optionRestrictions.visibleWhen(optionId, visibleWhen);
        return this;
    }

    @Override
    protected Reason candidateRefusal(String candidate) {
        return optionRestrictions.refusal(candidate);
    }

    @Override
    public List<Selection.Option<String>> options() {
        final List<String> available;
        if (dynamicOptions == null) {
            available = List.copyOf(options);
        } else {
            try {
                available = dynamicOptions.get();
            } catch (RuntimeException ex) {
                SettingFailure.report(this, "options", ex);
                return List.of();
            }
        }
        if (available == null) return List.of();
        List<Selection.Option<String>> result = new ArrayList<>(available.size());
        for (String option : available) {
            if (option == null) continue;
            String label = optionLabel(option);
            Reason disabled = optionRestrictions.refusal(option);
            Selection.Option<String> view = disabled != null
                    ? Selection.Option.disabled(option, option, label, disabled)
                    : Selection.Option.of(option, option, label);
            result.add(view.withVisible(optionRestrictions.visible(option)));
        }
        return List.copyOf(result);
    }

    @Override
    public String selectedId() {
        return value;
    }

    @Override
    public MutationResult mutate(String candidate) {
        return set(candidate);
    }

    @Override
    public MutationResult set(String candidate) {
        if (dynamicOptions != null) {
            MutationResult gate = editGate();
            if (gate != null) return gate;
            if (!validDynamic(candidate)) {
                return MutationResult.invalid(Reason.of("value.option_unknown", getName(), String.valueOf(candidate)));
            }
            final List<String> available;
            try {
                available = dynamicOptions.get();
            } catch (RuntimeException ex) {
                return providerFailure(ex);
            }
            if (available == null) {
                return providerFailure(new IllegalStateException("Option provider returned null"));
            }
            if (!available.contains(candidate)) {
                return MutationResult.prohibited(Reason.of("value.option_unavailable", getName(), candidate));
            }
            return withPendingOptionsMutation(available, () -> super.mutate(candidate));
        }
        return super.mutate(candidate);
    }

    @Override
    public MutationResult select(String id) {
        if (id == null) return MutationResult.invalid(Reason.of("value.option_unknown", getName(), "null"));
        if (dynamicOptions == null) {
            return options.contains(id)
                    ? mutate(id)
                    : MutationResult.invalid(Reason.of("value.option_unknown", getName(), id));
        }
        return set(id);
    }

    @Override
    public Object toJson() {
        return value;
    }

    @Override
    public LoadResult fromJson(Object json) {
        if (!(json instanceof String s)) return LoadResult.ignored();
        if (dynamicOptions == null) {
            return options.contains(s)
                    ? applyLoaded(s)
                    : LoadResult.invalid(Reason.of("value.option_unknown", getName(), s));
        }
        LoadResult gate = loadGate();
        if (gate != null) return gate;
        if (!validDynamic(s)) return LoadResult.invalid(Reason.of("value.option_unknown", getName(), s));
        final List<String> available;
        try {
            available = dynamicOptions.get();
        } catch (RuntimeException ex) {
            String incident = SettingFailure.report(this, "options", ex);
            return LoadResult.failed(Reason.of("value.failed", getName(), incident == null ? "" : incident), incident);
        }
        if (available == null) {
            String incident = SettingFailure.report(this, "options", new IllegalStateException("Option provider returned null"));
            return LoadResult.failed(Reason.of("value.failed", getName(), incident == null ? "" : incident), incident);
        }
        if (available.contains(s)) return withPendingOptionsLoad(available, () -> applyLoaded(s));
        return applyPreservedIntentValue(s, Reason.of("value.option_unavailable", getName(), s));
    }

    @Override protected String normalizeValue(String candidate) {
        if (dynamicOptions == null) {
            if (!options.contains(candidate)) throw new IllegalArgumentException("Unknown mode: " + getName());
            return candidate;
        }
        if (!validDynamic(candidate)) throw new IllegalArgumentException("Unknown mode: " + getName());
        List<String> available = pendingOptions;
        if (available == null) {
            try {
                available = dynamicOptions.get();
            } catch (RuntimeException ex) {
                SettingFailure.report(this, "options", ex);
                throw new IllegalStateException("Option provider failed", ex);
            }
            if (available == null) {
                SettingFailure.report(this, "options", new IllegalStateException("Option provider returned null"));
                throw new IllegalStateException("Option provider returned null");
            }
        }
        if (!available.contains(candidate)) {
            throw new IllegalArgumentException("Unknown mode: " + getName());
        }
        return candidate;
    }

    private MutationResult providerFailure(RuntimeException ex) {
        String incident = SettingFailure.report(this, "options", ex);
        return MutationResult.failed(Reason.of("value.failed", getName(), incident == null ? "" : incident), incident);
    }

    private MutationResult withPendingOptionsMutation(List<String> available, Supplier<MutationResult> action) {
        List<String> previous = pendingOptions;
        pendingOptions = available;
        try {
            return action.get();
        } finally {
            pendingOptions = previous;
        }
    }

    private LoadResult withPendingOptionsLoad(List<String> available, Supplier<LoadResult> action) {
        List<String> previous = pendingOptions;
        pendingOptions = available;
        try {
            return action.get();
        } finally {
            pendingOptions = previous;
        }
    }

    @Override
    public boolean verifyRecovery() {
        if (!super.verifyRecovery()) return false;
        if (dynamicOptions != null) {
            List<String> available = dynamicOptions.get();
            if (available == null) throw new IllegalStateException("Option provider returned null");
        }
        return true;
    }

    private static boolean validDynamic(String value) {
        return value != null && !value.isBlank() && value.length() <= 512;
    }

    private static String normalizeOption(String option) {
        return option == null ? "" : option.trim();
    }
}
