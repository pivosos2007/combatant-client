/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter.config;

import combatant.client.config.SettingDef;
import combatant.client.config.values.ConfigValue;
import combatant.client.features.gui.settings.MainSettingsContributor;
import combatant.client.features.gui.settings.MainSettingsRegistry;
import combatant.client.features.gui.domain.GuiOwner;
import java.util.ArrayList;
import java.util.List;

final class MainSettingSource implements ConfigSettingSource {
    static MainSettingsContributor find(String id) {
        if (id == null || id.isBlank()) return null;
        for (MainSettingsContributor contributor : MainSettingsRegistry.get().snapshot()) {
            if (contributor.id().equals(id)) return contributor;
        }
        return null;
    }

    @Override public boolean supports(GuiOwner owner) {
        return owner != null && owner.kind() == GuiOwner.Kind.MAIN;
    }

    @Override public List<ConfigBinding> bindings(GuiOwner owner) {
        MainSettingsContributor contributor = supports(owner) ? find(owner.id()) : null;
        if (contributor == null) return List.of();
        List<ConfigBinding> out = new ArrayList<>();
        for (SettingDef def : contributor.settingDefs()) {
            if (def == null) continue;
            ConfigValue<?> value = def.value();
            if (value != null) out.add(new ConfigBinding(owner, def, value));
        }
        return List.copyOf(out);
    }

    @Override public long revision() {
        long revision = MainSettingsRegistry.get().revision();
        for (MainSettingsContributor contributor : MainSettingsRegistry.get().snapshot()) {
            for (SettingDef def : contributor.settingDefs()) {
                ConfigValue<?> value = def == null ? null : def.value();
                if (value != null) revision = revision * 31L + value.revision();
            }
        }
        return revision;
    }

    @Override public void persist(GuiOwner owner) {
        MainSettingsContributor contributor = supports(owner) ? find(owner.id()) : null;
        if (contributor != null) contributor.owner().saveConfig();
    }
}
