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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Ordered, revisioned per-item PvP cooldown rules. All fields of a rule are immutable.
 * The persisted object is keyed by item ID; its iteration order is the editor order.
 * Membership, order and field changes publish one complete snapshot before notifying observers.
 */
public final class ItemCooldownRulesValue extends ConfigValue<Map<String, ItemCooldownRulesValue.Rule>> {

    private final Map<String, Rule> defaults;

    public ItemCooldownRulesValue(String name, Map<String, Rule> defaults) {
        super(name, Collections.emptyMap());
        var initial = new LinkedHashMap<String, Rule>();
        if (defaults != null) {
            for (var entry : defaults.entrySet()) {
                String id = normalizeItemId(entry.getKey());
                Rule rule = entry.getValue();
                if (id != null && rule != null) initial.put(id, rule.normalized());
            }
        }
        this.defaults = Collections.unmodifiableMap(initial);
        value = this.defaults;
    }

    /** Strict whole-proposal preparation for the native editor. Returns null on invalid IDs,
     * canonical collisions, missing fields or out-of-range values. No model mutation. */
    public static Map<String, Rule> prepareRules(Map<?, ?> proposal) {
        var next = validatedRules(proposal);
        return next == null ? null : Collections.unmodifiableMap(next);
    }

    private static LinkedHashMap<String, Rule> validatedRules(Map<?, ?> proposal) {
        if (proposal == null) return null;
        var next = new LinkedHashMap<String, Rule>();
        for (var entry : proposal.entrySet()) {
            if (!(entry.getKey() instanceof String raw) || !(entry.getValue() instanceof Rule rule)
                    || !rule.isValid()) return null;
            String id = ItemIdSetValue.canonicalId(raw);
            if (id == null || next.putIfAbsent(id, rule) != null) return null;
        }
        return next;
    }

