/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.input;

import java.util.List;

/**
 * Immutable set of keys that must be pressed together to satisfy an input binding.
 */
public record InputChord(List<InputKey> keys) {
    public static final InputChord EMPTY = new InputChord(List.of());

    public InputChord {
        keys = keys == null ? List.of() : List.copyOf(keys);
    }

    public static InputChord parse(String serialized) {
        return InputKeyCatalog.parseChord(serialized);
    }

    public boolean isEmpty() {
        return keys.isEmpty();
    }

    public String serialize() {
        return keys.isEmpty() ? "NONE" : InputKeyCatalog.serializeChord(keys);
    }

    public boolean isHeld(InputState state) {
        if (keys.isEmpty()) return false;
        for (InputKey key : keys) {
            if (!state.isPressed(key)) return false;
        }
        return true;
    }
}
