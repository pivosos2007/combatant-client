/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter.config;

import combatant.client.config.SettingDef;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.NumberValue;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.setting.NumberSetting;
import combatant.client.features.gui.domain.setting.NumericRange;
import combatant.client.features.gui.domain.setting.Setting;
import combatant.client.features.gui.domain.setting.SettingEdit;

import java.util.List;

final class NumberSettingType implements ConfigSettingType {

    @Override
    public boolean supports(SettingDef def, ConfigValue<?> value) {
        return value instanceof NumberValue<?>;
    }

    @Override
    public List<? extends Setting> read(ConfigBinding binding) {
        NumberValue<?> value = (NumberValue<?>) binding.value();
        Number current = value.get();
        boolean integer = current instanceof Byte || current instanceof Short
                || current instanceof Integer || current instanceof Long;
        return List.of(new NumberSetting(ConfigSettingSupport.key(binding, binding.def().getId()),
                value.getName(), current.doubleValue(),
                new NumericRange(value.getMin().doubleValue(), value.getMax().doubleValue()),
                integer, ConfigSettingSupport.availability(value)));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Override
    public EditReceipt apply(ConfigBinding binding, Setting setting, SettingEdit edit) {
        if (!(setting instanceof NumberSetting) || !(edit instanceof NumberSetting.Set set)) {
            return ConfigSettingSupport.wrongKind(edit.key());
        }
        NumberValue<?> numeric = (NumberValue<?>) binding.value();
        Number typed = numeric.castToType(set.value());
        return ConfigSettingSupport.receipt(((NumberValue) numeric).set(typed));
    }
}
