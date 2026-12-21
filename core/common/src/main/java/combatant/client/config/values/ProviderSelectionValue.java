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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Selection backed by a live provider of typed values. The persisted form is
 * the option id ({@code idOf}), never a display label. When an applier/current
 * pair is supplied the selection is externally owned (for example a foreign
 * settings store) and reads follow the external current value; otherwise the
 * value owns its state. An id absent from the current provider list is kept
 * as unavailable intent on load instead of being rewritten to the first option.
 */
public final class ProviderSelectionValue<T> extends ConfigValue<String> implements Selection<T> {

    private final Supplier<List<T>> values;
    private final Function<T, String> idOf;
    private final Function<T, String> labelOf;
    private final Supplier<T> current;
    private final Consumer<T> applier;
    private final OptionRestrictionSet optionRestrictions = new OptionRestrictionSet(this, "option");
    private List<T> pendingOptions;
    private String pendingApply;
    private String preservedIntent;

    /** Self-owned selection; the initial id is the persisted default. */
    public ProviderSelectionValue(String name, String defaultId, Supplier<List<T>> values,
                                  Function<T, String> idOf, Function<T, String> labelOf) {
        this(name, null, null, values, idOf, labelOf, defaultId == null ? "" : defaultId);
    }

    /** Externally backed selection; reads follow {@code current}, writes go through {@code applier}. */
    public ProviderSelectionValue(String name, Supplier<T> current, Consumer<T> applier,
                                  Supplier<List<T>> values, Function<T, String> idOf, Function<T, String> labelOf) {
        this(name, current, applier, values, idOf, labelOf, initialId(current, idOf));
    }

    private ProviderSelectionValue(String name, Supplier<T> current, Consumer<T> applier,
                                   Supplier<List<T>> values, Function<T, String> idOf, Function<T, String> labelOf,
                                   String initialId) {
        super(name, initialId);
        this.current = current;
        this.applier = applier;
        this.values = Objects.requireNonNull(values, "values");
        this.idOf = Objects.requireNonNull(idOf, "idOf");
        this.labelOf = labelOf;
    }

    private static <T> String initialId(Supplier<T> current, Function<T, String> idOf) {
        if (current == null || idOf == null) return "";
        try {
            T value = current.get();
            String id = value == null ? null : idOf.apply(value);
            return id == null ? "" : id;
        } catch (RuntimeException ex) {
            return "";
        }
    }

    private List<T> rawProviderValues() {
        List<T> provided = values.get();
        if (provided == null) throw new IllegalStateException("Option provider returned null");
        return provided;
    }

    private T findIn(List<T> options, String id) {
        if (id == null) return null;
        for (T candidate : options) {
            if (candidate != null && id.equals(idOf.apply(candidate))) return candidate;
        }
        return null;
    }

    private boolean containsId(List<T> options, String id) {
        return findIn(options, id) != null;
    }

    private String normalizedCandidate(String candidate) {
        String normalized = candidate == null ? "" : candidate.trim();
        if (normalized.isBlank() || normalized.length() > 512) return null;
        return normalized;
    }

    private static Reason providerFailureReason(ConfigValue<?> value, String incident) {
        return Reason.of("value.failed", value.getName(), incident == null ? "" : incident);
    }

    @Override
    public String get() {
        if (current != null) {
            try {
                T value = current.get();
                if (value != null) {
                    String id = idOf.apply(value);
                    if (id != null) return id;
                }
            } catch (RuntimeException ex) {
                SettingFailure.report(this, "read", ex);
            }
        }
        return super.get();
    }

    /** Adds an interactive restriction for one option id, including ids supplied later by the provider. */
    public ProviderSelectionValue<T> restrictOption(String optionId,
                                                     combatant.client.config.model.Restriction restriction) {
        if (optionId == null || optionId.isBlank()) {
            throw new IllegalArgumentException("Blank provider option id: " + getName());
        }
        optionRestrictions.add(optionId, restriction);
        return this;
    }

    /** Hides one provider option from presentation without disabling interactive selection. */
    public ProviderSelectionValue<T> optionVisibleWhen(String optionId,
                                                       java.util.function.BooleanSupplier visibleWhen) {
        if (optionId == null || optionId.isBlank()) {
            throw new IllegalArgumentException("Blank provider option id: " + getName());
        }
        optionRestrictions.visibleWhen(optionId, visibleWhen);
        return this;
    }

    @Override
    protected Reason candidateRefusal(String candidate) {
        return optionRestrictions.refusal(candidate);
    }

    @Override
    public List<Selection.Option<T>> options() {
        List<Selection.Option<T>> options = new ArrayList<>();
        try {
            for (T candidate : rawProviderValues()) {
                if (candidate == null) continue;
                String id = idOf.apply(candidate);
                if (id == null) continue;
                String label = labelOf != null ? labelOf.apply(candidate) : null;
                Reason disabled = optionRestrictions.refusal(id);
                Selection.Option<T> view = disabled != null
                        ? Selection.Option.disabled(id, candidate, label, disabled)
                        : Selection.Option.of(id, candidate, label);
                options.add(view.withVisible(optionRestrictions.visible(id)));
            }
        } catch (RuntimeException ex) {
            SettingFailure.report(this, "options", ex);
            return List.of();
        }
        return List.copyOf(options);
    }

    @Override
    public String selectedId() {
        return get();
    }

    @Override
    public boolean isSelectionAvailable() {
        String selected = get();
        if (selected == null || selected.isBlank()) return false;
        try {
            return containsId(rawProviderValues(), selected);
        } catch (RuntimeException ex) {
            SettingFailure.report(this, "options", ex);
            return false;
        }
    }

