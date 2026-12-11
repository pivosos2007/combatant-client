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

import java.util.*;
import java.util.function.Function;

public class EnumValue<E extends Enum<E>> extends ConfigValue<E> implements SelectionValue<E> {

    private final List<E> options;
    private final List<String> optionIds;
    private final Map<String, E> lookup;
    private Function<String, SettingStatus> optionStatusResolver;

    public EnumValue(String name, E def, Class<E> enumClass) {
        this(name, def, enumClass.getEnumConstants());
    }

    @SafeVarargs
    public EnumValue(String name, E def, E... opts) {
        super(name, def);
        this.options = List.of(opts);
        List<String> ids = new ArrayList<>(options.size());
        this.lookup = new HashMap<>();

        for (E opt : options) {
            String id = idOf(opt);
            ids.add(id);
            lookup.put(normalize(id), opt);
        }
        this.optionIds = List.copyOf(ids);

        for (E opt : options) {
            if (!(opt instanceof AliasProvider aliasProvider)) continue;
            List<String> aliases = aliasProvider.aliases();
            if (aliases == null) continue;
            for (String alias : aliases) {
                if (alias == null || alias.isBlank()) continue;
                lookup.putIfAbsent(normalize(alias), opt);
            }
        }

        if (!options.contains(def) && !options.isEmpty()) {
            this.value = options.get(0);
        }
    }

    private static String normalize(String id) {
        return id == null ? "" : id.toLowerCase(Locale.ROOT);
    }

    public EnumValue<E> withOptionStatusResolver(Function<String, SettingStatus> resolver) {
        this.optionStatusResolver = resolver;
        return this;
    }

    @Override
    public ConfigValue<E> asConfigValue() {
        return this;
    }

    @Override
    public List<String> optionIds() {
        return optionIds;
    }

    public List<String> getOptions() {
        return optionIds;
    }

    @Override
    public String selectedId() {
        return idOf(value);
    }

    public String getId() {
        return selectedId();
    }

    @Override
    public SettingStatus optionStatus(String optionId) {
        if (optionId == null || !lookup.containsKey(normalize(optionId))) {
            SettingReason reason = SettingReason.literal("Unknown option");
            return new SettingStatus(
                    false, false, List.of(reason),
                    false, List.of(reason),
                    combatant.client.runtime.error.FailureRegistry.State.HEALTHY, null);
        }
        if (optionStatusResolver == null) return SettingStatus.healthy(true);
        SettingStatus status = optionStatusResolver.apply(optionId);
        return status != null ? status : SettingStatus.healthy(true);
    }

    @Override
    public MutationResult selectById(String id, MutationPolicy policy) {
        if (id == null) {
            return MutationResult.invalid(SettingReason.literal("Option ID must not be null"));
        }
        E resolved = lookup.get(normalize(id));
        if (resolved == null) {
            return MutationResult.invalid(SettingReason.literal("Unknown option: " + id));
        }
        MutationPolicy effective = policy != null ? policy : MutationPolicy.INTERNAL;
        if (effective == MutationPolicy.INTERACTIVE) {
            String canonicalId = idOf(resolved);
            SettingStatus status = optionStatus(canonicalId);
            if (!status.visible()) {
                return MutationResult.prohibited(SettingReason.literal("Option is hidden"));
            }
            if (!status.editable()) {
                SettingReason reason = status.primaryEditRefusal();
                return MutationResult.prohibited(reason != null ? reason : SettingReason.literal("Option is not editable"));
            }
        }
        if (Objects.equals(value, resolved)) {
            return MutationResult.unchanged();
        }
        set(resolved);
        return MutationResult.applied();
    }

    public void setById(String id) {
        selectById(id, MutationPolicy.INTERNAL);
    }

    @Override
    public Object toJson() {
        return getId();
    }

    @Override
    public void fromJson(Object json) {
        if (json instanceof String s) {
            selectById(s, MutationPolicy.PERSISTENCE_LOAD);
        }
    }

    @Override
    protected E normalizeValue(E candidate) {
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
        default String id() {
            if (this instanceof Enum<?> enumValue) {
                return EnumIds.defaultId(enumValue);
            }
            return "";
        }
    }

    public interface AliasProvider {
        default List<String> aliases() {
            return List.of();
        }
    }
}
