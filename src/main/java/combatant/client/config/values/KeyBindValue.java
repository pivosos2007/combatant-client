/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.LoadResult;
import combatant.client.input.InputChord;
import combatant.client.input.InputKeyCatalog;

import java.util.Locale;

public class KeyBindValue extends ConfigValue<String> {

    private static final InputChord EMPTY_CHORD = new InputChord(java.util.List.of());
    private volatile InputChord cachedChord;

    public KeyBindValue(String name, String def) {
        super(name, validOrNone(def));
        this.cachedChord = parseOrEmpty(this.value);
    }

    @Override
    protected void writeValue(String next) {
        super.writeValue(next);
        this.cachedChord = parseOrEmpty(next);
    }

    private static InputChord parseOrEmpty(String serialized) {
        return (serialized == null || "NONE".equalsIgnoreCase(serialized))
                ? EMPTY_CHORD
                : InputKeyCatalog.parseChord(serialized);
    }

    @Override
    public Object toJson() {
        return value;
    }

    @Override
    public LoadResult fromJson(Object json) {
        return json instanceof String s ? applyLoaded(s) : LoadResult.ignored();
    }

    @FunctionalInterface
    interface CommitGuard {
        boolean allows(String candidate);
    }

    private CommitGuard commitGuard;

    /** Rejects candidate chords before commit; installed by the owning ActionBind while attached. */
    void installCommitGuard(CommitGuard guard) {
        this.commitGuard = guard;
    }

    @Override protected String normalizeValue(String candidate) {
        String canonical = canonical(candidate);
        CommitGuard guard = commitGuard;
        if (guard == null || guard.allows(canonical)) {
            return canonical;
        }
        throw new IllegalArgumentException("Binding id owned by another bind: " + getName());
    }

    public boolean isNone() {
        return "NONE".equalsIgnoreCase(value);
    }

    public InputChord chord() {
        InputChord cached = cachedChord;
        return cached != null ? cached : EMPTY_CHORD;
    }

    static String validOrNone(String def) {
        try {
            return canonical(def);
        } catch (IllegalArgumentException e) {
            return "NONE";
        }
    }

    static String canonical(String candidate) {
        String v = candidate == null ? "" : candidate.trim();
        if (v.isEmpty() || v.equalsIgnoreCase("NONE")) return "NONE";
        if (!InputKeyCatalog.isValidChord(v)) {
            throw new IllegalArgumentException("Invalid key chord: " + v.toUpperCase(Locale.ROOT));
        }
        return InputKeyCatalog.serializeChord(InputKeyCatalog.parseChord(v).keys());
    }
}
