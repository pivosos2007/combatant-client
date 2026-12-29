/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter.config;

import combatant.client.config.SettingDef;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.FilePathValue;
import combatant.client.config.values.StringValue;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.setting.Setting;
import combatant.client.features.gui.domain.setting.SettingEdit;
import combatant.client.features.gui.domain.setting.TextSetting;

import java.util.List;

final class TextSettingType implements ConfigSettingType {

    @Override
    public boolean supports(SettingDef def, ConfigValue<?> value) {
        return value instanceof StringValue && !(value instanceof FilePathValue);
    }

    @Override
    public List<? extends Setting> read(ConfigBinding binding) {
        StringValue value = (StringValue) binding.value();
        return List.of(new TextSetting(ConfigSettingSupport.key(binding, binding.def().getId()),
                value.getName(), value.get(), ConfigSettingSupport.availability(value)));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Override
    public EditReceipt apply(ConfigBinding binding, Setting setting, SettingEdit edit) {
        if (!(setting instanceof TextSetting) || !(edit instanceof TextSetting.SetText text)) {
            return ConfigSettingSupport.wrongKind(edit.key());
        }
        return ConfigSettingSupport.receipt(((ConfigValue) binding.value()).set(text.value()));
    }
}
