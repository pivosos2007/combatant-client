/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Combines profile metadata with an ordered collection of owner entries.
 *
 * <p>The entry list is copied and unmodifiable. Entry objects and their nested
 * values are retained by reference. Construction does not check for duplicate
 * owner identities or null elements.
 *
 * @param meta the non-null profile metadata
 * @param entries the entries in snapshot order; null becomes an empty list
 */
public record ConfigProfileSnapshot(
        ConfigProfileMeta meta,
        List<ConfigProfileEntry> entries
) {
    /**
     * Creates a snapshot without applying it to live configuration or saving it.
     * @param meta the profile metadata
     * @param entries the entries to copy, or null for an empty list
     * @throws IllegalArgumentException if {@code meta} is null
     */
    public ConfigProfileSnapshot {
        if (meta == null) throw new IllegalArgumentException("profile meta is null");
        List<ConfigProfileEntry> copy = new ArrayList<>();
        if (entries != null) copy.addAll(entries);
        entries = Collections.unmodifiableList(copy);
    }
}
