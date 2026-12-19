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

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * Closed boolean flag set whose members are typed enum constants instead of
 * string keys. The persisted form stays a {@code settingId -> configured}
 * map in enum declaration order; unknown ids on load are ignored and missing
 * ids fall back to the member default. {@link #get(Flag)} is the effective
 * value; subclasses may override {@link #effective(Flag, boolean)} and veto
 * member edits through {@link #checkMemberEdit(Flag, boolean)}.
 */
public class FlagSetValue<F extends FlagSetValue.Flag> extends ConfigValue<Map<String, Boolean>> {

    /** One flag member: stable persisted id plus its configured default. */
    public interface Flag {
        String settingId();

        boolean defaultEnabled();
    }

    private List<F> members;
    private final Map<F, Boolean> initialOverrides;
    private final Map<String, F> byId = new LinkedHashMap<>();
    // Cached immutable snapshot in declaration order; invalidated whenever backing state mutates.
    private Map<String, Boolean> cachedSnapshot;
    private Map<F, String> legacyKeys = Map.of();

    public FlagSetValue(String name, List<F> members) {
        this(name, members, null);
    }

    public FlagSetValue(String name, List<F> members, Map<F, Boolean> initialOverrides) {
        super(name, initialMap(members, initialOverrides));
        List<F> validated = validateMembers(members);
        validateOverrides(initialOverrides, validated);
        this.members = List.copyOf(validated);
        this.initialOverrides = initialOverrides == null ? Map.of() : Map.copyOf(initialOverrides);
        for (F member : this.members) byId.put(member.settingId(), member);
        this.cachedSnapshot = Collections.unmodifiableMap(new LinkedHashMap<>(value));
    }

    private static <F extends Flag> List<F> validateMembers(List<F> members) {
        Objects.requireNonNull(members, "members");
        Set<String> ids = new HashSet<>();
        List<F> validated = new java.util.ArrayList<>(members);
        for (F member : validated) {
            if (member == null) throw new IllegalArgumentException("Null flag member");
            String id = member.settingId();
            if (id == null || id.isBlank()) throw new IllegalArgumentException("Blank flag member id");
            if (!ids.add(id)) throw new IllegalArgumentException("Duplicate flag member id: " + id);
        }
        return List.copyOf(validated);
    }

    private static <F extends Flag> void validateOverrides(Map<F, Boolean> overrides, List<F> members) {
        if (overrides == null) return;
        for (Map.Entry<F, Boolean> entry : overrides.entrySet()) {
            if (entry.getKey() == null || !members.contains(entry.getKey())) {
                throw new IllegalArgumentException("Unknown flag override: " + entry.getKey());
            }
            if (entry.getValue() == null) {
                throw new IllegalArgumentException("Null flag override for: " + entry.getKey());
            }
        }
    }

    private static <F extends Flag> LinkedHashMap<String, Boolean> initialMap(List<F> members,
                                                                                           Map<F, Boolean> overrides) {
        List<F> validated = validateMembers(members);
        validateOverrides(overrides, validated);
        LinkedHashMap<String, Boolean> initial = new LinkedHashMap<>();
        for (F member : validated) {
            Boolean override = overrides != null && overrides.containsKey(member) ? overrides.get(member) : null;
            initial.put(member.settingId(), override != null ? override : member.defaultEnabled());
        }
        return initial;
    }

    /** Member by persisted id, or null when unknown. Presenter/codec boundary only; normal access uses typed members. */
    public F memberById(String settingId) {
        return settingId == null ? null : byId.get(settingId);
    }

    /** Members in declaration (and persisted) order. */
    public List<F> members() {
        return members;
    }

    /** Stored intent for a member, before any subclass effective-value rule. */
    public boolean configured(F member) {
        return member != null && Boolean.TRUE.equals(value.get(member.settingId()));
    }

    /** Id-based read for caller-declared record members, which have no typed constants at usage sites. */
    public boolean configured(String settingId) {
        return configured(memberById(settingId));
    }

    /** Id-based effective read; see {@link #configured(String)}. */
    public boolean get(String settingId) {
        return get(memberById(settingId));
    }

    /** Id-based membership read; see {@link #configured(String)}. */
    public boolean contains(String settingId) {
        return get(settingId);
    }

    /** Id-based edit; see {@link #configured(String)}. */
    public MutationResult set(String settingId, boolean desired) {
        return set(memberById(settingId), desired);
    }

    /** Id-based toggle; see {@link #configured(String)}. */
    public MutationResult toggle(String settingId) {
        return toggle(memberById(settingId));
    }

    /** Effective value: the configured value unless a subclass rule overrides it. */
    public boolean get(F member) {
        return member != null && effective(member, configured(member));
    }

    /** Legacy membership read: true when the member is effectively enabled. */
    public boolean contains(F member) {
        return get(member);
    }

    protected boolean effective(F member, boolean configured) {
        return configured;
    }

    /** Veto hook for member edits; return null to allow. Runs after the edit gate. */
    protected MutationResult checkMemberEdit(F member, boolean desired) {
        return null;
    }

    /** Presenter-facing disable reason for a member, or null when editable. */
    public Reason memberDisabledReason(F member) {
        return null;
    }

    /**
     * Whether this flag set's whole-map replacement may be driven by a UI edit transaction.
     * Default false; opting in implies the default map is a complete, valid replacement and
     * {@link #isOptionWritable(String)} reports per-key writability.
     */
    public boolean supportsAtomicUiEdits() {
        return false;
    }

    /** Whether one persisted key may be changed by a UI edit transaction. Defaults to the member's disable reason. */
    public boolean isOptionWritable(String key) {
        F member = memberById(key);
        return member != null && memberDisabledReason(member) == null;
    }

    public MutationResult set(F member, boolean desired) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        if (member == null || byId.get(member.settingId()) != member) {
            return MutationResult.invalid(Reason.of("value.unknown_member", getName(),
                    member == null ? "null" : String.valueOf(member.settingId())));
        }
        MutationResult refusal = checkMemberEdit(member, desired);
        if (refusal != null) return refusal;
        if (configured(member) == desired) return MutationResult.unchanged();
        value.put(member.settingId(), desired);
        cachedSnapshot = null;
        String incident = changed();
        return incident != null
                ? MutationResult.failedAfterMutation(Reason.of("value.observer_failed", getName(), incident), incident)
                : MutationResult.applied();
    }

    public MutationResult toggle(F member) {
        return set(member, !get(member));
    }

    private Map<String, Boolean> snapshot() {
        Map<String, Boolean> snap = cachedSnapshot;
        if (snap == null) {
            snap = Collections.unmodifiableMap(new LinkedHashMap<>(value));
            cachedSnapshot = snap;
        }
        return snap;
    }

    /** Immutable snapshot by setting id, in declaration order. Cached until the next mutation. */
    public Map<String, Boolean> getAll() {
        return snapshot();
    }

    /** Whole-map read: the configured map as a cached immutable snapshot. */
    @Override
    public Map<String, Boolean> get() {
        return snapshot();
    }

    /** Point-in-time copy by setting id for bridge APIs that still consume maps. */
    public Map<String, Boolean> snapshotById() {
        return new LinkedHashMap<>(value);
    }

    private record ReplaceResult(boolean changed, String observerIncident) { }

    private ReplaceResult replaceMembersInternal(List<F> newMembers, Map<String, Boolean> next) {
        Objects.requireNonNull(next, getName());
        List<F> copied = validateMembers(newMembers);
        LinkedHashMap<String, Boolean> normalized = new LinkedHashMap<>();
        for (F member : copied) {
            Boolean stored = next.get(member.settingId());
            normalized.put(member.settingId(), stored != null ? stored : member.defaultEnabled());
        }
        if (members.equals(copied) && value.equals(normalized)) return new ReplaceResult(false, null);
        members = copied;
        byId.clear();
        for (F member : members) byId.put(member.settingId(), member);
        legacyKeys = Map.of();
        value.clear();
        value.putAll(normalized);
        cachedSnapshot = null;
        return new ReplaceResult(true, changed());
    }

    /**
     * Replaces the member set and stored values for dynamic groups whose
     * members are discovered at runtime. The backing map instance is kept,
     * so the live read-only view from {@link #getAll()} stays valid.
     * Returns true when members or values actually changed.
     */
    protected final boolean replaceMembers(List<F> newMembers, Map<String, Boolean> next) {
        checkOwnerThread();
        if (disposed() || !SettingFailure.canRun(this)) return false;
        return replaceMembersInternal(newMembers, next).changed();
    }

    protected final LoadResult replaceMembersOnLoad(List<F> newMembers, Map<String, Boolean> next) {
        LoadResult gate = loadGate();
        if (gate != null) return gate;
        ReplaceResult result = replaceMembersInternal(newMembers, next);
        if (!result.changed()) return LoadResult.unchanged();
        if (result.observerIncident() != null) {
            String incident = result.observerIncident();
            return LoadResult.failedAfterMutation(
                    Reason.of("value.observer_failed", getName(), incident), incident);
        }
        return LoadResult.applied();
    }

    public FlagSetValue<F> legacyKeys(Map<F, String> keys) {
        if (keys == null) keys = Map.of();
        if (!members.containsAll(keys.keySet())) {
            throw new IllegalArgumentException("Unknown group option");
        }
        legacyKeys = Map.copyOf(keys);
        return this;
    }

    /** Id-based legacy keys, resolved through {@link #memberById(String)}. */
    public FlagSetValue<F> legacyKeysById(Map<String, String> keys) {
        if (keys == null) keys = Map.of();
        Map<F, String> byMember = new LinkedHashMap<>();
        for (var entry : keys.entrySet()) {
            F member = memberById(entry.getKey());
            if (member == null) throw new IllegalArgumentException("Unknown group option");
            byMember.put(member, entry.getValue());
        }
        return legacyKeys(byMember);
    }

    public boolean hasLegacyKey(F member) {
        return member != null && legacyKeys.containsKey(member);
    }

    /** Id-based legacy-key read; see {@link #configured(String)}. */
    public boolean hasLegacyKey(String settingId) {
        return settingId != null && hasLegacyKey(memberById(settingId));
    }

    /** Returns null when no legacy boolean exists. The current grouped key takes precedence at the caller. */
    public Map<String, Boolean> migrateLegacy(Function<String, Object> lookup) {
        Objects.requireNonNull(lookup, "lookup");
        Map<String, Boolean> migrated = new LinkedHashMap<>();
        legacyKeys.forEach((member, key) -> {
            if (lookup.apply(key) instanceof Boolean enabled) migrated.put(member.settingId(), enabled);
        });
        return migrated.isEmpty() ? null : migrated;
    }

    @Override
    public MutationResult mutate(Map<String, Boolean> candidate) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        if (candidate == null) {
            return MutationResult.invalid(Reason.of("value.invalid", getName(), "null"));
        }
        for (String key : candidate.keySet()) {
            if (!byId.containsKey(key)) {
                return MutationResult.invalid(Reason.of("value.unknown_member", getName(), String.valueOf(key)));
            }
        }
        final Map<String, Boolean> next;
        try {
            next = normalizeValue(candidate);
        } catch (IllegalArgumentException ex) {
            return MutationResult.invalid(Reason.of("value.invalid", getName(), String.valueOf(ex.getMessage())));
        }
        for (F member : members) {
            boolean desired = Boolean.TRUE.equals(next.get(member.settingId()));
            if (desired == configured(member)) continue;
            MutationResult refusal = checkMemberEdit(member, desired);
            if (refusal != null) return refusal;
        }
        if (value.equals(next)) return MutationResult.unchanged();
        writeValue(next);
        String incident = notifyChanged();
        if (incident != null) {
            return MutationResult.failedAfterMutation(Reason.of("value.observer_failed", getName(), incident), incident);
        }
        return MutationResult.applied();
    }

    @Override
    protected Map<String, Boolean> normalizeValue(Map<String, Boolean> candidate) {
        Objects.requireNonNull(candidate, getName());
        LinkedHashMap<String, Boolean> next = new LinkedHashMap<>();
        for (F member : members) {
            String id = member.settingId();
            Boolean stored = candidate.get(id);
            if (stored == null && candidate.containsKey(id)) {
                throw new IllegalArgumentException("value.invalid_member");
            }
            next.put(id, stored != null ? stored : member.defaultEnabled());
        }
        return next;
    }

    @Override
    protected void writeValue(Map<String, Boolean> next) {
        value.clear();
        value.putAll(next);
        cachedSnapshot = null;
    }

    @Override
    public Object toJson() {
        return new LinkedHashMap<>(value);
    }

    @Override
    public LoadResult fromJson(Object json) {
        if (!(json instanceof Map<?, ?> map)) return LoadResult.ignored();
        LinkedHashMap<String, Boolean> next = initialMap(members, initialOverrides);
        for (var entry : map.entrySet()) {
            if (!(entry.getKey() instanceof String key) || !byId.containsKey(key)) continue;
            if (!(entry.getValue() instanceof Boolean enabled)) {
                return LoadResult.invalid(Reason.of("value.invalid_member", getName(), key));
            }
            next.put(key, enabled);
        }
        return applyLoaded(next);
    }

    @Override
    public String toDisplay() {
        return value.toString();
    }
}
