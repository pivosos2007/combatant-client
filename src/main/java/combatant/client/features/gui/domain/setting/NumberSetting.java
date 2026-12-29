/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.setting;

import combatant.client.features.gui.domain.SettingKey;

import java.util.Objects;

/** Immutable numeric setting model with explicit bounds and numeric family. */
public record NumberSetting(SettingKey key, String persistedName, double value, NumericRange range,
                            boolean integer, SettingAvailability availability) implements Setting {

    public NumberSetting {
        SettingSupport.require(key, persistedName, availability);
        Objects.requireNonNull(range, "range");
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Setting number must be finite");
        value = range.clamp(value);
    }

    public record Set(SettingKey key, double value) implements SettingEdit {
        public Set {
            SettingSupport.key(key);
            if (!Double.isFinite(value)) throw new IllegalArgumentException("Edit number must be finite");
        }
    }
}
