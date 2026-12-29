/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter.config;

import java.util.List;

/** Composition list for config-backed setting type adapters; a new setting type registers one adapter here. */
public final class ConfigSettingTypes {

    private ConfigSettingTypes() { }

    public static List<ConfigSettingSource> defaultSources() {
        return List.of(new HudSettingSource(), new ModuleSettingSource(), new MainSettingSource());
    }

    public static List<ConfigSettingType> defaults() {
        return List.of(
                new BooleanSettingType(),
                new NumberSettingType(),
                new ChoiceSettingType(),
                new ColorSettingType(),
                new FilePathSettingType(),
                new TextSettingType(),
                new TextListSettingType(),
                new ColorListSettingType(),
                new ItemListSettingType(),
                new BindSettingType(),
                new OptionGroupSettingType(),
                new ProtocolHeuristicsSettingType(),
                new CooldownRulesSettingType());
    }
}
