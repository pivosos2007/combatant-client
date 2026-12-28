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
import combatant.client.events.impl.EventSync;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.features.gui.clickgui.settings.ModuleSettings;
import combatant.client.features.gui.clickgui.settings.Setting;
import combatant.client.util.player.ElytraRecastUtil;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class ElytraFlyVulcanKeyTest {

    @Test
    void aimedLaunchRequiresOwnedSyncAndUnaimedLaunchRequiresClearRotation() {
        var event = new EventSync(0, 0);
        var rotation = new Rotation(35, -10, true);
        assertTrue(ElytraFly.canLaunchWithRotation(false, null, event, false));
        assertFalse(ElytraFly.canLaunchWithRotation(true, null, event, false));
        assertFalse(ElytraFly.canLaunchWithRotation(true, rotation, event, true));
        event.setRotation(35, -10, true);
        assertTrue(ElytraFly.canLaunchWithRotation(true, rotation, event, true));
        assertFalse(ElytraFly.canLaunchWithRotation(true, rotation, event, false));
        assertFalse(ElytraFly.canLaunchWithRotation(false, rotation, event, false));
        event.setPitch(20);
        assertFalse(ElytraFly.canLaunchWithRotation(true, rotation, event, true));
    }

    @Test
    void restoreOnlyWhilePreparedRocketIsStillSelected() {
        assertTrue(ElytraFly.shouldRestoreSlot(2, 5, 5));
        assertFalse(ElytraFly.shouldRestoreSlot(2, 5, 7));
        assertFalse(ElytraFly.shouldRestoreSlot(-1, -1, 5));
    }

    @Test
    void controlOnlySpendsRocketsWhenBelowTheRelevantSpeedAndNotDiving() {
        assertFalse(ElytraFly.needsBoost(0.3, 0.9, 1.5, false, true));
        assertTrue(ElytraFly.needsBoost(0.3, 0.9, 1.5, false, false));
        assertFalse(ElytraFly.needsBoost(1.2, 0.9, 1.5, false, false));
        assertTrue(ElytraFly.needsBoost(1.2, 0.9, 1.5, true, false));
        assertFalse(ElytraFly.needsBoost(1.5, 0.9, 1.5, true, false));
        assertFalse(ElytraFly.needsBoost(1.2, 1.5, 1.0, false, false));
    }

    @Test
    void recastModeUsesGrimInControlFireworkAndGrimModes() {
        assertEquals(ElytraRecastUtil.Mode.GRIM, ElytraFly.recastModeFor(ElytraFly.Mode.CONTROL));
        assertEquals(ElytraRecastUtil.Mode.GRIM, ElytraFly.recastModeFor(ElytraFly.Mode.FIREWORK));
        assertEquals(ElytraRecastUtil.Mode.GRIM, ElytraFly.recastModeFor(ElytraFly.Mode.GRIM));
        assertEquals(ElytraRecastUtil.Mode.NORMAL, ElytraFly.recastModeFor(ElytraFly.Mode.VULCAN_297));
        assertEquals(ElytraRecastUtil.Mode.NORMAL, ElytraFly.recastModeFor(ElytraFly.Mode.STATIC));
        assertEquals(ElytraRecastUtil.Mode.NORMAL, ElytraFly.recastModeFor(ElytraFly.Mode.BOOST));
        assertEquals(ElytraRecastUtil.Mode.NORMAL, ElytraFly.recastModeFor(ElytraFly.Mode.PACKET));
    }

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
            mode.setById("grim");
            assertEquals(ElytraFly.Mode.GRIM, mode.get());
            mode.setById("control");
            assertEquals(ElytraFly.Mode.CONTROL, mode.get());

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
