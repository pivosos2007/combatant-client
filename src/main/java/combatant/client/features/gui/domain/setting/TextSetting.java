/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.setting;

import combatant.client.features.gui.domain.SettingKey;

import java.util.Objects;

/** Immutable single-line text setting model. */
public record TextSetting(SettingKey key, String persistedName, String value,
                          SettingAvailability availability) implements Setting {

    public TextSetting {
        SettingSupport.require(key, persistedName, availability);
        Objects.requireNonNull(value, "value");
    }

    public record SetText(SettingKey key, String value) implements SettingEdit {
        public SetText {
            SettingSupport.key(key);
            Objects.requireNonNull(value, "value");
        }
    }
}
