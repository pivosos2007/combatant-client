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

/** Immutable protocol-heuristics flag group model. */
public record ProtocolHeuristicsSetting(SettingKey key, String persistedName, List<SettingOptionState> flags,
                                        SettingAvailability availability) implements Setting {

    public ProtocolHeuristicsSetting {
        SettingSupport.require(key, persistedName, availability);
        flags = List.copyOf(Objects.requireNonNull(flags, "flags"));
    }

    public record SetFlag(SettingKey key, String flagId, boolean selected) implements SettingEdit {
        public SetFlag {
            SettingSupport.key(key);
            if (flagId == null || flagId.isBlank()) throw new IllegalArgumentException("Flag id must not be blank");
        }
    }
}
