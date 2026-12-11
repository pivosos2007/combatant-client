/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.input;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class InputKeyCatalogAndStateTest {

    @Test
    void scancodeLookupAndRoundtripPreserveValidKeysAndRejectNonPositive() {
        InputKey scancode4 = InputKeyCatalog.fromName("SCANCODE_4");
        assertNotNull(scancode4);
        assertEquals("A", scancode4.canonicalName());

        InputKey scancode300 = InputKeyCatalog.fromName("SCANCODE_300");
        assertNotNull(scancode300);
        assertEquals("SCANCODE_300", scancode300.canonicalName());
        assertTrue(InputKeyCatalog.isValidChord("SCANCODE_300"));

        InputChord parsed = InputKeyCatalog.parseChord("SCANCODE_300");
        assertEquals("SCANCODE_300", InputKeyCatalog.serializeChord(parsed.keys()));

        assertNull(InputKeyCatalog.fromName("SCANCODE_0"));
        assertNull(InputKeyCatalog.fromName("SCANCODE_-1"));
        assertFalse(InputKeyCatalog.isValidChord("SCANCODE_0"));
        assertFalse(InputKeyCatalog.isValidChord("SCANCODE_-1"));
    }

    @Test
    void serializeChordDeduplicatesByDeviceAndPhysicalKey() {
        InputKey aPrimary = new InputKey(InputKeys.A, InputKeys.A, InputDevice.KEYBOARD, "A");
        InputKey aDifferentLayout = new InputKey(InputKeys.A, InputKeys.Q, InputDevice.KEYBOARD, "A");

        assertEquals("A", InputKeyCatalog.serializeChord(List.of(aPrimary, aDifferentLayout)));
    }

    @Test
    void mouseEventAndInputStateGuardNonPositiveAndNullKeys() {
        InputKey invalidMouse = InputKeyCatalog.mouseEvent(-1);
        assertEquals("UNKNOWN", invalidMouse.canonicalName());

        InputState state = new InputState();
        InputKey zeroKey = new InputKey(0, 0, InputDevice.KEYBOARD, "UNKNOWN");
        InputKey negativeKey = new InputKey(-5, -5, InputDevice.KEYBOARD, "UNKNOWN");

        assertFalse(state.apply(null, InputAction.PRESS));
        assertFalse(state.apply(InputKeyCatalog.fromName("A"), null));
        assertFalse(state.apply(zeroKey, InputAction.PRESS));
        assertFalse(state.apply(negativeKey, InputAction.PRESS));
        assertFalse(state.apply(invalidMouse, InputAction.PRESS));

        assertFalse(state.isPressed(null));
        assertFalse(state.isPressed(zeroKey));
        assertFalse(state.isPressed(negativeKey));
        assertFalse(state.isPressed(null, InputKeys.A));
        assertFalse(state.isPressed(InputDevice.KEYBOARD, 0));
        assertFalse(state.isPressed(InputDevice.MOUSE, -1));
    }
}
