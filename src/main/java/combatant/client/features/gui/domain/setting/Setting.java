/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.setting;

import combatant.client.features.gui.domain.SettingKey;

/** Common immutable contract for every concrete setting value model. */
public interface Setting {

    SettingKey key();

    String persistedName();

    SettingAvailability availability();
}
