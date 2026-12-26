/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.main;

import combatant.client.config.model.MutationResult;
import combatant.client.config.model.Reason;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.ItemCooldownRulesValue;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Generic reset-to-default support built on the public {@link ConfigValue} API.
 * Every mutation still passes through value normalization, owner-thread checks and edit gates.
 */
public final class SettingResetController {
    private SettingResetController() { }

    public enum ResetOutcome {
        APPLIED,
        ALREADY_DEFAULT,
        BLOCKED,
        UNSUPPORTED,
        FAILED
    }

    public record ResetResult(ResetOutcome outcome, Reason reason) {
        public boolean applied() {
            return outcome == ResetOutcome.APPLIED;
        }
    }

    public record SectionResetSummary(int reset, int alreadyDefault, int blocked, int unsupported, int failed,
                                      List<Reason> blockingReasons) {
        public boolean changed() {
            return reset > 0;
        }

        public int skipped() {
            return blocked + unsupported + failed;
        }
    }

    public static boolean isDefault(ConfigValue<?> value) {
        if (value == null) return true;
        if (value instanceof ItemCooldownRulesValue) return true; // complex rule map without a generic baseline
        Object current = value.get();
        Object fallback = value.getDefault();
        return valuesEqual(current, fallback);
    }

    public static ResetResult resetValue(ConfigValue<?> value) {
        if (value == null) return new ResetResult(ResetOutcome.UNSUPPORTED, null);
        if (value instanceof ItemCooldownRulesValue) {
            return new ResetResult(ResetOutcome.UNSUPPORTED, Reason.of("value.reset_unsupported", value.getName()));
        }
        if (isDefault(value)) return new ResetResult(ResetOutcome.ALREADY_DEFAULT, null);
        Reason blocked = value.blockingReason();
        if (blocked != null) return new ResetResult(ResetOutcome.BLOCKED, blocked);
        Object fallback = value.getDefault();
        if (fallback == null) {
            return new ResetResult(ResetOutcome.UNSUPPORTED, Reason.of("value.reset_unsupported", value.getName()));
        }
        final MutationResult mutation;
        try {
            mutation = setRaw(value, fallback);
        } catch (ClassCastException mismatch) {
            return new ResetResult(ResetOutcome.UNSUPPORTED, Reason.of("value.reset_unsupported", value.getName()));
        } catch (RuntimeException failure) {
            return new ResetResult(ResetOutcome.FAILED, Reason.of("value.reset_failed", value.getName()));
        }
        if (mutation == null) return new ResetResult(ResetOutcome.FAILED, Reason.of("value.reset_failed", value.getName()));
        return switch (mutation.outcome()) {
            case APPLIED -> new ResetResult(ResetOutcome.APPLIED, null);
            case UNCHANGED -> new ResetResult(ResetOutcome.ALREADY_DEFAULT, null);
            case PROHIBITED -> new ResetResult(ResetOutcome.BLOCKED, mutation.reason());
            case INVALID -> new ResetResult(ResetOutcome.UNSUPPORTED, mutation.reason());
            case FAILED -> new ResetResult(ResetOutcome.FAILED, mutation.reason());
        };
    }

    /**
     * Resets every non-default value in a section. Values whose edit gate is currently closed are
     * retried after other resets in case their dependency was just restored; unresolved blocks are
     * reported without failing the rest. The save callback runs once when anything changed.
     */
    public static SectionResetSummary resetAll(List<ConfigValue<?>> values, Runnable save) {
        if (values == null || values.isEmpty()) return new SectionResetSummary(0, 0, 0, 0, 0, List.of());
        Set<ConfigValue<?>> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<ConfigValue<?>> pending = new ArrayList<>();
        int alreadyDefault = 0;
        for (ConfigValue<?> value : values) {
            if (value == null || !seen.add(value)) continue;
            if (isDefault(value)) {
                alreadyDefault++;
                continue;
            }
            pending.add(value);
        }
        int reset = 0;
        int unsupported = 0;
        int failed = 0;
        int maxPasses = pending.size() + 2;
        for (int pass = 0; pass < maxPasses && !pending.isEmpty(); pass++) {
            List<ConfigValue<?>> retry = new ArrayList<>();
            boolean progress = false;
            for (ConfigValue<?> value : pending) {
                ResetResult result = resetValue(value);
                switch (result.outcome()) {
                    case APPLIED -> {
                        reset++;
                        progress = true;
                    }
                    case ALREADY_DEFAULT -> {
                        alreadyDefault++;
                        progress = true;
                    }
                    case BLOCKED -> retry.add(value);
                    case UNSUPPORTED -> {
                        unsupported++;
                        progress = true;
                    }
                    case FAILED -> {
                        failed++;
                        progress = true;
                    }
                }
            }
            pending = retry;
            if (!progress) break;
        }
        int blocked = pending.size();
        List<Reason> reasons = new ArrayList<>();
        for (ConfigValue<?> value : pending) {
            ResetResult result = resetValue(value);
            Reason reason = result.reason() != null ? result.reason()
                    : value.blockingReason() != null ? value.blockingReason()
                    : Reason.of("value.restricted", value.getName());
            if (!reasons.contains(reason)) reasons.add(reason);
        }
        if (reset > 0 && save != null) save.run();
        return new SectionResetSummary(reset, alreadyDefault, blocked, unsupported, failed, List.copyOf(reasons));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static MutationResult setRaw(ConfigValue value, Object candidate) {
        return value.set(candidate);
    }

    public static boolean valuesEqual(Object left, Object right) {
        if (left == right) return true;
        if (left == null || right == null) return false;
        if (left instanceof Set<?> leftSet && right instanceof Set<?> rightSet) {
            if (leftSet.size() != rightSet.size()) return false;
            if (leftSet.isEmpty()) return true;
            List<Object> unmatched = new ArrayList<>(rightSet);
            for (Object leftElement : leftSet) {
                int match = -1;
                for (int i = 0; i < unmatched.size(); i++) {
                    if (valuesEqual(leftElement, unmatched.get(i))) {
                        match = i;
                        break;
                    }
                }
                if (match < 0) return false;
                int last = unmatched.size() - 1;
                if (match != last) unmatched.set(match, unmatched.get(last));
                unmatched.remove(last);
            }
            return unmatched.isEmpty();
        }
        if (left instanceof Map<?, ?> leftMap && right instanceof Map<?, ?> rightMap) {
            if (leftMap.size() != rightMap.size()) return false;
            for (var entry : leftMap.entrySet()) {
                if (!rightMap.containsKey(entry.getKey())) return false;
                if (!valuesEqual(entry.getValue(), rightMap.get(entry.getKey()))) return false;
            }
            return true;
        }
        if (left.getClass().isArray() && right.getClass().isArray()) {
            int length = Array.getLength(left);
            if (length != Array.getLength(right)) return false;
            for (int i = 0; i < length; i++) {
                if (!valuesEqual(Array.get(left, i), Array.get(right, i))) return false;
            }
            return true;
        }
        if (left instanceof Iterable<?> leftIterable && right instanceof Iterable<?> rightIterable) {
            var a = leftIterable.iterator();
            var b = rightIterable.iterator();
            while (a.hasNext() && b.hasNext()) {
                if (!valuesEqual(a.next(), b.next())) return false;
            }
            return !a.hasNext() && !b.hasNext();
        }
        return Objects.equals(left, right);
    }
}
