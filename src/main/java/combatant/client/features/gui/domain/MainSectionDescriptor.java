/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain;

import java.util.Objects;

/** Semantic identity/order of one Main Settings contributor section. */
public record MainSectionDescriptor(String id, GuiOwner owner, String titleKey, String iconKey, int order) {
    public MainSectionDescriptor {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Main section id must not be blank");
        id = id.trim();
        Objects.requireNonNull(owner, "owner");
        if (owner.kind() != GuiOwner.Kind.MAIN) {
            throw new IllegalArgumentException("Main section owner must be MAIN");
        }
        titleKey = titleKey == null || titleKey.isBlank() ? "clickgui.settings.main." + id : titleKey;
        iconKey = iconKey == null ? "" : iconKey.trim();
    }
}
