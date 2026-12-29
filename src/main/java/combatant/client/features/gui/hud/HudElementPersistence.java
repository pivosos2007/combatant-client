/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud;

import combatant.client.config.ConfigObject;
import combatant.client.config.ConfigSerializer;
import combatant.client.config.SettingDef;
import combatant.client.config.values.ConfigValue;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Persistence boundary for HUD element configuration values. */
final class HudElementPersistence {
    private HudElementPersistence() { }

    static void load(BaseHudElement owner) {
        ConfigSerializer.load(HudElementConfigView.of(owner));
    }

    static void requestSave(BaseHudElement owner) {
        ConfigSerializer.requestSave(HudElementConfigView.of(owner));
    }

    static List<ConfigValue<?>> configValues(HudElementSettings settings,
                                             Consumer<Map<String, ConfigValue<?>>> extraValues) {
        Map<String, ConfigValue<?>> map = new LinkedHashMap<>();
        var enabled = settings.enabledValue();
        map.put(enabled.getName(), enabled);
        extraValues.accept(map);
        for (SettingDef def : settings.definitionsCopy()) {
            ConfigValue<?> value = def.value();
            if (value != null) map.put(value.getName(), value);
        }
        return new ArrayList<>(map.values());
    }
}
