/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.metadata;

import combatant.client.render.engine.hud.HudAnchor;
import combatant.client.render.engine.hud.HudRenderSpace;

/** Resolved, annotation-free metadata for one HUD element. */
public record HudElementMetadata(String id, String title, String description,
                                 boolean enabledByDefault, int order,
                                 HudAnchor anchor, HudRenderSpace renderSpace) {
    public HudElementMetadata {
        id = id == null ? "" : id;
        title = title == null ? "" : title;
        description = description == null ? "" : description;
    }
}
