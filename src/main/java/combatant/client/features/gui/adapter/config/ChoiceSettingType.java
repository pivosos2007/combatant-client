/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter.config;

import combatant.client.config.SettingDef;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.Selection;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.setting.ChoiceSetting;
import combatant.client.features.gui.domain.setting.Setting;
import combatant.client.features.gui.domain.setting.SettingEdit;

import java.util.List;

final class ChoiceSettingType implements ConfigSettingType {

    @Override
    public boolean supports(SettingDef def, ConfigValue<?> value) {
        return value instanceof Selection<?>;
    }

    @Override
    public List<? extends Setting> read(ConfigBinding binding) {
        Selection<?> selection = (Selection<?>) binding.value();
        return List.of(new ChoiceSetting(ConfigSettingSupport.key(binding, binding.def().getId()),
                binding.value().getName(), selection.selectedId(),
                ConfigSettingSupport.options(selection), ConfigSettingSupport.availability(binding.value())));
    }

    @Override
    public EditReceipt apply(ConfigBinding binding, Setting setting, SettingEdit edit) {
        if (!(setting instanceof ChoiceSetting) || !(edit instanceof ChoiceSetting.Select select)) {
            return ConfigSettingSupport.wrongKind(edit.key());
        }
        return ConfigSettingSupport.receipt(((Selection<?>) binding.value()).select(select.optionId()));
    }
}
