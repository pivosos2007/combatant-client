/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.config.values.ActionBind;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.EnumValue;
import combatant.client.features.gui.clickgui.settings.ModuleSettings;
import combatant.client.features.gui.clickgui.settings.Setting;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class ElytraFlyVulcanKeyTest {

    @Test
    @SuppressWarnings("unchecked")
    void vulcanBoostKeyIsOnlyVisibleAndAvailableInVulcanMode() {
        ElytraFly module = new ElytraFly();
        try {
            EnumValue<ElytraFly.Mode> mode = null;
            for (ConfigValue<?> v : module.getConfigValues()) {
                if ("elytrafly_mode".equals(v.getName())) {
                    mode = (EnumValue<ElytraFly.Mode>) v;
                    break;
                }
            }
            assertNotNull(mode, "elytrafly_mode value should exist");

            ActionBind boostBind = module.getActionBinds().stream()
                    .filter(b -> "elytrafly_vulcan_boost_key".equals(b.getName()))
                    .findFirst()
                    .orElseThrow();

            Setting boostSetting = ModuleSettings.get(module).stream()
                    .filter(s -> "vulcan_boost_key".equals(s.getId()))
                    .findFirst()
                    .orElseThrow();

            for (ElytraFly.Mode m : ElytraFly.Mode.values()) {
                mode.set(m);
                boolean expected = (m == ElytraFly.Mode.VULCAN_297);
                assertEquals(expected, boostBind.value().isVisible(),
                        "KeyBindValue visibility mismatch for mode " + m);
                assertEquals(expected, boostSetting.isVisible(),
                        "ClickGUI Setting visibility mismatch for mode " + m);
            }
        } finally {
            module.toggleBind().detach();
            for (ActionBind bind : module.getActionBinds()) {
                bind.detach();
            }
        }
    }
}
