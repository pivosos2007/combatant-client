/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.setting;

import combatant.client.features.gui.domain.SettingKey;

/** Immutable color setting model; alpha support is part of this color contract. */
public record ColorSetting(SettingKey key, String persistedName, int argb, boolean alphaAllowed,
                           boolean rainbow, SettingAvailability availability) implements Setting {

    public ColorSetting {
        SettingSupport.require(key, persistedName, availability);
    }

    public record SetArgb(SettingKey key, int argb, boolean rainbow) implements SettingEdit {
        public SetArgb(SettingKey key, int argb) {
            this(key, argb, false);
        }

        public SetArgb {
            SettingSupport.key(key);
        }
    }
}
