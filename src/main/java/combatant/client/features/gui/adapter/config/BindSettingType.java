/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter.config;

import combatant.client.config.SettingDef;
import combatant.client.config.model.MutationResult;
import combatant.client.config.model.Reason;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.KeyBindValue;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.setting.BindSetting;
import combatant.client.features.gui.domain.setting.Setting;
import combatant.client.features.gui.domain.setting.SettingEdit;
import combatant.client.input.InputKeyCatalog;

import java.util.List;

final class BindSettingType implements ConfigSettingType {

    @Override
    public boolean supports(SettingDef def, ConfigValue<?> value) {
        return value instanceof KeyBindValue;
    }

    @Override
    public List<? extends Setting> read(ConfigBinding binding) {
        KeyBindValue value = (KeyBindValue) binding.value();
        return List.of(new BindSetting(ConfigSettingSupport.key(binding, binding.def().getId()),
                value.getName(), value.serialized(), ConfigSettingSupport.availability(value)));
    }

    @Override
    public EditReceipt apply(ConfigBinding binding, Setting setting, SettingEdit edit) {
        if (!(setting instanceof BindSetting) || !(edit instanceof BindSetting.SetChord chord)) {
            return ConfigSettingSupport.wrongKind(edit.key());
        }
        KeyBindValue value = (KeyBindValue) binding.value();
        try {
            return ConfigSettingSupport.receipt(value.set(InputKeyCatalog.parseValidChord(chord.serializedChord())));
        } catch (IllegalArgumentException invalid) {
            return ConfigSettingSupport.receipt(MutationResult.invalid(
                    Reason.of("value.invalid", value.getName(), invalid.getMessage())));
        }
    }
}
