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

import java.util.Arrays;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.function.Function;

public class ModeValue extends ConfigValue<String> implements Selection {

    private final List<String> options;
    private final Supplier<List<String>> dynamicOptions;
    private final Function<String, String> optionLabels;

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

    public List<String> getOptions() {
        if (dynamicOptions == null) return List.copyOf(options);
        List<String> available = dynamicOptions.get();
        if (available.contains(value)) return available;
        List<String> withSelection = new ArrayList<>(available);
        withSelection.add(value);
        return List.copyOf(withSelection);
    }

    public String optionLabel(String option) {
        return optionLabels != null ? optionLabels.apply(option) : null;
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
    public List<Selection.Option> options() {
        List<String> available = dynamicOptions != null ? dynamicOptions.get() : List.copyOf(options);
        if (available == null) return List.of();
        List<Selection.Option> result = new ArrayList<>(available.size());
        for (String option : available) {
            if (option == null) continue;
            result.add(Selection.Option.of(option, optionLabel(option)));
        }
        return List.copyOf(result);
    }

    @Override
    public String selectedId() {
        return value;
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
                String incident = combatant.client.config.model.SettingFailure.report(this, "options", ex);
                return MutationResult.failed(Reason.of("value.failed", getName(), incident == null ? "" : incident), incident);
            }
            if (available == null || !available.contains(candidate)) {
                return MutationResult.prohibited(Reason.of("value.option_unavailable", getName(), candidate));
            }
            return mutate(candidate);
        }
        return super.set(candidate);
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
        if (!validDynamic(s)) return LoadResult.invalid(Reason.of("value.option_unknown", getName(), s));
        final List<String> available;
        try {
            available = dynamicOptions.get();
        } catch (RuntimeException ex) {
            return applyLoaded(s);
        }
        if (available != null && available.contains(s)) return applyLoaded(s);
        // Unavailable intent bypasses normalizeValue, which requires membership for interactive edits.
        if (!s.equals(value)) {
            value = s;
            changed();
        }
        return LoadResult.preservedIntent(Reason.of("value.option_unavailable", getName(), s));
    }

    @Override protected String normalizeValue(String candidate) {
        if (dynamicOptions == null) {
            if (!options.contains(candidate)) throw new IllegalArgumentException("Unknown mode: " + getName());
            return candidate;
        }
        if (!validDynamic(candidate)) throw new IllegalArgumentException("Unknown mode: " + getName());
        // Interactive edits must name a currently available option; an empty or failing
        // source soft-passes so construction and load-time intent are not rejected here.
        final List<String> available;
        try {
            available = dynamicOptions.get();
        } catch (RuntimeException ex) {
            return candidate;
        }
        if (available != null && !available.isEmpty() && !available.contains(candidate)) {
            throw new IllegalArgumentException("Unknown mode: " + getName());
        }
        return candidate;
    }

    private static boolean validDynamic(String value) {
        return value != null && !value.isBlank() && value.length() <= 512;
    }

    private static String normalizeOption(String option) {
        return option == null ? "" : option.trim();
    }
}
