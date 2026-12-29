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

/** Immutable section of an option-group setting; each section is its own keyed model. */
public record OptionGroupSetting(SettingKey key, String persistedName, String groupId,
                                 List<SettingOptionState> options,
                                 SettingAvailability availability) implements Setting {

    public OptionGroupSetting {
        SettingSupport.require(key, persistedName, availability);
        groupId = Objects.requireNonNull(groupId, "groupId");
        options = List.copyOf(Objects.requireNonNull(options, "options"));
    }

    public record SetOption(SettingKey key, String optionId, boolean selected) implements SettingEdit {
        public SetOption {
            SettingSupport.key(key);
            if (optionId == null || optionId.isBlank()) {
                throw new IllegalArgumentException("Option id must not be blank");
            }
        }
    }
}
