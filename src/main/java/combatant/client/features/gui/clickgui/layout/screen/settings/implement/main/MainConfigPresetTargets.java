/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.main;

import combatant.client.config.ConfigObject;
import combatant.client.config.SettingOwner;
import combatant.client.config.subsystem.FoodConfig;
import combatant.client.config.subsystem.InventoryConfig;
import combatant.client.config.subsystem.RuntimeConfig;
import combatant.client.config.subsystem.SecurityConfig;
import combatant.client.config.subsystem.VisualConfig;
import combatant.client.config.values.ConfigValue;

import java.util.HashMap;
import java.util.Map;

/** Maps preset scopes onto the live persisted subsystem configs through public config APIs. */
public final class MainConfigPresetTargets {
    private MainConfigPresetTargets() { }

    public static SettingsPresets.ScopeResolver resolver() {
        return MainConfigPresetTargets::target;
    }

    private static SettingsPresets.ScopeTarget target(SettingsPresets.Scope scope) {
        if (scope == null) return null;
        ConfigObject config = switch (scope) {
            case INVENTORY -> InventoryConfig.get();
            case VISUAL -> VisualConfig.get();
            case SECURITY -> SecurityConfig.get();
            case RUNTIME -> RuntimeConfig.get();
            case FOOD -> FoodConfig.get();
        };
        if (config == null) return null;
        Map<String, ConfigValue<?>> byName = new HashMap<>();
        for (ConfigValue<?> value : config.getConfigValues()) {
            if (value != null && value.getName() != null) byName.putIfAbsent(value.getName(), value);
        }
        return new SettingsPresets.ScopeTarget() {
            @Override
            public ConfigValue<?> value(String settingId) {
                return settingId == null ? null : byName.get(settingId);
            }

            @Override
            public void save() {
                if (config instanceof SettingOwner owner) owner.saveConfig();
            }
        };
    }
}
