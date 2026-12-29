/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.setting;

import combatant.client.features.gui.domain.DataValue;
import combatant.client.features.gui.domain.SettingKey;

import java.util.Objects;

/** Immutable color-list setting model with its fallback alpha capability and entries. */
public record ColorListSetting(SettingKey key, String persistedName, boolean alphaAllowed,
                               DataValue entries, SettingAvailability availability) implements Setting {

    public ColorListSetting {
        SettingSupport.require(key, persistedName, availability);
        Objects.requireNonNull(entries, "entries");
    }

    public record Replace(SettingKey key, DataValue entries) implements SettingEdit {
        public Replace {
            SettingSupport.key(key);
            Objects.requireNonNull(entries, "entries");
        }
    }
}
