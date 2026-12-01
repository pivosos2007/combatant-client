/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.action;

// TODO: Preserve stable, scoped action identity for native and scripted components; prevent collisions between repeated instances.
@FunctionalInterface
public interface UiAction {
    boolean run(UiActionContext context);
}
