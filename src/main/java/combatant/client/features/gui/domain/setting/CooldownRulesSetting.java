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

/** Immutable item-cooldown rules setting model. */
public record CooldownRulesSetting(SettingKey key, String persistedName, DataValue rules,
                                   SettingAvailability availability) implements Setting {

    public CooldownRulesSetting {
        SettingSupport.require(key, persistedName, availability);
        Objects.requireNonNull(rules, "rules");
    }

    public record Replace(SettingKey key, DataValue rules) implements SettingEdit {
        public Replace {
            SettingSupport.key(key);
            Objects.requireNonNull(rules, "rules");
        }
    }
}
