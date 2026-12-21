/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.appleskin;

import combatant.client.runtime.ClientRuntimeState;
import combatant.client.runtime.ClientRuntimeTestSupport;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class AppleSkinIntegrationTest {
    @Test
    void panicAndShutdownAlwaysForbidDisplay() {
        for (ClientRuntimeState state : ClientRuntimeState.values()) {
            assertEquals(state == ClientRuntimeState.ACTIVE,
                    AppleSkinIntegration.permitsDisplay(state), state.name());
        }
    }

    @Test
    void healthPreviewUsesAbsoluteTargetAndNormalizedFlashOpacity() {
        var preview = new AppleSkinIntegration.HealthPreview(18f, 0.65f);
        assertEquals(8f, preview.restoredHealth(10f, 20f), 1e-6f);
        assertEquals(2f, preview.restoredHealth(10f, 12f), 1e-6f);
        assertEquals(0f, preview.restoredHealth(19f, 20f), 1e-6f);
        assertEquals(0.65f, preview.alpha(), 1e-6f);
        assertEquals(0f, new AppleSkinIntegration.HealthPreview(Float.NaN, Float.NaN).alpha());
        assertEquals(1f, new AppleSkinIntegration.HealthPreview(20f, 2f).alpha());
        assertEquals(0f, AppleSkinIntegration.HealthPreview.NONE.restoredHealth(10f, 20f));
    }

    @Test
    void healthPreviewClampsBoundariesAndInactiveRuntimeReturnsNone() {
        var negative = new AppleSkinIntegration.HealthPreview(-4f, -0.5f);
        assertEquals(0f, negative.targetHealth());
        assertEquals(0f, negative.alpha());
        assertEquals(0f, negative.restoredHealth(10f, 20f));

        var nonFinite = new AppleSkinIntegration.HealthPreview(Float.POSITIVE_INFINITY, Float.NaN);
        assertEquals(0f, nonFinite.targetHealth());
        assertEquals(0f, nonFinite.alpha());
        assertEquals(10f, new AppleSkinIntegration.HealthPreview(25f, 0.25f).restoredHealth(10f, 20f), 1e-6f);
        assertEquals(0f, new AppleSkinIntegration.HealthPreview(18f, 0.25f).restoredHealth(19f, 20f), 1e-6f);

        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        try {
            assertFalse(AppleSkinIntegration.isEnabled());
            assertFalse(AppleSkinIntegration.showVanillaHud());
            assertFalse(AppleSkinIntegration.showDebugInfo());
            assertEquals(AppleSkinIntegration.HealthPreview.NONE,
                    AppleSkinIntegration.healthPreview(null));
        } finally {
            ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        }
    }

    @Test
    void foodDebugFormattingMatchesReferenceLayout() {
        assertEquals("hunger: 18, sat: 12.5, exh: 0.00/4",
                FoodDebugEntry.formatLine(18, 12.5f, 0.0f));
        assertEquals("hunger: 20, sat: 5, exh: 1.50/4",
                FoodDebugEntry.formatLine(20, 5.0f, 1.5f));
        assertNotNull(FoodDebugEntry.ID);
    }
}
