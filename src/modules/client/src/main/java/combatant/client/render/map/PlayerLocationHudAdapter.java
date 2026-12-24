/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.map;

import combatant.client.render.engine.hud.HudAnchor;
import combatant.client.render.engine.hud.HudRenderContributions;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.discovery.ClientService;
import combatant.client.runtime.discovery.ClientServiceProvider;

/** Registers projected player-location HUD rendering with explicit client-service ownership. */
@ClientService
public final class PlayerLocationHudAdapter implements ClientServiceProvider {
    private static final int HOOK_ORDER = 200;

    public PlayerLocationHudAdapter() {
    }

    @Override
    public void start(OwnerScope owner) {
        HudRenderContributions.registerLogicalOverlay(owner, HOOK_ORDER, new PlayerLocationOverlay());
    }

    private static final class PlayerLocationOverlay implements HudRenderContributions.LogicalOverlay {
        @Override
        public boolean hasWork(HudAnchor anchor) {
            return anchor == HudAnchor.BEFORE_HOTBAR && PlayerLocationHudOverlay.hasHudWork();
        }

        @Override
        public void renderBackground(HudAnchor anchor, UiDrawContext renderer, TextRenderer text, float tickDelta) {
            PlayerLocationHudOverlay.renderBackground(renderer, text, tickDelta);
        }

        @Override
        public void renderForeground(HudAnchor anchor, TextRenderer text) {
            PlayerLocationHudOverlay.renderForeground(text);
        }
    }
}
