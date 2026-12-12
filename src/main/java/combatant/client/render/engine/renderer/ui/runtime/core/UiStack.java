/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

/** Overlay-stack specialization using the native STACK primitive, not a portal or modal layer. */
@FunctionalInterface
public interface UiStack<S extends UiContainer.Snapshot> extends UiContainer<S> {
    @Override
    default UiNodeType nodeType(S snapshot) { return UiNodeType.STACK; }
}
