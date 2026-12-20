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

import java.util.*;

public class EnumValue<E extends Enum<E>> extends ConfigValue<E> implements Selection<E> {

    private final List<E> options;
    private final List<String> optionIds;
    private final Map<String, E> lookup;
    private final OptionRestrictionSet optionRestrictions = new OptionRestrictionSet(this, "option");
    public EnumValue(String name, E def, Class<E> enumClass) {
        this(name, def, Objects.requireNonNull(enumClass, "enumClass").getEnumConstants());
    }
    @SafeVarargs
    public EnumValue(String name, E def, E... opts) {
        super(name, def);
        Objects.requireNonNull(opts, "opts");
        if (opts.length == 0) {
            throw new IllegalArgumentException("EnumValue requires at least one option: " + name);
        }
        List<E> declared = new ArrayList<>(opts.length);
        List<String> ids = new ArrayList<>(opts.length);
        Set<String> normalizedIds = new HashSet<>();
        for (E opt : opts) {
            if (opt == null) throw new IllegalArgumentException("Null enum option: " + name);
            String id = idOf(opt);
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("Blank enum option id: " + name);
            }
            if (!normalizedIds.add(normalize(id))) {
                throw new IllegalArgumentException("Duplicate enum option id '" + id + "': " + name);
            }
            declared.add(opt);
            ids.add(id);
        }
        if (def == null || !declared.contains(def)) {
            throw new IllegalArgumentException("Invalid enum default '" + def + "': " + name);
        }
        this.options = List.copyOf(declared);
        this.optionIds = ids;
        this.lookup = new HashMap<>();
        for (int i = 0; i < options.size(); i++) {
            lookup.put(normalize(optionIds.get(i)), options.get(i));
        }
        for (E opt : options) {
            if (!(opt instanceof AliasProvider aliasProvider)) continue;
            List<String> aliases = aliasProvider.aliases();
            if (aliases == null) continue;
            for (String alias : aliases) {
                if (alias == null || alias.isBlank()) continue;
                String key = normalize(alias);
                E existing = lookup.get(key);
                if (existing != null && existing != opt) {
                    throw new IllegalArgumentException("Ambiguous enum alias '" + alias + "': " + name);
                }
                lookup.putIfAbsent(key, opt);
            }
        }
    }

    private static String normalize(String id) {
        return id == null ? "" : id.toLowerCase(Locale.ROOT);
    }

    public List<String> getOptions() {
        return List.copyOf(optionIds);
    }

    public String getId() {
        return idOf(value);
    }

    public MutationResult setById(String id) {
        if (id == null) return MutationResult.invalid(Reason.of("value.option_unknown", getName(), "null"));
        E resolved = lookup.get(normalize(id));
        if (resolved == null) return MutationResult.invalid(Reason.of("value.option_unknown", getName(), id));
        return mutate(resolved);
    }

    /** Adds an interactive restriction for one declared option id; unknown ids fail at declaration. */
    public EnumValue<E> restrictOption(String optionId, combatant.client.config.model.Restriction restriction) {
        String key = normalize(optionId);
        if (key.isEmpty() || !lookup.containsKey(key)) {
            throw new IllegalArgumentException("Unknown enum option '" + optionId + "': " + getName());
        }
        optionRestrictions.add(key, restriction);
        return this;
    }

    /** Hides one enum option from presentation without disabling interactive selection. */
    public EnumValue<E> optionVisibleWhen(String optionId, java.util.function.BooleanSupplier visibleWhen) {
        String key = normalize(optionId);
        if (key.isEmpty() || !lookup.containsKey(key)) {
            throw new IllegalArgumentException("Unknown enum option '" + optionId + "': " + getName());
        }
        optionRestrictions.visibleWhen(key, visibleWhen);
        return this;
    }

    @Override
    protected Reason candidateRefusal(E candidate) {
        return optionRestrictions.refusal(normalize(idOf(candidate)));
    }

    @Override
    public List<Selection.Option<E>> options() {
        List<Selection.Option<E>> result = new ArrayList<>(optionIds.size());
        for (int i = 0; i < optionIds.size(); i++) {
            String id = optionIds.get(i);
            E option = options.get(i);
            Reason disabled = optionRestrictions.refusal(normalize(id));
            Selection.Option<E> view = disabled != null
                    ? Selection.Option.disabled(id, option, null, disabled)
                    : Selection.Option.of(id, option, null);
            result.add(view.withVisible(optionRestrictions.visible(normalize(id))));
        }
        return List.copyOf(result);
    }

    @Override
    public String selectedId() {
        return getId();
    }

    @Override
    public MutationResult select(String id) {
        return setById(id);
    }

    @Override
    public Object toJson() {
        return getId();
    }

    @Override
    public LoadResult fromJson(Object json) {
        if (!(json instanceof String s)) return LoadResult.ignored();
        E resolved = lookup.get(normalize(s));
        if (resolved == null) return LoadResult.invalid(Reason.of("value.option_unknown", getName(), s));
        return applyLoaded(resolved);
    }

    @Override protected E normalizeValue(E candidate) {
        if (!options.contains(candidate)) throw new IllegalArgumentException("Unknown enum option: " + getName());
        return candidate;
    }

    private String idOf(E value) {
        if (value instanceof IdProvider idProvider) {
            return idProvider.id();
        }
        return EnumIds.defaultId(value);
    }

    public interface IdProvider {
        /** Canonical persisted id. Implementations return their stable id explicitly; no reflective fallback. */
        String id();
    }

    public interface AliasProvider {
        default List<String> aliases() {
            return List.of();
        }
    }
}
