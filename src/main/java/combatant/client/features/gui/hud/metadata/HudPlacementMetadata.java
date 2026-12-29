/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.metadata;

import combatant.client.render.engine.hud.HudAnchor;
import combatant.client.render.engine.hud.HudRenderSpace;
import java.util.Objects;

/** Resolved HUD host placement independent of annotation reading. */
public record HudPlacementMetadata(HudAnchor anchor, HudRenderSpace renderSpace) {
    public HudPlacementMetadata {
        Objects.requireNonNull(anchor, "anchor");
        Objects.requireNonNull(renderSpace, "renderSpace");
    }
}
