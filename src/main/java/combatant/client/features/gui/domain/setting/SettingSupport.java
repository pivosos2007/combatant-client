/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.setting;

import combatant.client.features.gui.domain.SettingKey;

import java.util.Objects;

final class SettingSupport {

    private SettingSupport() { }

    static void require(SettingKey key, String persistedName, SettingAvailability availability) {
        Objects.requireNonNull(key, "key");
        if (persistedName == null || persistedName.isBlank()) {
            throw new IllegalArgumentException("Setting persisted name must not be blank");
        }
        Objects.requireNonNull(availability, "availability");
    }

    static SettingKey key(SettingKey key) {
        if (key == null) throw new IllegalArgumentException("key");
        return key;
    }
}
