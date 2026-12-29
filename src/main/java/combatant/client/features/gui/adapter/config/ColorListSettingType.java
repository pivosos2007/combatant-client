/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter.config;

import combatant.client.config.SettingDef;
import combatant.client.config.values.ColorListValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.features.gui.domain.DataValue;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.GuiProblem;
import combatant.client.features.gui.domain.setting.ColorListSetting;
import combatant.client.features.gui.domain.setting.Setting;
import combatant.client.features.gui.domain.setting.SettingEdit;

import java.util.List;

final class ColorListSettingType implements ConfigSettingType {

    @Override
    public boolean supports(SettingDef def, ConfigValue<?> value) {
        return value instanceof ColorListValue;
    }

    @Override
    public List<? extends Setting> read(ConfigBinding binding) {
        ColorListValue value = (ColorListValue) binding.value();
        return List.of(new ColorListSetting(ConfigSettingSupport.key(binding, binding.def().getId()),
                value.getName(), value.supportsAlpha(), DataValue.fromJava(value.toJson()),
                ConfigSettingSupport.availability(value)));
    }

    @Override
    public EditReceipt apply(ConfigBinding binding, Setting setting, SettingEdit edit) {
        if (!(setting instanceof ColorListSetting) || !(edit instanceof ColorListSetting.Replace)) {
            return ConfigSettingSupport.wrongKind(edit.key());
        }
        return EditReceipt.invalid(GuiProblem.of("gui.edit.unsupported", edit.key().canonical()));
    }
}
