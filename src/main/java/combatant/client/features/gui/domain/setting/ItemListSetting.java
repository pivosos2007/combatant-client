/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.setting;

import combatant.client.features.gui.domain.SettingKey;

import java.util.List;
import java.util.Objects;

/** Immutable ordered item-id list setting model. */
public record ItemListSetting(SettingKey key, String persistedName, List<String> entries,
                              SettingAvailability availability) implements Setting {

    public ItemListSetting {
        SettingSupport.require(key, persistedName, availability);
        entries = List.copyOf(Objects.requireNonNull(entries, "entries"));
        for (String entry : entries) Objects.requireNonNull(entry, "list entry");
    }

    public record SetEntries(SettingKey key, List<String> entries) implements SettingEdit {
        public SetEntries {
            SettingSupport.key(key);
            entries = List.copyOf(Objects.requireNonNull(entries, "entries"));
            for (String entry : entries) Objects.requireNonNull(entry, "list entry");
        }
    }
}
