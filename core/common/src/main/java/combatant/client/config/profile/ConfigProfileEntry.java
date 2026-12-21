/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Stores the configured values associated with one profile owner.
 *
 * <p>The constructor copies the map in its iteration order and exposes an unmodifiable
 * map. Keys and values are not validated, and nested values are not copied.
 * Callers requiring a detached snapshot must supply detached values.
 *
 * @param ownerId the owner identity used for matching entries; null becomes an empty string
 * @param displayName the presentation name; null or blank falls back to the owner identity
 * @param values setting keys and their stored values; null becomes an empty map
 */
public record ConfigProfileEntry(
        String ownerId,
        String displayName,
        Map<String, Object> values
) {
    public ConfigProfileEntry {
        if (ownerId == null) ownerId = "";
        if (displayName == null || displayName.isBlank()) displayName = ownerId;
        Map<String, Object> copy = new LinkedHashMap<>();
        if (values != null) copy.putAll(values);
        values = Collections.unmodifiableMap(copy);
    }
}
