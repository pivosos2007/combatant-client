/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.action;

// TODO: Retain a common dispatch contract for control events and feature actions, including validation and error isolation where needed.
@FunctionalInterface
public interface UiAction {
    boolean run(UiActionContext context);
}
