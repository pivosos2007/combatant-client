/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter.config;

import combatant.client.config.SettingDef;
import combatant.client.config.values.ConfigValue;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.setting.Setting;
import combatant.client.features.gui.domain.setting.SettingEdit;

import java.util.List;

/** Per-setting-type adapter from config declarations/values to pure domain models. */
public interface ConfigSettingType {

    boolean supports(SettingDef def, ConfigValue<?> value);

    List<? extends Setting> read(ConfigBinding binding);

    EditReceipt apply(ConfigBinding binding, Setting setting, SettingEdit edit);
}
