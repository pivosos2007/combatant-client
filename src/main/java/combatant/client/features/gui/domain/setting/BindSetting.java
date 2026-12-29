/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.setting;

import combatant.client.features.gui.domain.SettingKey;

import java.util.Objects;

/** Immutable key-chord binding setting model. */
public record BindSetting(SettingKey key, String persistedName, String serializedChord,
                          SettingAvailability availability) implements Setting {

    public BindSetting {
        SettingSupport.require(key, persistedName, availability);
        Objects.requireNonNull(serializedChord, "serializedChord");
    }

    public record SetChord(SettingKey key, String serializedChord) implements SettingEdit {
        public SetChord {
            SettingSupport.key(key);
            Objects.requireNonNull(serializedChord, "serializedChord");
        }
    }
}
