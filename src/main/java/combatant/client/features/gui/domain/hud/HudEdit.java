/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.hud;

/** Open typed edit marker for HUD element state. */
public interface HudEdit {
    String elementId();

    record SetLayout(String elementId, HudLayout layout) implements HudEdit {
        public SetLayout {
            if (elementId == null || elementId.isBlank()) {
                throw new IllegalArgumentException("HUD element id must not be blank");
            }
            elementId = elementId.trim();
            if (layout == null) throw new IllegalArgumentException("HUD layout is required");
        }
    }
}
