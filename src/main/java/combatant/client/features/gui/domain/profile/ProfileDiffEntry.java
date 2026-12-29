/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.profile;

import java.util.List;
import java.util.Objects;

/** Changes grouped by one profile owner. */
public record ProfileDiffEntry(String ownerId, String displayName, List<ProfileChange> changes) {
    public ProfileDiffEntry {
        ownerId = ownerId == null ? "" : ownerId;
        if (displayName == null || displayName.isBlank()) displayName = ownerId;
        changes = List.copyOf(Objects.requireNonNull(changes, "changes"));
    }
}