    /** The authoritative strict write boundary. An empty map intentionally removes every rule. */
    @Override
    public MutationResult set(Map proposal) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        if (proposal == value) return MutationResult.unchanged();
        var next = validatedRules(proposal);
        if (next == null) return MutationResult.invalid(Reason.of("value.invalid", getName(), "proposal"));
        long before = revision();
        String incident = publish(next);
        if (revision() != before) {
            return incident != null
                    ? MutationResult.failedAfterMutation(Reason.of("value.observer_failed", getName(), incident), incident)
                    : MutationResult.applied();
        }
        return MutationResult.unchanged();
    }

    /** Restores the constructor defaults as one ordered replacement. */
    public MutationResult resetToDefaults() {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        if (sameOrderAndRules(value, defaults)) return MutationResult.unchanged();
        var next = new LinkedHashMap<>(defaults);
        String incident = publish(next);
        return incident != null
                ? MutationResult.failedAfterMutation(Reason.of("value.observer_failed", getName(), incident), incident)
                : MutationResult.applied();
    }

    private String publish(LinkedHashMap<String, Rule> next) {
        if (sameOrderAndRules(value, next)) return null;
        value = Collections.unmodifiableMap(next);
        return changed();
    }

    private static boolean sameOrderAndRules(Map<String, Rule> before, Map<String, Rule> after) {
        if (before.size() != after.size()) return false;
        var left = before.entrySet().iterator();
        var right = after.entrySet().iterator();
        while (left.hasNext()) {
            if (!left.next().equals(right.next())) return false;
        }
        return true;
    }

    public static String normalizeItemId(String id) {
        if (id == null) return null;
        String s = id.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty()) return null;
        if (!s.contains(":")) s = "minecraft:" + s;
        return s;
    }

    public Rule getRule(String itemId) {
        String normalized = normalizeItemId(itemId);
        if (normalized == null) return null;
        return value.get(normalized);
    }

    public Rule getDefaultRule(String itemId) {
        String normalized = normalizeItemId(itemId);
        if (normalized != null) {
            Rule configuredDefault = defaults.get(normalized);
            if (configuredDefault != null) return configuredDefault;
        }
        return new Rule(false, 30, 1, 0, Scope.PVP_GRACE, Trigger.CONSUME_FINISH, UseBlockMode.NONE);
    }

    public Rule ensureRule(String itemId) {
        String normalized = normalizeItemId(itemId);
        if (normalized == null) return null;
        Rule existing = value.get(normalized);
        if (existing != null) return existing;
        Rule created = getDefaultRule(normalized).normalized();
        var next = new LinkedHashMap(value);
        next.put(normalized, created);
        publish(next);
        return created;
    }

    public MutationResult putRule(String itemId, Rule rule) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        String normalized = normalizeItemId(itemId);
        if (normalized == null || rule == null) {
            return MutationResult.invalid(Reason.of("value.invalid", getName(), String.valueOf(itemId)));
        }
        Rule candidate = rule.normalized();
        if (candidate.equals(value.get(normalized))) return MutationResult.unchanged();
        var next = new LinkedHashMap(value);
        next.put(normalized, candidate);
        String incident = publish(next);
        return incident != null
                ? MutationResult.failedAfterMutation(Reason.of("value.observer_failed", getName(), incident), incident)
                : MutationResult.applied();
    }

    public MutationResult removeRule(String itemId) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        String normalized = normalizeItemId(itemId);
        if (normalized == null) return MutationResult.invalid(Reason.of("value.invalid", getName(), String.valueOf(itemId)));
        if (!value.containsKey(normalized)) return MutationResult.unchanged();
        var next = new LinkedHashMap(value);
        next.remove(normalized);
        String incident = publish(next);
        return incident != null
                ? MutationResult.failedAfterMutation(Reason.of("value.observer_failed", getName(), incident), incident)
                : MutationResult.applied();
    }

    public boolean containsRule(String itemId) {
        String normalized = normalizeItemId(itemId);
        return normalized != null && value.containsKey(normalized);
    }

    /** Replaces picker membership in its supplied order, retaining every surviving rule and
     * using the configured default for new IDs. Legacy picker normalization is retained here;
     * typed UI proposals must use the strict whole-rule write boundary instead. */
    public MutationResult replaceItemIds(Set<String> ids) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        var next = new LinkedHashMap<String, Rule>();
        if (ids != null) {
            for (String raw : ids) {
                String id = normalizeItemId(raw);
                if (id == null || next.containsKey(id)) continue;
                Rule existing = value.get(id);
                next.put(id, existing != null ? existing : getDefaultRule(id));
            }
        }
        if (sameOrderAndRules(value, next)) return MutationResult.unchanged();
        String incident = publish(next);
        return incident != null
                ? MutationResult.failedAfterMutation(Reason.of("value.observer_failed", getName(), incident), incident)
                : MutationResult.applied();
    }

    /** The same immutable ordered snapshot as get(); safe to retain across later edits. */
    public Map<String, Rule> getRules() {
        return value;
    }

    /** Detached mutable picker selection; modifications cannot bypass model publication. */
    public Set<String> getItemIds() {
        return new LinkedHashSet<>(value.keySet());
    }

    @Override
    public Object toJson() {
        Map<String, Object> out = new LinkedHashMap<>();
        for (var entry : value.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) continue;
            out.put(entry.getKey(), entry.getValue().toJson());
        }
        return out;
    }

    @Override
    public LoadResult fromJson(Object json) {
        checkOwnerThread();
        if (disposed()) return LoadResult.failed(combatant.client.config.model.Reason.of("value.disposed", getName()), null);
        if (!combatant.client.config.model.SettingFailure.canRun(this)) {
            var reason = combatant.client.config.model.SettingFailure.healthReason(this);
            return LoadResult.failed(reason != null ? reason : combatant.client.config.model.Reason.of("value.unhealthy", getName()), null);
        }
        if (!(json instanceof Map map)) return LoadResult.ignored();

        // A persisted map is an authoritative ordered membership snapshot, not an overlay.
        // Missing fields of a present entry still inherit its configured default. Do not
        // resurrect removed default IDs or reorder the saved entries on reload.
        var next = new LinkedHashMap();
        for (var rawEntry : map.entrySet()) {
            if (!(rawEntry instanceof Map.Entry)) continue;
            var entry = (Map.Entry) rawEntry;
            if (!(entry.getKey() instanceof String rawKey)) continue;
            String itemId = normalizeItemId(rawKey);
            if (itemId == null) continue;

            Rule base = (Rule) next.getOrDefault(itemId, defaults.getOrDefault(itemId, Rule.DEFAULT));
            Rule parsed = Rule.fromJson(entry.getValue(), base);
            if (parsed != null) next.put(itemId, parsed.normalized());
        }
        boolean changed = !sameOrderAndRules(value, next);
        if (!changed) return LoadResult.unchanged();
        String incident = publish(next);
        if (incident != null) {
            return LoadResult.failedAfterMutation(
                    combatant.client.config.model.Reason.of("value.observer_failed", getName(), incident), incident);
        }
        return LoadResult.applied();
    }

    @Override
    public String toDisplay() {
        return value.toString();
    }

    public enum Scope implements EnumValue.IdProvider {
        ALWAYS("always"),
        PVP_ONLY("pvp_only"),
        PVP_GRACE("pvp_grace");

        private final String id;

        Scope(String id) {
            this.id = id;
        }

        static Scope parse(Object value, Scope fallback) {
            if (value instanceof String s) {
                String normalized = s.trim().toLowerCase(Locale.ROOT);
                for (Scope scope : values()) {
                    if (scope.id.equals(normalized) || scope.name().equalsIgnoreCase(normalized)) {
                        return scope;
                    }
                }
            }
            return fallback;
        }

        @Override
        public String id() {
            return id;
        }
    }

    public enum Trigger implements EnumValue.IdProvider {
        INTERACT_ACCEPT("interact_accept"),
        CONSUME_FINISH("consume_finish"),
        TOTEM_POP("totem_pop");

        private final String id;

        Trigger(String id) {
            this.id = id;
        }

        static Trigger parse(Object value, Trigger fallback) {
            if (value instanceof String s) {
                String normalized = s.trim().toLowerCase(Locale.ROOT);
                for (Trigger trigger : values()) {
                    if (trigger.id.equals(normalized) || trigger.name().equalsIgnoreCase(normalized)) {
                        return trigger;
                    }
                }
            }
            return fallback;
        }

        @Override
        public String id() {
            return id;
        }
    }

    public enum UseBlockMode implements EnumValue.IdProvider {
        NONE("none"),
        COOLDOWN("cooldown"),
        WINDOW("window"),
        ANY("any");

        private final String id;

        UseBlockMode(String id) {
            this.id = id;
        }

        static UseBlockMode parse(Object value, UseBlockMode fallback) {
            if (value instanceof String s) {
                String normalized = s.trim().toLowerCase(Locale.ROOT);
                for (UseBlockMode mode : values()) {
                    if (mode.id.equals(normalized) || mode.name().equalsIgnoreCase(normalized)) {
                        return mode;
                    }
                }
            }
            return fallback;
        }

        @Override
        public String id() {
            return id;
        }

        public UseBlockMode next() {
            UseBlockMode[] modes = values();
            return modes[(ordinal() + 1) % modes.length];
        }
    }

    public record Rule(boolean enabled,
                       int seconds,
                       int uses,
                       int windowSeconds,
                       Scope scope,
                       Trigger trigger,
                       UseBlockMode blockMode) {
        public static final Rule DEFAULT = new Rule(false, 0, 1, 0, Scope.PVP_GRACE, Trigger.CONSUME_FINISH, UseBlockMode.NONE);

        public Rule(boolean enabled,
                    int seconds,
                    int uses,
                    int windowSeconds,
                    Scope scope,
                    Trigger trigger,
                    boolean blockUse) {
            this(enabled, seconds, uses, windowSeconds, scope, trigger, blockUse ? UseBlockMode.COOLDOWN : UseBlockMode.NONE);
        }

        static Rule fromJson(Object json, Rule fallback) {
            Rule base = fallback != null ? fallback : DEFAULT;
            if (!(json instanceof Map<?, ?> map)) return base;

            boolean enabled = readBoolean(map, "enabled", base.enabled);
            int seconds = readInt(map, "seconds", base.seconds);
            int uses = readInt(map, "uses", base.uses);
            int windowSeconds = readInt(map, "window_seconds", base.windowSeconds);
            Scope scope = Scope.parse(map.get("scope"), base.scope);
            Trigger trigger = Trigger.parse(map.get("trigger"), base.trigger);
            UseBlockMode blockMode = UseBlockMode.parse(map.get("block_mode"), null);
            if (blockMode == null) {
                blockMode = map.containsKey("block_use")
                        ? (readBoolean(map, "block_use", base.blockUse()) ? UseBlockMode.COOLDOWN : UseBlockMode.NONE)
                        : base.blockMode;
            }

            return new Rule(enabled, seconds, uses, windowSeconds, scope, trigger, blockMode);
        }

        private static boolean readBoolean(Map<?, ?> map, String key, boolean fallback) {
            Object value = map.get(key);
            if (value instanceof Boolean b) return b;
            if (value instanceof String s) return Boolean.parseBoolean(s.trim());
            return fallback;
        }

        private static int readInt(Map<?, ?> map, String key, int fallback) {
            Object value = map.get(key);
            if (value instanceof Number n) return n.intValue();
            if (value instanceof String s) {
                try {
                    return Integer.parseInt(s.trim());
                } catch (NumberFormatException ignored) {
                    return fallback;
                }
            }
            return fallback;
        }

        /** Native whole-rule proposals must already satisfy every persisted field bound. */
        public boolean isValid() {
            return seconds >= 0 && seconds <= 3600 && uses >= 1 && uses <= 64
                    && windowSeconds >= 0 && windowSeconds <= 3600
                    && scope != null && trigger != null && blockMode != null;
        }

        public Rule normalized() {
            if (isValid()) return this;
            int safeSeconds = Math.max(0, Math.min(3600, seconds));
            int safeUses = Math.max(1, Math.min(64, uses));
            int safeWindow = Math.max(0, Math.min(3600, windowSeconds));
            return new Rule(
                    enabled,
                    safeSeconds,
                    safeUses,
                    safeWindow,
                    scope != null ? scope : Scope.PVP_GRACE,
                    trigger != null ? trigger : Trigger.CONSUME_FINISH,
                    blockMode != null ? blockMode : UseBlockMode.NONE
            );
        }

        public boolean hasUseWindow() {
            return uses > 1;
        }

        public boolean blockUse() {
            return blockMode != null && blockMode != UseBlockMode.NONE;
        }

        Map<String, Object> toJson() {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("enabled", enabled);
            out.put("seconds", seconds);
            out.put("uses", uses);
            out.put("window_seconds", windowSeconds);
            out.put("scope", scope.id());
            out.put("trigger", trigger.id());
            out.put("block_use", blockUse());
            out.put("block_mode", (blockMode != null ? blockMode : UseBlockMode.NONE).id());
            return out;
        }
    }
}
