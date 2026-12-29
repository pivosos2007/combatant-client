/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter.config;

import combatant.client.config.SettingDef;
import combatant.client.config.values.ConfigValue;
import combatant.client.features.gui.domain.GuiOwner;

/** One config-backed setting declaration bound to its owner and value. */
public record ConfigBinding(GuiOwner owner, SettingDef def, ConfigValue<?> value) {

    public ConfigBinding {
        if (owner == null) throw new IllegalArgumentException("owner");
        if (value == null) throw new IllegalArgumentException("value");
    }
}
