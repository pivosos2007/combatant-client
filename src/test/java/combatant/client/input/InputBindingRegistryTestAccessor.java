/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.input;

public final class InputBindingRegistryTestAccessor {
    private InputBindingRegistryTestAccessor() {
    }

    public static InputBindingRegistry create(InputState state, InputFocus focus) {
        return new InputBindingRegistry(state, focus);
    }

    public static void onStateChanged(InputBindingRegistry registry, InputKey changedKey, InputFocus.Snapshot focus) {
        registry.onStateChanged(changedKey, focus);
    }
}
