/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/** Presentation-free identity and grouping metadata for one module. */
public record ModuleDescriptor(String id, String categoryId, String subcategoryId, String subcategoryKey,
                               List<String> aliases, boolean listed, String descriptionKey, String displayName) {

    public ModuleDescriptor(String id, String categoryId, String subcategoryId, String subcategoryKey,
                            List<String> aliases, boolean listed, String descriptionKey) {
        this(id, categoryId, subcategoryId, subcategoryKey, aliases, listed, descriptionKey, id);
    }

    public ModuleDescriptor {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Module id must not be blank");
        id = id.trim().toLowerCase(Locale.ROOT);
        if (categoryId == null || categoryId.isBlank()) {
            throw new IllegalArgumentException("Module category must not be blank");
        }
        categoryId = categoryId.trim().toLowerCase(Locale.ROOT);
        subcategoryId = subcategoryId == null || subcategoryId.isBlank()
                ? "" : subcategoryId.trim().toLowerCase(Locale.ROOT);
        subcategoryKey = subcategoryKey == null || subcategoryKey.isBlank() ? "" : subcategoryKey.trim();
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
        Set<String> seen = new HashSet<>();
        for (String alias : aliases) {
            if (alias == null || alias.isBlank()) throw new IllegalArgumentException("Module alias must not be blank");
            if (!seen.add(alias.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Duplicate module alias: " + alias);
            }
        }
        descriptionKey = descriptionKey == null || descriptionKey.isBlank() ? null : descriptionKey.trim();
        displayName = displayName == null || displayName.isBlank() ? id : displayName.trim();
    }

    public String displayNameKey() { return "module." + id; }
}
