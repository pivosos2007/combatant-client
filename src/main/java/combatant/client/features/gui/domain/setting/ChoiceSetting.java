/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.setting;

import combatant.client.features.gui.domain.SettingKey;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Immutable single-choice setting model. */
public record ChoiceSetting(SettingKey key, String persistedName, String selectedId,
                            List<SettingOption> options, SettingAvailability availability) implements Setting {

    public ChoiceSetting {
        SettingSupport.require(key, persistedName, availability);
        options = options == null ? List.of() : List.copyOf(options);
        Set<String> seen = new HashSet<>();
        for (SettingOption option : options) {
            Objects.requireNonNull(option, "option");
            if (!seen.add(option.id())) throw new IllegalArgumentException("Duplicate option id: " + option.id());
        }
        selectedId = selectedId == null || selectedId.isBlank() ? null : selectedId;
    }

    public record Select(SettingKey key, String optionId) implements SettingEdit {
        public Select {
            SettingSupport.key(key);
            if (optionId == null || optionId.isBlank()) {
                throw new IllegalArgumentException("Selected option id must not be blank");
            }
        }
    }
}
