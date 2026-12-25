/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.asset;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;

/**
 * Supplies custom asset references for a registered asset type.
 * A legacy provider may return null to delegate to the built-in fallback. A scoped provider
 * returning null marks its resource absent; it must never return a live resource or GPU handle.
 */
@FunctionalInterface
public interface UiAssetProvider {
    UiAssetRef resolve(UiProps props, String type, String id, float intrinsicWidth, float intrinsicHeight);
}
