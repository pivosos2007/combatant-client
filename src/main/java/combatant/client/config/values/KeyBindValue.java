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
import combatant.client.input.InputChord;
import combatant.client.input.InputKeyCatalog;

import java.util.Locale;

/**
 * Persisted key-chord configuration value backed by a parsed {@link InputChord}.
 * Serializes to canonical chord strings (or {@code "NONE"}) for backward-compatible JSON storage.
 */
public class KeyBindValue extends ConfigValue<String> {

    private volatile InputChord chord;

    public KeyBindValue(String name, String def) {
        super(name, canonicalOrNone(def));
        this.chord = InputKeyCatalog.parseChord(this.value);
    }

    private static String canonicalOrNone(String raw) {
        if (raw == null || raw.isBlank()) return "NONE";
        String trimmed = raw.trim().toUpperCase(Locale.ROOT);
        if ("NONE".equals(trimmed)) return "NONE";
        if (!InputKeyCatalog.isValidChord(trimmed)) return "NONE";
        InputChord parsed = InputKeyCatalog.parseChord(trimmed);
        return parsed.isEmpty() ? "NONE" : parsed.serialize();
    }

    public InputChord chord() {
        InputChord current = this.chord;
        if (current == null) {
            current = InputKeyCatalog.parseChord(this.value);
            this.chord = current;
        }
        return current;
    }

    public void setChord(InputChord newChord) {
        InputChord normalized = newChord == null ? InputChord.EMPTY : newChord;
        set(normalized.serialize());
    }

    public void clear() {
        set("NONE");
    }

    public MutationResult set(String candidate, MutationPolicy policy) {
        if (candidate == null || candidate.isBlank() || "NONE".equalsIgnoreCase(candidate.trim())) {
            boolean wasNone = isNone();
            set("NONE");
            return wasNone ? MutationResult.unchanged() : MutationResult.applied();
        }
        String trimmed = candidate.trim().toUpperCase(Locale.ROOT);
        if (!InputKeyCatalog.isValidChord(trimmed)) {
            return MutationResult.invalid(SettingReason.literal("Invalid key chord: " + candidate));
        }
        String canonical = InputKeyCatalog.parseChord(trimmed).serialize();
        if (canonical.equals(this.value)) {
            return MutationResult.unchanged();
        }
        set(canonical);
        return MutationResult.applied();
    }

    @Override
    public Object toJson() {
        return value;
    }

    @Override
    public void fromJson(Object json) {
        if (json instanceof String s) {
            if (s.isBlank() || "NONE".equalsIgnoreCase(s.trim()) || InputKeyCatalog.isValidChord(s)) {
                set(s);
            }
        }
    }

    @Override
    protected String normalizeValue(String candidate) {
        String normalized = canonicalOrNone(super.normalizeValue(candidate));
        this.chord = InputKeyCatalog.parseChord(normalized);
        return normalized;
    }

    public boolean isNone() {
        return chord().isEmpty();
    }
}
