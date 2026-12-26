/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.misc;

import combatant.client.input.*;
import combatant.client.input.event.KeyboardInputEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class KeySoundsTest {
    private static KeyboardInputEvent event(InputAction action, boolean screen, boolean text) {
        return new KeyboardInputEvent(new InputKey(65, 65, InputDevice.KEYBOARD, "A"), action,
                InputModifiers.NONE, new InputFocus.Snapshot(screen, text));
    }

    @Test
    void playsOnlyInitialGamePresses() {
        assertTrue(KeySounds.accepts(event(InputAction.PRESS, false, false)));
        assertFalse(KeySounds.accepts(event(InputAction.REPEAT, false, false)));
        assertFalse(KeySounds.accepts(event(InputAction.RELEASE, false, false)));
        assertFalse(KeySounds.accepts(event(InputAction.PRESS, true, false)));
        assertFalse(KeySounds.accepts(event(InputAction.PRESS, false, true)));
        var cancelled = event(InputAction.PRESS, false, false);
        cancelled.cancel();
        assertFalse(KeySounds.accepts(cancelled));
    }
}
