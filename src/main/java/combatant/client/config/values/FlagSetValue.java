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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Typed multi-selection over declared members. Normal access uses typed member
 * references and immutable snapshots; maps exist only at the JSON serialization
 * boundary and inside lookup indexes.
 */
public class FlagSetValue<F extends FlagSetValue.Flag>
        extends ConfigValue<FlagSetValue.Snapshot<F>> implements OptionGroupValue {

    /** One group member: stable persisted id plus its configured default. */
    public interface Flag {
        String settingId();

        boolean defaultEnabled();
    }

    public record State<F extends Flag>(F flag, boolean configured, boolean effective) {
        public State {
            Objects.requireNonNull(flag, "flag");
        }
    }

    public record Change<F extends Flag>(F flag, boolean selected) {
        public Change {
            Objects.requireNonNull(flag, "flag");
        }
    }

    /** Immutable snapshot of configured and effective member states. */
    public static final class Snapshot<F extends Flag> {
        private final List<F> flags;
        private final boolean[] configured;
        private final boolean[] effective;
        private final Map<String, Integer> index;
        private final List<State<F>> states;
        private final int hashCode;

        Snapshot(List<F> flags, boolean[] configured, boolean[] effective, Map<String, Integer> index) {
            this.flags = List.copyOf(flags);
            this.configured = configured.clone();
            this.effective = effective.clone();
            this.index = Map.copyOf(index);
            List<State<F>> list = new ArrayList<>(flags.size());
            for (int i = 0; i < flags.size(); i++) {
                list.add(new State<>(flags.get(i), this.configured[i], this.effective[i]));
            }
            this.states = List.copyOf(list);
            this.hashCode = 31 * this.flags.hashCode() + Arrays.hashCode(this.configured);
        }

        public List<F> flags() {
            return flags;
        }

        public List<State<F>> states() {
            return states;
        }

        public boolean configured(F flag) {
            int at = indexOf(flag);
            return at >= 0 && configured[at];
        }

        public boolean effective(F flag) {
            int at = indexOf(flag);
            return at >= 0 && effective[at];
        }

        private int indexOf(F flag) {
            if (flag == null) return -1;
            Integer at = index.get(flag.settingId());
            return at == null ? -1 : at;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Snapshot<?> snapshot)) return false;
            return flags.equals(snapshot.flags)
                    && Arrays.equals(configured, snapshot.configured)
                    && Arrays.equals(effective, snapshot.effective);
        }

        @Override
        public int hashCode() {
            return hashCode;
        }

        @Override
        public String toString() {
            return states.toString();
        }
    }

    private List<F> flags;
    private Map<String, Integer> indexById;
    private List<Handle> handles;
    private List<OptionHandle> publicHandles;
    private final OptionSection primarySection;
    private final List<OptionSection> sections;
    private Map<String, String> legacyKeys = Map.of();

    public FlagSetValue(String name, List<F> members) {
        this(name, validateMembers(members));
    }

    private FlagSetValue(String name, Declared<F> declared) {
        super(name, declared.initial);
        this.flags = declared.flags;
        this.indexById = declared.indexById;
        rebuildHandles();
        this.primarySection = new OptionSection("", null, () -> true, publicHandles);
        this.sections = List.of(primarySection);
    }

    private void rebuildHandles() {
        List<Handle> nextHandles = new ArrayList<>(flags.size());
        List<OptionHandle> view = new ArrayList<>(flags.size());
        for (F flag : flags) {
            Handle handle = new Handle(flag);
            nextHandles.add(handle);
            view.add(handle);
        }
        this.handles = nextHandles;
        this.publicHandles = List.copyOf(view);
    }

    private record Declared<F extends Flag>(
            List<F> flags,
            Map<String, Integer> indexById,
            Snapshot<F> initial) {
    }

    private static <F extends Flag> Declared<F> validateMembers(List<F> members) {
        Objects.requireNonNull(members, "members");
        List<F> validated = new ArrayList<>(members.size());
        Map<String, F> byId = new LinkedHashMap<>();
        Map<String, Integer> index = new LinkedHashMap<>();
        boolean[] enabled = new boolean[members.size()];
        for (int i = 0; i < members.size(); i++) {
            F member = members.get(i);
            if (member == null) throw new IllegalArgumentException("Null flag member");
            String id = member.settingId();
            if (id == null || id.isBlank()) throw new IllegalArgumentException("Blank flag member id");
            if (byId.containsKey(id)) throw new IllegalArgumentException("Duplicate flag member id: " + id);
            byId.put(id, member);
            index.put(id, i);
            validated.add(member);
            enabled[i] = member.defaultEnabled();
        }
        List<F> copy = List.copyOf(validated);
        Snapshot<F> initial = new Snapshot<>(copy, enabled, enabled.clone(), Map.copyOf(index));
        return new Declared<>(copy, Map.copyOf(index), initial);
    }

    @Override
    public ConfigValue<?> configValue() {
        return this;
    }

    /** Members in declaration and persisted order. */
    public List<F> members() {
        return flags;
    }

    @Override
    public List<OptionHandle> options() {
        return publicHandles;
    }

    @Override
    public List<OptionSection> sections() {
        return sections;
    }

    @Override
    public boolean supportsAtomicUiEdits() {
        return false;
    }

    public boolean configured(F flag) {
        return value.configured(flag);
    }

    /** Effective value; for a plain flag set this equals the configured selection. */
    public boolean get(F flag) {
        return value.effective(flag);
    }

    public MutationResult set(F flag, boolean desired) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        int at = indexOfMember(flag);
        if (at < 0) return unknownMember(flag);
        if (value.configured[at] == desired) return MutationResult.unchanged();
        boolean[] next = value.configured.clone();
        next[at] = desired;
        return super.mutate(snapshotFrom(next));
    }

    public MutationResult toggle(F flag) {
        if (flag == null) return unknownMember(null);
        return set(flag, !get(flag));
    }

    public MutationResult applyChanges(List<Change<F>> changes) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        if (changes == null) return MutationResult.invalid(Reason.of("value.invalid", getName(), "null"));
        boolean[] next = value.configured.clone();
        boolean[] seen = new boolean[flags.size()];
        boolean changed = false;
        for (Change<F> change : changes) {
            if (change == null) return MutationResult.invalid(Reason.of("value.invalid", getName(), "null"));
            int at = indexOfMember(change.flag());
            if (at < 0) return unknownMember(change.flag());
            if (seen[at]) {
                return MutationResult.invalid(Reason.of("value.invalid_member", getName(),
                        String.valueOf(change.flag().settingId())));
            }
            seen[at] = true;
            if (next[at] != change.selected()) {
                next[at] = change.selected();
                changed = true;
            }
        }
        if (!changed) return MutationResult.unchanged();
        return super.mutate(snapshotFrom(next));
    }

    @Override
    public MutationResult applySelection(List<OptionChange> changes) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        if (changes == null) return MutationResult.invalid(Reason.of("value.invalid", getName(), "null"));
        List<Change<F>> typed = new ArrayList<>(changes.size());
        for (OptionChange change : changes) {
            if (change == null) return MutationResult.invalid(Reason.of("value.invalid", getName(), "null"));
            int at = handleIndex(change.option());
            if (at < 0) {
                String id = change.option() == null ? "null" : change.option().id();
                return MutationResult.invalid(Reason.of("value.invalid_member", getName(), id));
            }
            typed.add(new Change<>(flags.get(at), change.selected()));
        }
        return applyChanges(typed);
    }

    private int handleIndex(OptionHandle handle) {
        if (handle == null) return -1;
        for (int i = 0; i < handles.size(); i++) {
            if (handles.get(i) == handle) return i;
        }
        return -1;
    }

    private int indexOfMember(F flag) {
        if (flag == null) return -1;
        Integer at = indexById.get(flag.settingId());
        return at != null && flags.get(at) == flag ? at : -1;
    }

    private MutationResult unknownMember(F flag) {
        return MutationResult.invalid(Reason.of("value.unknown_member", getName(),
                flag == null ? "null" : String.valueOf(flag.settingId())));
    }

    private Snapshot<F> snapshotFrom(boolean[] configured) {
        return new Snapshot<>(flags, configured, configured.clone(), indexById);
    }

    @Override
    protected Snapshot<F> normalizeValue(Snapshot<F> candidate) {
        if (candidate == null) throw new NullPointerException("null");
        if (!flags.equals(candidate.flags)) {
            throw new IllegalArgumentException("group members do not match declaration");
        }
        boolean[] configured = new boolean[flags.size()];
        for (int i = 0; i < flags.size(); i++) {
            configured[i] = candidate.configured[i];
        }
        return snapshotFrom(configured);
    }

    @Override
    protected void writeValue(Snapshot<F> next) {
        value = next;
    }

    @Override
    protected boolean matchesCurrentValue(Snapshot<F> current, Snapshot<F> next) {
        return Objects.equals(current, next);
    }

    /**
     * Dynamic groups discovered from runtime content replace their member list
     * atomically. Existing callers remain responsible for validating the
     * externally supplied member identities.
     */
    protected final boolean replaceMembers(List<F> newMembers, boolean[] configured) {
        MutationResult gate = editGate();
        if (gate != null) return false;
        ReplaceResult result = replaceMembersInternal(newMembers, configured);
        return result.changed;
    }

    protected final LoadResult replaceMembersOnLoad(List<F> newMembers, boolean[] configured) {
        LoadResult gate = loadGate();
        if (gate != null) return gate;
        ReplaceResult result = replaceMembersInternal(newMembers, configured);
        if (result.invalid != null) return LoadResult.invalid(result.invalid);
        if (!result.changed) return LoadResult.unchanged();
        if (result.observerIncident != null) {
            return LoadResult.failedAfterMutation(
                    Reason.of("value.observer_failed", getName(), result.observerIncident),
                    result.observerIncident);
        }
        return LoadResult.applied();
    }

    private record ReplaceResult(boolean changed, String observerIncident, Reason invalid) {
    }

    private ReplaceResult replaceMembersInternal(List<F> newMembers, boolean[] configured) {
        final List<F> copy;
        try {
            copy = validateMemberList(newMembers);
        } catch (RuntimeException ex) {
            return new ReplaceResult(false, null,
                    Reason.of("value.invalid_member", getName(), String.valueOf(ex.getMessage())));
        }
        boolean[] nextConfigured;
        if (configured == null) {
            nextConfigured = new boolean[copy.size()];
            for (int i = 0; i < copy.size(); i++) nextConfigured[i] = copy.get(i).defaultEnabled();
        } else {
            if (configured.length != copy.size()) {
                return new ReplaceResult(false, null,
                        Reason.of("value.invalid_member", getName(), "member count mismatch"));
            }
            nextConfigured = configured.clone();
        }
        Map<String, Integer> nextIndex = indexOf(copy);
        if (flags.equals(copy) && Arrays.equals(value.configured, nextConfigured)) {
            return new ReplaceResult(false, null, null);
        }
        Snapshot<F> nextSnapshot = new Snapshot<>(copy, nextConfigured, nextConfigured.clone(), nextIndex);
        flags = copy;
        indexById = nextIndex;
        rebuildHandles();
        primarySection.replaceOptions(publicHandles);
        legacyKeys = Map.of();
        value = nextSnapshot;
        String incident = notifyChanged();
        return new ReplaceResult(true, incident, null);
    }

    private static <F extends Flag> List<F> validateMemberList(List<F> members) {
        Objects.requireNonNull(members, "members");
        List<F> validated = new ArrayList<>(members.size());
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (F member : members) {
            if (member == null) throw new IllegalArgumentException("Null flag member");
            String id = member.settingId();
            if (id == null || id.isBlank()) throw new IllegalArgumentException("Blank flag member id");
            if (!ids.add(id)) throw new IllegalArgumentException("Duplicate flag member id: " + id);
            validated.add(member);
        }
        return List.copyOf(validated);
    }

    private static <F extends Flag> Map<String, Integer> indexOf(List<F> members) {
        Map<String, Integer> index = new LinkedHashMap<>();
        for (int i = 0; i < members.size(); i++) index.put(members.get(i).settingId(), i);
        return Map.copyOf(index);
    }

    public FlagSetValue<F> legacyKey(F flag, String legacyKey) {
        int at = indexOfMember(flag);
        if (at < 0) throw new IllegalArgumentException("Unknown group option");
        if (legacyKey == null || legacyKey.isBlank()) return this;
        Map<String, String> copy = new LinkedHashMap<>(legacyKeys);
        copy.put(flag.settingId(), legacyKey);
        legacyKeys = Map.copyOf(copy);
        return this;
    }

    /** Legacy migration boundary: whether a persisted top-level key belongs to this group. */
    public boolean hasLegacyKey(String persistedKey) {
        return persistedKey != null && legacyKeys.containsValue(persistedKey);
    }

    /** Migrates legacy per-member booleans without exposing a map authoring path. */
    public LoadResult loadLegacy(Function<String, Object> lookup) {
        Objects.requireNonNull(lookup, "lookup");
        if (legacyKeys.isEmpty()) return LoadResult.ignored();
        boolean[] next = defaultConfigured();
        boolean found = false;
        for (F flag : flags) {
            String legacy = legacyKeys.get(flag.settingId());
            if (legacy == null) continue;
            Object raw = lookup.apply(legacy);
            if (raw instanceof Boolean enabled) {
                next[indexById.get(flag.settingId())] = enabled;
                found = true;
            }
        }
        if (!found) return LoadResult.ignored();
        return applyLoaded(snapshotFrom(next));
    }

    private boolean[] defaultConfigured() {
        boolean[] configured = new boolean[flags.size()];
        for (int i = 0; i < flags.size(); i++) configured[i] = flags.get(i).defaultEnabled();
        return configured;
    }

    @Override
    public Object toJson() {
        Map<String, Boolean> out = new LinkedHashMap<>();
        for (int i = 0; i < flags.size(); i++) out.put(flags.get(i).settingId(), value.configured[i]);
        return out;
    }

    @Override
    public LoadResult fromJson(Object json) {
        if (!(json instanceof Map<?, ?> map)) return LoadResult.ignored();
        boolean[] next = defaultConfigured();
        for (var entry : map.entrySet()) {
            if (!(entry.getKey() instanceof String key)) continue;
            Integer at = indexById.get(key);
            if (at == null) continue;
            if (!(entry.getValue() instanceof Boolean enabled)) {
                return LoadResult.invalid(Reason.of("value.invalid_member", getName(), key));
            }
            next[at] = enabled;
        }
        return applyLoaded(snapshotFrom(next));
    }

    @Override
    public String toDisplay() {
        return String.valueOf(toJson());
    }

    private final class Handle implements OptionHandle {
        private final F flag;

        private Handle(F flag) {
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
            return FlagSetValue.this.configured(flag);
        }

        @Override
        public MutationResult set(boolean selected) {
            return FlagSetValue.this.set(flag, selected);
        }

        @Override
        public MutationResult toggle() {
            return FlagSetValue.this.toggle(flag);
        }

        @Override
        public String toString() {
            return id() + "=" + selected();
        }
    }
}
