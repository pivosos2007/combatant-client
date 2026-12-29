/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter.config;

import combatant.client.config.SettingDef;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.setting.BooleanSetting;
import combatant.client.features.gui.domain.setting.Setting;
import combatant.client.features.gui.domain.setting.SettingEdit;

import java.util.List;

final class BooleanSettingType implements ConfigSettingType {

    @Override
    public boolean supports(SettingDef def, ConfigValue<?> value) {
        return value instanceof BooleanValue;
    }

    @Override
    public List<? extends Setting> read(ConfigBinding binding) {
        BooleanValue value = (BooleanValue) binding.value();
        return List.of(new BooleanSetting(ConfigSettingSupport.key(binding, binding.def().getId()),
                value.getName(), value.get(), ConfigSettingSupport.availability(value)));
    }

    @Override
    public EditReceipt apply(ConfigBinding binding, Setting setting, SettingEdit edit) {
        if (!(setting instanceof BooleanSetting) || !(edit instanceof BooleanSetting.Toggle toggle)) {
            return ConfigSettingSupport.wrongKind(edit.key());
        }
        return ConfigSettingSupport.receipt(((BooleanValue) binding.value()).set(toggle.value()));
    }
}
