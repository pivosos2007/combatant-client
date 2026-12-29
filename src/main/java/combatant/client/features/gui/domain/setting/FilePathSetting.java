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

/** Immutable file-path text setting with accepted extensions. */
public record FilePathSetting(SettingKey key, String persistedName, String value, List<String> extensions,
                              SettingAvailability availability) implements Setting {

    public FilePathSetting {
        SettingSupport.require(key, persistedName, availability);
        Objects.requireNonNull(value, "value");
        extensions = List.copyOf(Objects.requireNonNull(extensions, "extensions"));
    }

    public record SetPath(SettingKey key, String value) implements SettingEdit {
        public SetPath {
            SettingSupport.key(key);
            Objects.requireNonNull(value, "value");
        }
    }
}
