/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.input;

// TODO: Extend pointer events with movement, drag, capture and cancellation semantics using the existing Combatant input abstraction; preserve correct button identity and coordinate space.
public record UiPointerEvent(float x, float y, int button) implements UiControlEvent {
}
