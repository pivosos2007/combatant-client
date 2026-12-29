/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain;

import java.util.Objects;

/** Immutable input-relevant view of the active GUI presentation surface. */
public record GuiInputSnapshot(GuiSurface surface, String activeSectionId,
                               boolean keybindsBlocked, boolean sectionBlocksMovement,
                               boolean relationsMovementBlocked) {
    public GuiInputSnapshot {
        Objects.requireNonNull(surface, "surface");
        activeSectionId = activeSectionId == null ? "" : activeSectionId;
    }

    public static GuiInputSnapshot quiescent() {
        return new GuiInputSnapshot(GuiSurface.OTHER, "", false, false, false);
    }
}
