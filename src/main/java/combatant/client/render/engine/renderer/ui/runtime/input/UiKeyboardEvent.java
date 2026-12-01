/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.input;

// TODO: Integrate keyboard events into runtime dispatch with focus ownership, modifiers, repeat and text-input separation.
public record UiKeyboardEvent(int keyCode, int scanCode, int modifiers) {
}
