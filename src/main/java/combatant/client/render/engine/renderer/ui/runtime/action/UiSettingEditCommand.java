/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.action;

import combatant.client.config.values.GradientValue;
import combatant.client.config.values.ItemCooldownRulesValue.Rule;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Detached setting edit operations. All identifiers and revisions are exact signed 64-bit
 * integers. The producer submits commands in sequence on the owner, not through the
 * replaceable visual result mailbox. Neither a native edit nor a model reference crosses
 * this boundary. A successful begin uses its sequence as the new binding-local edit ID.
 */
public sealed interface UiSettingEditCommand permits UiSettingEditCommand.Begin,
        UiSettingEditCommand.Preview, UiSettingEditCommand.Commit, UiSettingEditCommand.Cancel,
        UiSettingEditCommand.Apply {
    long bindingId();
    long sequence();

    record Begin(long bindingId, long sequence, long expectedRevision) implements UiSettingEditCommand { }
    record Preview(long bindingId, long sequence, long editId, Value value) implements UiSettingEditCommand { }
    record Commit(long bindingId, long sequence, long editId) implements UiSettingEditCommand { }
    record Cancel(long bindingId, long sequence, long editId) implements UiSettingEditCommand { }

    /** One complete replacement at the observed model revision; requires an idle binding.
     * No transient edit handle or draft is created and only one sequence is consumed. */
    record Apply(long bindingId, long sequence, long expectedRevision, Value value) implements UiSettingEditCommand { }

    /** Exact scalar and explicitly supported structured kinds; no arbitrary live object payload. */
    sealed interface Value permits Bool, Int32, Int64, Float32, Float64, Text, BooleanGroup, Color, StringList, ColorList, CooldownRules, Gradient { }
    record Bool(boolean value) implements Value { }
    record Int32(int value) implements Value { }
    record Int64(long value) implements Value { }
    record Float32(float value) implements Value { }
    record Float64(double value) implements Value { }
    record Text(String value) implements Value { }

    /** Straight ARGB fallback bits; rainbow mode does not sample the animated color. */
    record Color(int argb, boolean rainbow) implements Value { }

    /** One detached immutable linear-gradient proposal; model-specific limits are checked at admission. */
    record Gradient(GradientValue.Spec spec) implements Value {
        public Gradient {
            if (spec == null) throw new IllegalArgumentException("Missing gradient specification");
        }
    }

    /** Complete ordered replacement, detached from the producer. */
    record StringList(List<String> values) implements Value {
        public static final int MAX_ENTRIES = 256;
        public static final int MAX_ENTRY_UNITS = 256;

        public StringList {
            if (values == null || values.size() > MAX_ENTRIES) throw new IllegalArgumentException("Invalid string list");
            var seen = new HashSet<String>();
            for (String value : values) {
                if (!validEntry(value) || !seen.add(value)) throw new IllegalArgumentException("Invalid string list entry");
            }
            values = List.copyOf(values);
        }

        static boolean validEntry(Object value) {
            return value instanceof String text && !text.isBlank() && text.length() <= MAX_ENTRY_UNITS;
        }
    }

    record ColorListEntry(String id, Color override) { }

    /** Complete ordered replacement. A null override inherits the model's fallback. */
    record ColorList(List<ColorListEntry> entries) implements Value {
        public static final int MAX_ENTRIES = StringList.MAX_ENTRIES;
        public static final int MAX_ID_UNITS = StringList.MAX_ENTRY_UNITS;

        public ColorList {
            if (entries == null || entries.size() > MAX_ENTRIES) throw new IllegalArgumentException("Invalid color list");
            var seen = new HashSet<String>();
            for (Object raw : entries) {
                if (!(raw instanceof ColorListEntry entry) || !StringList.validEntry(entry.id())
                        || !seen.add(entry.id())) throw new IllegalArgumentException("Invalid color list entry");
            }
            entries = List.copyOf(entries);
        }
    }

    /** Detached semantic rule, not a reference to its owning ConfigValue. */
    record CooldownRuleEntry(String id, Rule rule) { }

    /** Complete ordered replacement; a missing ID removes the rule, an empty list clears all.
     * Range validation and canonical ID collision checks remain at the model boundary. */
    record CooldownRules(List<CooldownRuleEntry> entries) implements Value {
        public static final int MAX_ENTRIES = StringList.MAX_ENTRIES;
        public static final int MAX_ID_UNITS = StringList.MAX_ENTRY_UNITS;

        public CooldownRules {
            if (entries == null || entries.size() > MAX_ENTRIES) {
                throw new IllegalArgumentException("Invalid cooldown rules");
            }
            var seen = new HashSet<String>();
            for (Object raw : entries) {
                if (!(raw instanceof CooldownRuleEntry entry) || !StringList.validEntry(entry.id())
                        || entry.rule() == null || !seen.add(entry.id())) {
                    throw new IllegalArgumentException("Invalid cooldown rule entry");
                }
            }
            entries = List.copyOf(entries);
        }
    }

    /** Full group proposal, not a series of per-option writes. No caller-owned collection
     * survives construction. The wire codec admits only bounded ordered key/boolean pairs. */
    record BooleanGroup(Map<String, Boolean> values) implements Value {
        public static final int MAX_OPTIONS = 256;
        public static final int MAX_KEY_UNITS = 256;

        public BooleanGroup {
            if (!valid(values)) throw new IllegalArgumentException("Invalid boolean group proposal");
            values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
        }

        static boolean valid(Map<?, ?> values) {
            if (values == null || values.size() > MAX_OPTIONS) return false;
            for (var entry : values.entrySet()) {
                if (!(entry.getKey() instanceof String key) || key.isBlank()
                        || key.length() > MAX_KEY_UNITS || !(entry.getValue() instanceof Boolean)) return false;
            }
            return true;
        }
    }

    /** Bounds new text proposals, independently of the model's own normalization limits. */
    int MAX_TEXT_UNITS = 65_536;

    /**
     * Echoes the request for correlation. acceptedThrough is the last consumed sequence of
     * this binding (zero for a foreign binding). editId is nonzero only for a successful begin.
     * Admitted semantic failures consume their sequence; ordering, identity, busy and
     * already-closed binding rejection do not.
     */
    record Reply(long bindingId, long sequence, long acceptedThrough,
                 UiSettingBinding.Result result, long editId) { }
}
