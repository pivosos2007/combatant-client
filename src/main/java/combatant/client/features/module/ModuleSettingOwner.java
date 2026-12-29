/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.config.SettingModelOwner;
import combatant.client.config.SettingOwner;
import combatant.client.config.SettingTextMetadata;
import combatant.client.config.SettingTextMetadataProvider;
import combatant.client.config.values.ConfigValue;

/** Config/presentation owner adapter for a module model. */
public final class ModuleSettingOwner implements SettingOwner, SettingModelOwner, SettingTextMetadataProvider {

    private final Module module;

    ModuleSettingOwner(Module module) {
        this.module = module;
    }

    @Override
    public String name() {
        return module.name();
    }

    @Override
    public void saveConfig() {
        module.saveConfig();
    }

    @Override
    public Object settingModel() {
        return module;
    }

    @Override
    public SettingTextMetadata textMetadata(ConfigValue<?> value) {
        return module.declarations.textMetadata(value);
    }
}
