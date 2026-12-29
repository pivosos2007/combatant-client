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
import combatant.client.features.gui.domain.setting.ProtocolHeuristicsSetting;
import combatant.client.features.gui.domain.setting.Setting;
import combatant.client.features.gui.domain.setting.SettingEdit;

import java.util.List;

final class ProtocolHeuristicsSettingType implements ConfigSettingType {

    @Override
    public boolean supports(SettingDef def, ConfigValue<?> value) {
        return def.kind() == SettingDef.Kind.PROTOCOL_HEURISTICS && value instanceof OptionGroupValue;
    }

    @Override
    public List<? extends Setting> read(ConfigBinding binding) {
        OptionGroupValue group = (OptionGroupValue) binding.value();
        return List.of(new ProtocolHeuristicsSetting(
                ConfigSettingSupport.key(binding, binding.def().getId()),
                binding.value().getName(),
                ConfigSettingSupport.optionStates(group.options()),
                ConfigSettingSupport.availability(binding.value())));
    }

    @Override
    public EditReceipt apply(ConfigBinding binding, Setting setting, SettingEdit edit) {
        if (!(setting instanceof ProtocolHeuristicsSetting)
                || !(edit instanceof ProtocolHeuristicsSetting.SetFlag change)) {
            return ConfigSettingSupport.wrongKind(edit.key());
        }
        OptionGroupValue group = (OptionGroupValue) binding.value();
        for (OptionGroupValue.OptionHandle handle : group.options()) {
            if (!handle.id().equals(change.flagId())) continue;
            return ConfigSettingSupport.receipt(handle.set(change.selected()));
        }
        return ConfigSettingSupport.receipt(MutationResult.invalid(
                Reason.of("gui.option.unknown", change.flagId())));
    }
}
