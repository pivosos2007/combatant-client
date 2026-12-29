/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.profile;

import combatant.client.features.gui.domain.DataValue;

import java.util.Objects;

/** One value-level difference between current state and a selected profile. */
public record ProfileChange(String key, DataValue currentValue, DataValue selectedValue, ProfileChangeKind kind) {
    public ProfileChange {
        if (key == null || key.isBlank()) key = "";
        kind = Objects.requireNonNullElse(kind, ProfileChangeKind.CHANGED);
    }
}
