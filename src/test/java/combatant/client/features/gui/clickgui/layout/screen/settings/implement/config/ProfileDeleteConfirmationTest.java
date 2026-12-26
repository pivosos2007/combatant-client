/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.config;

import combatant.client.config.profile.ConfigProfileType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProfileDeleteConfirmationTest {
    private static final long T0 = 10_000L;

    @Test
    void firstClickArmsAndSecondClickConfirms() {
        ProfileDeleteConfirmation confirmation = new ProfileDeleteConfirmation();

        assertFalse(confirmation.click(ConfigProfileType.MODULES, "alpha", T0));
        assertTrue(confirmation.isArmed(ConfigProfileType.MODULES, "alpha", T0 + 500L));
        assertTrue(confirmation.click(ConfigProfileType.MODULES, "alpha", T0 + 1000L));
        assertFalse(confirmation.isArmed(ConfigProfileType.MODULES, "alpha", T0 + 1000L), "confirmation consumes the armed state");
    }

    @Test
    void expiredConfirmationRequiresArmingAgain() {
        ProfileDeleteConfirmation confirmation = new ProfileDeleteConfirmation();
        assertFalse(confirmation.click(ConfigProfileType.MODULES, "alpha", T0));

        long expiry = T0 + ProfileDeleteConfirmation.WINDOW_MS;
        assertFalse(confirmation.isArmed(ConfigProfileType.MODULES, "alpha", expiry), "window is [click, click + WINDOW_MS)");
        assertFalse(confirmation.click(ConfigProfileType.MODULES, "alpha", expiry), "click at expiry re-arms instead of deleting");
        assertTrue(confirmation.isArmed(ConfigProfileType.MODULES, "alpha", expiry + 1L));
        assertTrue(confirmation.click(ConfigProfileType.MODULES, "alpha", expiry + 1L));
    }

    @Test
    void armingAnotherProfileReplacesThePendingTarget() {
        ProfileDeleteConfirmation confirmation = new ProfileDeleteConfirmation();
        assertFalse(confirmation.click(ConfigProfileType.MODULES, "alpha", T0));
        assertFalse(confirmation.click(ConfigProfileType.HUD, "beta", T0 + 100L));

        assertFalse(confirmation.isArmed(ConfigProfileType.MODULES, "alpha", T0 + 200L));
        assertFalse(confirmation.click(ConfigProfileType.MODULES, "alpha", T0 + 200L), "previous target was replaced and must re-arm");
        assertFalse(confirmation.isArmed(ConfigProfileType.HUD, "beta", T0 + 200L));
        assertTrue(confirmation.click(ConfigProfileType.MODULES, "alpha", T0 + 300L));
    }

    @Test
    void sameIdInAnotherTypeIsNotConfirmed() {
        ProfileDeleteConfirmation confirmation = new ProfileDeleteConfirmation();
        assertFalse(confirmation.click(ConfigProfileType.MODULES, "shared", T0));

        assertFalse(confirmation.isArmed(ConfigProfileType.HUD, "shared", T0 + 50L));
        assertFalse(confirmation.click(ConfigProfileType.HUD, "shared", T0 + 100L));
        assertTrue(confirmation.click(ConfigProfileType.HUD, "shared", T0 + 200L));
        assertFalse(confirmation.isArmed(ConfigProfileType.MODULES, "shared", T0 + 200L));
    }

    @Test
    void cancelDisarmsPendingTarget() {
        ProfileDeleteConfirmation confirmation = new ProfileDeleteConfirmation();
        assertFalse(confirmation.click(ConfigProfileType.MODULES, "alpha", T0));

        confirmation.clear();

        assertFalse(confirmation.isArmed(ConfigProfileType.MODULES, "alpha", T0 + 10L));
        assertFalse(confirmation.click(ConfigProfileType.MODULES, "alpha", T0 + 20L), "cleared target must arm again");
        assertTrue(confirmation.click(ConfigProfileType.MODULES, "alpha", T0 + 30L));
    }
}
