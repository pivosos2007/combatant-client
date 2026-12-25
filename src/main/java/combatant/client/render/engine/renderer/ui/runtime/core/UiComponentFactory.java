/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;
@Deprecated
// TODO: Extend the component factory contract with typed properties, composition, local state, bindings and scoped environment access. Components must be reusable independently of the host screen and visual style; retain an adapter for existing UiProps-to-UiNodeSpec factories until their consumers migrate.
@FunctionalInterface
public interface UiComponentFactory {
    UiNodeSpec create(UiProps props);
}
