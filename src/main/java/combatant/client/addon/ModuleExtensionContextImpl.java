/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.addon;

import combatant.client.api.v0.module.ModuleExtensionContext;
import combatant.client.config.SettingDef;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.ModeValue;
import combatant.client.features.module.Module;

import java.util.ArrayList;
import java.util.List;

final class ModuleExtensionContextImpl implements ModuleExtensionContext {
    private final String addonId;
    private final Module module;
    private final List<AddedModeOption> addedModeOptions = new ArrayList<>();
    private boolean rolledBack;

    ModuleExtensionContextImpl(String addonId, Module module) {
        this.addonId = addonId;
        this.module = module;
    }

    void rollback() {
        if (rolledBack) return;
        rolledBack = true;
        module.removeExtensionSettings(this);
        for (int i = addedModeOptions.size() - 1; i >= 0; i--) {
            AddedModeOption added = addedModeOptions.get(i);
            try {
                added.mode().removeOption(added.option());
            } catch (RuntimeException ignored) {
            }
        }
        addedModeOptions.clear();
    }

    @Override
    public String addonId() {
        return addonId;
    }

    @Override
    public String moduleId() {
        return module.name();
    }

    @Override
    public Module module() {
        return module;
    }

    @Override
    public void addSetting(SettingDef setting) {
        if (rolledBack) return;
        module.addExtensionSetting(this, setting);
    }

    @Override
    public ConfigValue<?> getConfigValue(String configName) {
        return module.getConfigValue(configName);
    }

    @Override
    public boolean addModeOption(String configName, String option) {
        if (rolledBack) return false;
        ConfigValue<?> value = getConfigValue(configName);
        if (!(value instanceof ModeValue mode) || !mode.addOption(option)) return false;
        addedModeOptions.add(new AddedModeOption(mode, option));
        return true;
    }

    private record AddedModeOption(ModeValue mode, String option) { }
}
