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
import squeek.appleskin.api.event.HUDOverlayEvent;
import squeek.appleskin.api.event.TooltipOverlayEvent;

import static org.junit.jupiter.api.Assertions.*;

class AppleSkinIntegrationTest {
    @Test
    void panicAndShutdownAlwaysForbidDisplay() {
        for (ClientRuntimeState state : ClientRuntimeState.values()) {
            assertEquals(state == ClientRuntimeState.ACTIVE,
                    AppleSkinIntegration.permitsDisplay(state), state.name());
        }
    }

    @Test
    void healthPreviewUsesAbsoluteTargetAndNativeFlashOpacity() {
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
    void healthPreviewClampsBoundariesAndInactiveRuntimeReturnsNoneWithoutNativeHandler() {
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
                    AppleSkinIntegration.healthPreview(null, null, 0, 0, 0, 0, 20f, 20, 20, 0, false));
            assertDoesNotThrow(AppleSkinIntegration::syncConfig);
        } finally {
            ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        }
    }

    @Test
    void apiCancelsEveryOverlayWhileRuntimeIsInactive() {
        new CombatantAppleSkinApi().registerEvents();

        var saturation = new HUDOverlayEvent.Saturation(5f, 0, 0, null);
        HUDOverlayEvent.Saturation.EVENT.invoker().interact(saturation);
        assertTrue(saturation.isCanceled);

        var exhaustion = new HUDOverlayEvent.Exhaustion(1f, 0, 0, null);
        HUDOverlayEvent.Exhaustion.EVENT.invoker().interact(exhaustion);
        assertTrue(exhaustion.isCanceled);

        var hunger = new HUDOverlayEvent.HungerRestored(10, null, null, 0, 0, null);
        HUDOverlayEvent.HungerRestored.EVENT.invoker().interact(hunger);
        assertTrue(hunger.isCanceled);

        var health = new HUDOverlayEvent.HealthRestored(10f, null, null, 0, 0, null);
        HUDOverlayEvent.HealthRestored.EVENT.invoker().interact(health);
        assertTrue(health.isCanceled);

        var tooltip = new TooltipOverlayEvent.Pre(null, null, null);
        TooltipOverlayEvent.Pre.EVENT.invoker().interact(tooltip);
        assertTrue(tooltip.isCanceled);

        var cachedTooltip = new TooltipOverlayEvent.Render(null, 0, 0, null, null, null);
        TooltipOverlayEvent.Render.EVENT.invoker().interact(cachedTooltip);
        assertTrue(cachedTooltip.isCanceled);
    }
}
