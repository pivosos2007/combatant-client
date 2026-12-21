/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.input;

/** Combatant-normalized physical key and layout shortcut key; neither is a platform scan code. */
public record UiKeyboardEvent(int physicalKey, int shortcutKey, int modifiers, boolean repeat) implements UiControlEvent {
    /** A non-repeated physical press. */
    public UiKeyboardEvent(int physicalKey, int shortcutKey, int modifiers) {
        this(physicalKey, shortcutKey, modifiers, false);
    }
}
