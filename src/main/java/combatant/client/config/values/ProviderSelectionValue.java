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
public final class ProviderSelectionValue<T> extends ConfigValue<String> implements Selection {

    private final Supplier<List<T>> values;
    private final Function<T, String> idOf;
    private final Function<T, String> labelOf;
    private final Supplier<T> current;
    private final Consumer<T> applier;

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

    private List<T> providedValues() {
        try {
            List<T> provided = values.get();
            return provided == null ? List.of() : provided;
        } catch (RuntimeException ex) {
            SettingFailure.report(this, "options", ex);
            return List.of();
        }
    }

    private T findById(String id) {
        if (id == null) return null;
        for (T candidate : providedValues()) {
            if (candidate != null && id.equals(idOf.apply(candidate))) return candidate;
        }
        return null;
    }

    private boolean containsId(String id) {
        return findById(id) != null;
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

    @Override
    public List<Selection.Option> options() {
        List<Selection.Option> options = new ArrayList<>();
        for (T candidate : providedValues()) {
            if (candidate == null) continue;
            String id = idOf.apply(candidate);
            if (id == null) continue;
            options.add(Selection.Option.of(id, labelOf != null ? labelOf.apply(candidate) : null));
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
        return selected != null && !selected.isBlank() && containsId(selected);
    }

    @Override
    public MutationResult select(String id) {
        String normalized = id == null ? "" : id.trim();
        if (!containsId(normalized)) {
            return MutationResult.invalid(Reason.of("value.option_unknown", getName(), normalized));
        }
        try {
            return mutate(normalized);
        } catch (RuntimeException ex) {
            String incident = SettingFailure.report(this, "apply", ex);
            return MutationResult.failed(Reason.of("value.apply_failed", getName(), normalized), incident);
        }
    }

    @Override
    protected String normalizeValue(String candidate) {
        if (candidate == null || candidate.isBlank() || candidate.length() > 512 || !containsId(candidate)) {
            throw new IllegalArgumentException("value.option_unknown");
        }
        return candidate;
    }

    @Override
    protected void writeValue(String next) {
        value = next;
        if (applier != null) {
            T found = findById(next);
            if (found != null) applier.accept(found);
        }
    }

    @Override
    public Object toJson() {
        return get();
    }

    @Override
    public LoadResult fromJson(Object json) {
        checkOwnerThread();
        if (disposed()) return LoadResult.failed(Reason.of("value.disposed", getName()), null);
        if (!(json instanceof String text)) return LoadResult.ignored();
        String id = text.trim();
        if (!containsId(id)) {
            if (id.length() <= 512 && !id.equals(super.get())) {
                value = id;
                changed();
            }
            return LoadResult.preservedIntent(Reason.of("value.option_unavailable", getName(), id));
        }
        return applyLoaded(id);
    }
}
