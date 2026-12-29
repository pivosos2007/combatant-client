/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.prewarm;

import combatant.client.events.EventHandler;
import combatant.client.events.Events;
import combatant.client.events.impl.RenderPrewarmCollectEvent;
import combatant.client.features.gui.hud.HudClimateSurface;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.misc.ClickGui;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.discovery.ClientService;
import combatant.client.runtime.discovery.ClientServiceProvider;

/** Declares ClickGui climate shader prewarm without coupling the module to render events. */
@ClientService
public final class ClickGuiRenderPrewarmAdapter implements ClientServiceProvider {
    @Override
    public void start(OwnerScope owner) {
        Events.BUS.register(owner, this);
        owner.own(() -> Events.BUS.unregister(this));
    }

    @EventHandler
    private void onCollect(RenderPrewarmCollectEvent event) {
        ClickGui gui = Modules.get(ClickGui.class);
        if (gui != null && gui.environmentalEffectsEnabled()) HudClimateSurface.declarePrewarm(event);
    }
}
