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
import combatant.client.config.values.ItemCooldownRulesValue;
import combatant.client.features.gui.domain.DataValue;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.setting.CooldownRulesSetting;
import combatant.client.features.gui.domain.setting.Setting;
import combatant.client.features.gui.domain.setting.SettingEdit;

import java.util.List;
import java.util.Map;

final class CooldownRulesSettingType implements ConfigSettingType {

    @Override
    public boolean supports(SettingDef def, ConfigValue<?> value) {
        return value instanceof ItemCooldownRulesValue;
    }

    @Override
    public List<? extends Setting> read(ConfigBinding binding) {
        ItemCooldownRulesValue value = (ItemCooldownRulesValue) binding.value();
        return List.of(new CooldownRulesSetting(ConfigSettingSupport.key(binding, binding.def().getId()),
                value.getName(), DataValue.fromJava(value.toJson()),
                ConfigSettingSupport.availability(value)));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Override
    public EditReceipt apply(ConfigBinding binding, Setting setting, SettingEdit edit) {
        if (!(setting instanceof CooldownRulesSetting)
                || !(edit instanceof CooldownRulesSetting.Replace replace)) {
            return ConfigSettingSupport.wrongKind(edit.key());
        }
        Object raw = replace.rules().toJava();
        if (!(raw instanceof Map map)) {
            return ConfigSettingSupport.receipt(MutationResult.invalid(
                    Reason.of("value.invalid", binding.value().getName(), "rules must be an object")));
        }
        return ConfigSettingSupport.receipt(((ItemCooldownRulesValue) binding.value()).set(map));
    }
}
