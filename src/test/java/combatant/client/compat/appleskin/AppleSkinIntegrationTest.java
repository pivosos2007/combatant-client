/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.appleskin;

import combatant.client.runtime.ClientRuntimeState;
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
