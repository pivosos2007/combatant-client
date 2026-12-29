/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.setting;

import combatant.client.features.gui.domain.SettingKey;

import java.util.Objects;

/** Immutable boolean setting model. */
public record BooleanSetting(SettingKey key, String persistedName, boolean value,
                             SettingAvailability availability) implements Setting {

    public BooleanSetting {
        SettingSupport.require(key, persistedName, availability);
    }

    public record Toggle(SettingKey key, boolean value) implements SettingEdit {
        public Toggle {
            SettingSupport.key(key);
        }
    }
}
