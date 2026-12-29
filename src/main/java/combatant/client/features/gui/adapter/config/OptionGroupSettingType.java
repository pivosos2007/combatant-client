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
import combatant.client.config.values.OptionGroupValue;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.setting.OptionGroupSetting;
import combatant.client.features.gui.domain.setting.Setting;
import combatant.client.features.gui.domain.setting.SettingEdit;

import java.util.ArrayList;
import java.util.List;

final class OptionGroupSettingType implements ConfigSettingType {

    @Override
    public boolean supports(SettingDef def, ConfigValue<?> value) {
        return def.kind() == SettingDef.Kind.GROUP && value instanceof OptionGroupValue;
    }

    @Override
    public List<? extends Setting> read(ConfigBinding binding) {
        OptionGroupValue group = (OptionGroupValue) binding.value();
        List<Setting> out = new ArrayList<>();
        for (OptionGroupValue.OptionSection section : group.sections()) {
            String localId = section.key().isEmpty()
                    ? binding.def().getId() : binding.def().getId() + "_" + section.key();
            out.add(new OptionGroupSetting(
                    ConfigSettingSupport.key(binding, localId),
                    binding.value().getName(),
                    binding.def().getId(),
                    ConfigSettingSupport.optionStates(section.options()),
                    ConfigSettingSupport.availability(binding.value(), section)));
        }
        return List.copyOf(out);
    }

    @Override
    public EditReceipt apply(ConfigBinding binding, Setting setting, SettingEdit edit) {
        if (!(setting instanceof OptionGroupSetting groupSetting)
                || !(edit instanceof OptionGroupSetting.SetOption change)) {
            return ConfigSettingSupport.wrongKind(edit.key());
        }
        OptionGroupValue group = (OptionGroupValue) binding.value();
        for (OptionGroupValue.OptionSection section : group.sections()) {
            String localId = section.key().isEmpty()
                    ? binding.def().getId() : binding.def().getId() + "_" + section.key();
            if (!localId.equals(groupSetting.key().localId())) continue;
            for (OptionGroupValue.OptionHandle handle : section.options()) {
                if (!handle.id().equals(change.optionId())) continue;
                return ConfigSettingSupport.receipt(handle.set(change.selected()));
            }
        }
        return ConfigSettingSupport.receipt(MutationResult.invalid(
                Reason.of("gui.option.unknown", change.optionId())));
    }
}
