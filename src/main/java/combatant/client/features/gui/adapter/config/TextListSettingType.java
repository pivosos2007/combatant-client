/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter.config;

import combatant.client.config.SettingDef;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.SetValue;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.setting.Setting;
import combatant.client.features.gui.domain.setting.SettingEdit;
import combatant.client.features.gui.domain.setting.TextListSetting;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

final class TextListSettingType implements ConfigSettingType {

    @Override
    public boolean supports(SettingDef def, ConfigValue<?> value) {
        return value instanceof SetValue;
    }

    @Override
    public List<? extends Setting> read(ConfigBinding binding) {
        SetValue value = (SetValue) binding.value();
        List<String> entries = new ArrayList<>();
        for (Object entry : (Iterable<?>) value.toJson()) entries.add((String) entry);
        return List.of(new TextListSetting(ConfigSettingSupport.key(binding, binding.def().getId()),
                value.getName(), entries, ConfigSettingSupport.availability(value)));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Override
    public EditReceipt apply(ConfigBinding binding, Setting setting, SettingEdit edit) {
        if (!(setting instanceof TextListSetting) || !(edit instanceof TextListSetting.SetEntries entries)) {
            return ConfigSettingSupport.wrongKind(edit.key());
        }
        return ConfigSettingSupport.receipt(((ConfigValue) binding.value())
                .set(new LinkedHashSet<>(entries.values())));
    }
}
