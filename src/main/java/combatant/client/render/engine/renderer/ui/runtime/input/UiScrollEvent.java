/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.input;

// TODO: Support nested scroll routing and propagation when a child cannot consume the requested delta, while respecting modal overlays and viewport input ownership.
public record UiScrollEvent(float x, float y, double amountX, double amountY) {
}
