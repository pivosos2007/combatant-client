/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.resources;

import combatant.client.util.logging.DebugMode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class ResourceReloadHooksDiagnosticsTest {

    @Test
    void i18nDiagnosticsStayDisabledOnNormalStartupAndEnableInDebugOrProperty() {
        String previousProp = System.getProperty("combatant.i18n.preflight");
        try {
            System.clearProperty("combatant.i18n.preflight");
            assertFalse(ResourceReloadHooks.isI18nDiagnosticsEnabled(DebugMode.OFF));
            assertFalse(ResourceReloadHooks.isI18nDiagnosticsEnabled(null));

            System.setProperty("combatant.i18n.preflight", "true");
            assertTrue(ResourceReloadHooks.isI18nDiagnosticsEnabled(DebugMode.OFF));

            System.clearProperty("combatant.i18n.preflight");
            assertTrue(ResourceReloadHooks.isI18nDiagnosticsEnabled(DebugMode.INFO));
            assertTrue(ResourceReloadHooks.isI18nDiagnosticsEnabled(DebugMode.ALL));
        } finally {
            if (previousProp == null) {
                System.clearProperty("combatant.i18n.preflight");
            } else {
                System.setProperty("combatant.i18n.preflight", previousProp);
            }
        }
    }
}