    @Override
    public MutationResult mutate(String candidate) {
        return set(candidate);
    }

    @Override
    public MutationResult set(String candidate) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        String normalized = normalizedCandidate(candidate);
        if (normalized == null) {
            return MutationResult.invalid(Reason.of("value.option_unknown", getName(), String.valueOf(candidate)));
        }
        final List<T> options;
        final boolean available;
        try {
            options = rawProviderValues();
            available = containsId(options, normalized);
        } catch (RuntimeException ex) {
            return providerFailure(ex);
        }
        if (!available) {
            return MutationResult.prohibited(Reason.of("value.option_unavailable", getName(), normalized));
        }
        return withPendingOptionsMutation(options, () -> super.mutate(normalized));
    }

    @Override
    public MutationResult select(String id) {
        return set(id);
    }

    @Override
    protected String normalizeValue(String candidate) {
        if (candidate == null || candidate.isBlank() || candidate.length() > 512) {
            throw new IllegalArgumentException("value.option_unknown");
        }
        List<T> options = pendingOptions;
        if (options == null) {
            try {
                options = rawProviderValues();
            } catch (RuntimeException ex) {
                SettingFailure.report(this, "options", ex);
                throw new IllegalStateException("Option provider failed", ex);
            }
        }
        if (!containsId(options, candidate)) {
            throw new IllegalArgumentException("value.option_unknown");
        }
        return candidate;
    }

    @Override
    protected boolean matchesCurrentValue(String currentId, String next) {
        return preservedIntent == null && super.matchesCurrentValue(currentId, next);
    }

    @Override
    protected boolean storePreservedIntent(String candidate) {
        if (current == null) return super.storePreservedIntent(candidate);
        // The cached external value remains the baseline for refreshFromExternal().
        if (candidate.equals(preservedIntent)) return false;
        preservedIntent = candidate;
        return true;
    }

    @Override
    protected void writeValue(String next) {
        // Apply externally first against the validated snapshot; internal state commits only after success.
        if (applier != null) {
            List<T> options = pendingOptions;
            if (options == null) {
                try {
                    options = rawProviderValues();
                } catch (RuntimeException ex) {
                    SettingFailure.report(this, "options", ex);
                    throw new IllegalStateException("Option provider failed", ex);
                }
            }
            T found = findIn(options, next);
            if (found == null) {
                throw new IllegalStateException("Option disappeared before apply: " + next);
            }
            pendingApply = next;
            applier.accept(found);
            pendingApply = null;
        }
        preservedIntent = null;
        value = next;
    }

    @Override
    public Object toJson() {
        if (preservedIntent != null) return preservedIntent;
        return get();
    }

    /**
     * Synchronizes cached state with an external {@code current} supplier and notifies
     * observers if the external selection diverged from the last known value.
     */
    public boolean refreshFromExternal() {
        checkOwnerThread();
        if (disposed() || !SettingFailure.canRun(this) || current == null) return false;
        final String externalId;
        try {
            T ext = current.get();
            externalId = ext == null ? null : idOf.apply(ext);
        } catch (RuntimeException ex) {
            SettingFailure.report(this, "read", ex);
            return false;
        }
        if (externalId == null || Objects.equals(super.get(), externalId)) return false;
        value = externalId;
        changed();
        return true;
    }

    @Override
    public boolean verifyRecovery() {
        if (!super.verifyRecovery()) return false;
        List<T> options = rawProviderValues();
        if (current != null) current.get();
        String failed = pendingApply;
        if (applier != null && failed != null) {
            T found = findIn(options, failed);
            if (found == null) throw new IllegalStateException("Option disappeared before recovery apply: " + failed);
            pendingApply = failed;
            applier.accept(found);
            pendingApply = null;
            preservedIntent = null;
            value = failed;
            String incident = notifyChanged();
            if (incident != null) throw new IllegalStateException("Recovered observer failed: " + incident);
        }
        return true;
    }

    @Override
    public LoadResult fromJson(Object json) {
        if (!(json instanceof String text)) return LoadResult.ignored();
        LoadResult gate = loadGate();
        if (gate != null) return gate;
        String id = text.trim();
        if (id.isBlank() || id.length() > 512) {
            return LoadResult.invalid(Reason.of("value.option_unknown", getName(), id));
        }
        final List<T> options;
        final boolean available;
        try {
            options = rawProviderValues();
            available = containsId(options, id);
        } catch (RuntimeException ex) {
            String incident = SettingFailure.report(this, "options", ex);
            return LoadResult.failed(providerFailureReason(this, incident), incident);
        }
        if (available) return withPendingOptionsLoad(options, () -> applyLoaded(id));
        return applyPreservedIntentValue(id, Reason.of("value.option_unavailable", getName(), id));
    }

    private MutationResult providerFailure(RuntimeException ex) {
        String incident = SettingFailure.report(this, "options", ex);
        return MutationResult.failed(providerFailureReason(this, incident), incident);
    }

    private MutationResult withPendingOptionsMutation(List<T> options, Supplier<MutationResult> action) {
        List<T> previous = pendingOptions;
        pendingOptions = options;
        try {
            return action.get();
        } finally {
            pendingOptions = previous;
        }
    }

    private LoadResult withPendingOptionsLoad(List<T> options, Supplier<LoadResult> action) {
        List<T> previous = pendingOptions;
        pendingOptions = options;
        try {
            return action.get();
        } finally {
            pendingOptions = previous;
        }
    }
}
