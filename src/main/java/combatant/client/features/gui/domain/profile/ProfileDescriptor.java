/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.profile;

import java.util.Objects;

/** Immutable metadata identity of a stored profile. */
public record ProfileDescriptor(String id, String name, ProfileCategory category, String author,
                                long createdAt, long updatedAt, int formatVersion, String combatantVersion) {
    public ProfileDescriptor {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Profile id must not be blank");
        if (name == null || name.isBlank()) name = id;
        Objects.requireNonNull(category, "category");
        if (author == null || author.isBlank()) author = "Unknown";
        if (formatVersion <= 0) throw new IllegalArgumentException("Profile format version must be positive");
        combatantVersion = combatantVersion == null ? "" : combatantVersion;
    }
}
