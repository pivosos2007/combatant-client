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

/** Immutable ordered string-list setting model. */
public record TextListSetting(SettingKey key, String persistedName, List<String> values,
                              SettingAvailability availability) implements Setting {

    public TextListSetting {
        SettingSupport.require(key, persistedName, availability);
        values = List.copyOf(Objects.requireNonNull(values, "values"));
        for (String value : values) Objects.requireNonNull(value, "list entry");
    }

    public record SetEntries(SettingKey key, List<String> values) implements SettingEdit {
        public SetEntries {
            SettingSupport.key(key);
            values = List.copyOf(Objects.requireNonNull(values, "values"));
            for (String value : values) Objects.requireNonNull(value, "list entry");
        }
    }
}
