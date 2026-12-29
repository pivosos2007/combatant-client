/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.hud;

import java.util.Objects;

/** Stable semantic identity and classification of one HUD element. */
public record HudElementDescriptor(String id, HudElementKind kind, String titleKey, boolean supportsPreview) {
    public HudElementDescriptor {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("HUD element id must not be blank");
        id = id.trim();
        Objects.requireNonNull(kind, "kind");
        if (titleKey == null || titleKey.isBlank()) {
            titleKey = (kind == HudElementKind.DRAGGABLE ? "hud.draggable." : "hud.static.") + id;
        }
    }
}
