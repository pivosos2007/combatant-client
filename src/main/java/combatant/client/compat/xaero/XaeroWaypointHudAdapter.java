/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.xaero;

import combatant.client.render.engine.hud.HudAnchor;
import combatant.client.render.engine.hud.HudRenderContributions;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.discovery.ClientService;
import combatant.client.runtime.discovery.ClientServiceProvider;
import net.fabricmc.loader.api.FabricLoader;

/** Registers projected Xaero waypoint HUD rendering with explicit client-service ownership. */
@ClientService
public final class XaeroWaypointHudAdapter implements ClientServiceProvider {
    private static final int HOOK_ORDER = 100;

    public XaeroWaypointHudAdapter() {
    }

    @Override
    public void start(OwnerScope owner) {
        HudRenderContributions.registerLogicalOverlay(owner, HOOK_ORDER, new XaeroWaypointOverlay());
    }

    private static final class XaeroWaypointOverlay implements HudRenderContributions.LogicalOverlay {
        @Override
        public boolean hasWork(HudAnchor anchor) {
            if (anchor != HudAnchor.BEFORE_HOTBAR) return false;
            if (!FabricLoader.getInstance().isModLoaded("xaerominimap")) return false;
            return XaeroWaypointHudOverlay.hasHudWork();
        }

        @Override
        public void renderBackground(HudAnchor anchor, UiDrawContext renderer, TextRenderer text, float tickDelta) {
            XaeroWaypointHudOverlay.renderBackground(renderer, text, tickDelta);
        }

        @Override
        public void renderForeground(HudAnchor anchor, TextRenderer text) {
            XaeroWaypointHudOverlay.renderForeground(text);
        }
    }
}
