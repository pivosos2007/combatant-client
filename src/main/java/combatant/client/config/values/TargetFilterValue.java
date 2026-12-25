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
import combatant.client.features.relations.CategoryType;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Dedicated target-filter domain value. Configured intent is persisted
 * separately from effective values; modules fixed to players-only force
 * effective {@code players_only=true} and {@code mobs_only=false} while still
 * retaining imported intent. Domain visibility and refusals live in
 * {@link TargetFilters} and are exposed through typed option handles and
 * logical sections.
 */
public final class TargetFilterValue extends ConfigValue<TargetFilterValue.Snapshot>
        implements OptionGroupValue {

    public record State(TargetFilterFlag flag, boolean configured, boolean effective) {
        public State {
            Objects.requireNonNull(flag, "flag");
        }
    }

    public record Change(TargetFilterFlag flag, boolean selected) {
        public Change {
            Objects.requireNonNull(flag, "flag");
        }
    }

    /** Immutable configured/effective selection state. */
    public static final class Snapshot {
        private final EnumSet<TargetFilterFlag> configured;
        private final EnumSet<TargetFilterFlag> effective;

        Snapshot(EnumSet<TargetFilterFlag> configured, boolean fixedPlayersOnly) {
            this.configured = configured.clone();
            EnumSet<TargetFilterFlag> nextEffective = configured.clone();
            if (fixedPlayersOnly) {
                nextEffective.add(TargetFilterFlag.PLAYERS_ONLY);
                nextEffective.remove(TargetFilterFlag.MOBS_ONLY);
            }
            this.effective = nextEffective;
        }

        public boolean configured(TargetFilterFlag flag) {
            return flag != null && configured.contains(flag);
        }

        public boolean effective(TargetFilterFlag flag) {
            return flag != null && effective.contains(flag);
        }

        public List<State> states() {
            List<State> states = new ArrayList<>(TargetFilterFlag.values().length);
            for (TargetFilterFlag flag : TargetFilterFlag.values()) {
                states.add(new State(flag, configured.contains(flag), effective.contains(flag)));
            }
            return List.copyOf(states);
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Snapshot snapshot)) return false;
            return configured.equals(snapshot.configured) && effective.equals(snapshot.effective);
        }

        @Override
        public int hashCode() {
            return 31 * configured.hashCode() + effective.hashCode();
        }

        @Override
        public String toString() {
            return states().toString();
        }
    }

    /** Typed builder for per-module defaults without map authoring. */
    public static final class Builder {
        private final String name;
        private final boolean fixedPlayersOnly;
        private final EnumMap<TargetFilterFlag, Boolean> defaults =
                new EnumMap<>(TargetFilterFlag.class);

        private Builder(String name, boolean fixedPlayersOnly) {
            this.name = name;
            this.fixedPlayersOnly = fixedPlayersOnly;
        }

        public Builder defaultTo(TargetFilterFlag flag, boolean selected) {
            defaults.put(Objects.requireNonNull(flag, "flag"), selected);
            return this;
        }

        public TargetFilterValue build(String valueName) {
            return new TargetFilterValue(Objects.requireNonNull(valueName, "name"),
                    fixedPlayersOnly, new EnumMap<>(defaults));
        }

        public TargetFilterValue build() {
            if (name == null) throw new IllegalStateException("TargetFilterValue builder requires a name");
            return build(name);
        }
    }

    private static final Map<String, TargetFilterFlag> BY_SETTING_ID = bySettingId();

    private final boolean fixedPlayersOnly;
    private final EnumMap<TargetFilterFlag, Boolean> defaultOverrides;
    private final EnumMap<TargetFilterFlag, Handle> handlesByFlag;
    private final IdentityHashMap<OptionHandle, Integer> handleIndices;
    private final List<OptionHandle> publicOptions;
    private final List<OptionSection> sections;

    public static Builder builder(String name, boolean fixedPlayersOnly) {
        return new Builder(name, fixedPlayersOnly);
    }

    public static Builder builder(boolean fixedPlayersOnly) {
        return new Builder(null, fixedPlayersOnly);
    }

    public TargetFilterValue(String name, boolean fixedPlayersOnly) {
        this(name, fixedPlayersOnly, new EnumMap<>(TargetFilterFlag.class));
    }

    private TargetFilterValue(String name, boolean fixedPlayersOnly,
                              EnumMap<TargetFilterFlag, Boolean> defaultOverrides) {
        this(name, fixedPlayersOnly, prepare(defaultOverrides, fixedPlayersOnly));
    }

    private TargetFilterValue(String name, boolean fixedPlayersOnly, Prepared prepared) {
        super(name, prepared.snapshot);
        this.fixedPlayersOnly = fixedPlayersOnly;
        this.defaultOverrides = prepared.defaultOverrides;
        this.handlesByFlag = new EnumMap<>(TargetFilterFlag.class);
        this.handleIndices = new IdentityHashMap<>();
        List<OptionHandle> allOptions = new ArrayList<>(TargetFilterFlag.values().length);
        for (int i = 0; i < TargetFilterFlag.values().length; i++) {
            TargetFilterFlag flag = TargetFilterFlag.values()[i];
            Handle handle = new Handle(flag);
            handlesByFlag.put(flag, handle);
            handleIndices.put(handle, i);
            allOptions.add(handle);
        }
        this.publicOptions = List.copyOf(allOptions);
        List<OptionSection> builtSections = new ArrayList<>();
        for (TargetFilterFlag.Section section : TargetFilterFlag.Section.values()) {
            List<OptionHandle> sectionOptions = new ArrayList<>(section.flags().size());
            for (TargetFilterFlag flag : section.flags()) sectionOptions.add(handlesByFlag.get(flag));
            builtSections.add(new OptionSection(section.key(), section.i18nKey(),
                    () -> TargetFilters.sectionVisible(this, section), List.copyOf(sectionOptions)));
        }
        this.sections = List.copyOf(builtSections);
    }

    private record Prepared(EnumMap<TargetFilterFlag, Boolean> defaultOverrides, Snapshot snapshot) {
    }

    private static Prepared prepare(EnumMap<TargetFilterFlag, Boolean> overrides, boolean fixedPlayersOnly) {
        EnumMap<TargetFilterFlag, Boolean> copy = new EnumMap<>(TargetFilterFlag.class);
        if (overrides != null) copy.putAll(overrides);
        EnumSet<TargetFilterFlag> configured = defaultConfigured(copy);
        return new Prepared(copy, new Snapshot(configured, fixedPlayersOnly));
    }

    private static EnumSet<TargetFilterFlag> defaultConfigured(EnumMap<TargetFilterFlag, Boolean> overrides) {
        EnumSet<TargetFilterFlag> configured = EnumSet.noneOf(TargetFilterFlag.class);
        for (TargetFilterFlag flag : TargetFilterFlag.values()) {
            boolean enabled = flag.defaultEnabled();
            Boolean override = overrides.get(flag);
            if (override != null) enabled = override;
            if (enabled) configured.add(flag);
        }
        return configured;
    }

    private static Map<String, TargetFilterFlag> bySettingId() {
        Map<String, TargetFilterFlag> map = new LinkedHashMap<>();
        for (TargetFilterFlag flag : TargetFilterFlag.values()) map.put(flag.settingId(), flag);
        return Map.copyOf(map);
    }

    public boolean fixedPlayersOnly() {
        return fixedPlayersOnly;
    }

    @Override
    public ConfigValue<?> configValue() {
        return this;
    }

    @Override
    public List<OptionHandle> options() {
        return publicOptions;
    }

    @Override
    public List<OptionSection> sections() {
        return sections;
    }

    @Override
    public boolean supportsAtomicUiEdits() {
        return true;
    }

    /** Stable typed handle for a declared member. */
    public OptionHandle option(TargetFilterFlag flag) {
        if (flag == null) throw new NullPointerException("flag");
        return handlesByFlag.get(flag);
    }

    public boolean configured(TargetFilterFlag flag) {
        return value.configured(flag);
    }

    /** Effective selection used by targeting; fixed players-only overrides configured intent. */
    public boolean get(TargetFilterFlag flag) {
        return value.effective(flag);
    }

    public boolean sectionVisible(TargetFilterFlag.Section section) {
        return TargetFilters.sectionVisible(this, section);
    }

    public boolean optionVisible(TargetFilterFlag flag) {
        return TargetFilters.optionVisible(this, flag);
    }

    public boolean accepts(boolean player, CategoryType category, boolean naked,
                           TargetFilters.Disposition disposition, boolean marked, boolean invisible) {
        return TargetFilters.accepts(this, player, category, naked, disposition, marked, invisible);
    }

    public MutationResult set(TargetFilterFlag flag, boolean desired) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        if (flag == null) return unknownMember();
        Reason refusal = TargetFilters.editRefusal(this, flag, desired);
        if (refusal != null) return MutationResult.prohibited(refusal);
        if (value.configured(flag) == desired) return MutationResult.unchanged();
        EnumSet<TargetFilterFlag> next = value.configured.clone();
        if (desired) next.add(flag);
        else next.remove(flag);
        return super.mutate(new Snapshot(next, fixedPlayersOnly));
    }

    public MutationResult toggle(TargetFilterFlag flag) {
        if (flag == null) return unknownMember();
        return set(flag, !get(flag));
    }

    public MutationResult applyChanges(List<Change> changes) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        if (changes == null) return MutationResult.invalid(Reason.of("value.invalid", getName(), "null"));
        EnumSet<TargetFilterFlag> next = value.configured.clone();
        EnumSet<TargetFilterFlag> seen = EnumSet.noneOf(TargetFilterFlag.class);
        for (Change change : changes) {
            if (change == null || change.flag() == null) {
                return MutationResult.invalid(Reason.of("value.invalid", getName(), "null"));
            }
            if (!seen.add(change.flag())) {
                return MutationResult.invalid(Reason.of("value.invalid_member", getName(),
                        change.flag().settingId()));
            }
            Reason refusal = TargetFilters.editRefusal(this, change.flag(), change.selected());
            if (refusal != null) return MutationResult.prohibited(refusal);
            if (change.selected()) next.add(change.flag());
            else next.remove(change.flag());
        }
        if (next.equals(value.configured)) return MutationResult.unchanged();
        return super.mutate(new Snapshot(next, fixedPlayersOnly));
    }

    @Override
    public MutationResult applySelection(List<OptionChange> changes) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        if (changes == null) return MutationResult.invalid(Reason.of("value.invalid", getName(), "null"));
        List<Change> typed = new ArrayList<>(changes.size());
        for (OptionChange change : changes) {
            if (change == null || change.option() == null) {
                return MutationResult.invalid(Reason.of("value.invalid", getName(), "null"));
            }
            Integer index = handleIndices.get(change.option());
            if (index == null) {
                return MutationResult.invalid(Reason.of("value.invalid_member", getName(),
                        change.option().id()));
            }
            typed.add(new Change(TargetFilterFlag.values()[index], change.selected()));
        }
        return applyChanges(typed);
    }

    private MutationResult unknownMember() {
        return MutationResult.invalid(Reason.of("value.unknown_member", getName(), "null"));
    }

    @Override
    public MutationResult mutate(Snapshot candidate) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        if (candidate == null) return MutationResult.invalid(Reason.of("value.invalid", getName(), "null"));
        final Snapshot next;
        try {
            next = normalizeValue(candidate);
        } catch (IllegalArgumentException | NullPointerException invalid) {
            return MutationResult.invalid(Reason.of("value.invalid", getName(),
                    invalid.getMessage() == null ? "null" : invalid.getMessage()));
        }
        for (TargetFilterFlag flag : TargetFilterFlag.values()) {
            boolean desired = next.configured(flag);
            if (desired == value.configured(flag)) continue;
            Reason refusal = TargetFilters.editRefusal(this, flag, desired);
            if (refusal != null) return MutationResult.prohibited(refusal);
        }
        return super.mutate(next);
    }

    @Override
    protected Snapshot normalizeValue(Snapshot candidate) {
        if (candidate == null) throw new NullPointerException("null");
        return new Snapshot(candidate.configured, fixedPlayersOnly);
    }

    @Override
    protected void writeValue(Snapshot next) {
        value = next;
    }

    @Override
    protected boolean matchesCurrentValue(Snapshot current, Snapshot next) {
        return Objects.equals(current, next);
    }

    @Override
    public Object toJson() {
        Map<String, Boolean> out = new LinkedHashMap<>();
        for (TargetFilterFlag flag : TargetFilterFlag.values()) {
            out.put(flag.settingId(), value.configured(flag));
        }
        return out;
    }

    @Override
    public LoadResult fromJson(Object json) {
        if (!(json instanceof Map<?, ?> map)) return LoadResult.ignored();
        EnumSet<TargetFilterFlag> next = defaultConfigured(defaultOverrides);
        for (var entry : map.entrySet()) {
            if (!(entry.getKey() instanceof String key)) continue;
            TargetFilterFlag flag = BY_SETTING_ID.get(key);
            if (flag == null) continue;
            if (!(entry.getValue() instanceof Boolean enabled)) {
                return LoadResult.invalid(Reason.of("value.invalid_member", getName(), key));
            }
            if (enabled) next.add(flag);
            else next.remove(flag);
        }
        return applyLoaded(new Snapshot(next, fixedPlayersOnly));
    }

    @Override
    public String toDisplay() {
        return String.valueOf(toJson());
    }

    private final class Handle implements OptionHandle {
        private final TargetFilterFlag flag;

        private Handle(TargetFilterFlag flag) {
            this.flag = flag;
        }

        @Override
        public String id() {
            return flag.settingId();
        }

        @Override
        public boolean selected() {
            return get(flag);
        }

        @Override
        public boolean configured() {
            return TargetFilterValue.this.configured(flag);
        }

        @Override
        public boolean visible() {
            return optionVisible(flag);
        }

        @Override
        public boolean writable() {
            return disabledReason() == null;
        }

        @Override
        public Reason disabledReason() {
            return TargetFilters.optionDisabledReason(TargetFilterValue.this, flag);
        }

        @Override
        public MutationResult set(boolean selected) {
            return TargetFilterValue.this.set(flag, selected);
        }

        @Override
        public MutationResult toggle() {
            return TargetFilterValue.this.toggle(flag);
        }

        @Override
        public String toString() {
            return id() + "=" + selected();
        }
    }
}
