/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleSubcategory;
import java.util.List;
import java.util.Objects;

/** Resolved, presentation-free module identity metadata. */
public record ModuleMetadata(String id, String displayName, List<String> aliases,
                             String description, ModuleCategory category,
                             ModuleSubcategory subcategory, String subcategoryId,
                             boolean listed, boolean enabledByDefault) {
    public ModuleMetadata {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayName, "displayName");
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(subcategory, "subcategory");
        aliases = List.copyOf(aliases);
        subcategoryId = subcategoryId == null ? "" : subcategoryId.trim();
    }
}
