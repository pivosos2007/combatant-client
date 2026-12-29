/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import combatant.client.config.values.ConfigValue;
import combatant.client.features.module.Module;

import java.util.List;
import java.util.Objects;

/** Config-layer adapter exposing a module's declarations and persistence identity. */
public final class ModuleConfigView implements JsonConfigObject, ConfigNameProvider,
        ConfigValueAliasProvider, SettingDefProvider {

    private final Module module;

    private ModuleConfigView(Module module) {
        this.module = Objects.requireNonNull(module, "module");
    }

    public static ModuleConfigView of(Module module) {
        return module == null ? null : new ModuleConfigView(module);
    }

    public Module module() {
        return module;
    }

    @Override
    public List<ConfigValue<?>> getConfigValues() {
        return module.getConfigValues();
    }

    @Override
    public List<SettingDef> getSettingDefs() {
        return module.getSettingDefs();
    }

    @Override
    public String getConfigName() {
        return module.getConfigName();
    }

    @Override
    public List<String> getLegacyValueNames(String currentValueName) {
        return module.getLegacyValueNames(currentValueName);
    }
}
