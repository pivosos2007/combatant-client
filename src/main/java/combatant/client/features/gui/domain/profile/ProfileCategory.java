/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.profile;

import java.util.Locale;

/** Profile categories preserved from the persisted profile protocol. */
public enum ProfileCategory {
    MODULES("modules", 0),
    HUD("hud", 1),
    THEMES("themes", 2);

    private final String key;
    private final int wireId;

    ProfileCategory(String key, int wireId) {
        this.key = key;
        this.wireId = wireId;
    }

    public String key() { return key; }

    public int wireId() { return wireId; }

    public static ProfileCategory fromKey(String value) {
        if (value == null) return MODULES;
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        for (ProfileCategory category : values()) {
            if (category.key.equals(normalized) || category.name().toLowerCase(Locale.ROOT).equals(normalized)) {
                return category;
            }
        }
        return MODULES;
    }
}
