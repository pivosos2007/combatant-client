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

    public KeyBindValue(String name, String def) {
        super(name, validOrNone(def));
    }

    @Override
    public Object toJson() {
        return value;
    }

    @Override
    public LoadResult fromJson(Object json) {
        return json instanceof String s ? applyLoaded(s) : LoadResult.ignored();
    }

    @Override protected String normalizeValue(String candidate) {
        return canonical(candidate);
    }

    public boolean isNone() {
        return "NONE".equalsIgnoreCase(value);
    }

    public InputChord chord() {
        return isNone() ? new InputChord(java.util.List.of()) : InputKeyCatalog.parseChord(value);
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
