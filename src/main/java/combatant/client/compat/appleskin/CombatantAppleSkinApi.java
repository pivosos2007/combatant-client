/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.appleskin;

import squeek.appleskin.api.AppleSkinApi;
import squeek.appleskin.api.event.HUDOverlayEvent;
import squeek.appleskin.api.event.TooltipOverlayEvent;

public final class CombatantAppleSkinApi implements AppleSkinApi {
    @Override
    public void registerEvents() {
        HUDOverlayEvent.Saturation.EVENT.register(CombatantAppleSkinApi::gateHud);
        HUDOverlayEvent.Exhaustion.EVENT.register(CombatantAppleSkinApi::gateHud);
        HUDOverlayEvent.HungerRestored.EVENT.register(CombatantAppleSkinApi::gateHud);
        HUDOverlayEvent.HealthRestored.EVENT.register(CombatantAppleSkinApi::gateHud);
        TooltipOverlayEvent.Pre.EVENT.register(CombatantAppleSkinApi::gateTooltip);
        TooltipOverlayEvent.Render.EVENT.register(CombatantAppleSkinApi::gateTooltip);
    }

    private static void gateHud(HUDOverlayEvent event) {
        if (!AppleSkinIntegration.showVanillaHud()) event.isCanceled = true;
    }

    private static void gateTooltip(TooltipOverlayEvent event) {
        if (!AppleSkinIntegration.isEnabled()) event.isCanceled = true;
    }
}
