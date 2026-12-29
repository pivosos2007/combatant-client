/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.setting;

import combatant.client.features.gui.domain.SettingKey;

/** Open marker for typed edit requests defined by each concrete setting class. */
public interface SettingEdit {

    SettingKey key();
}
