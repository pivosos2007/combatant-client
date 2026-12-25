/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.mainmenu;

import combatant.client.render.engine.prewarm.RenderPrewarmContributors;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.discovery.ClientService;
import combatant.client.runtime.discovery.ClientServiceProvider;

/** Connects the main-menu fluid smoke compute owner to the GPU prewarm barrier. */
@ClientService
public final class MainMenuRenderPrewarmAdapter implements ClientServiceProvider {
    private static final int PREWARM_ORDER = 300;

    public MainMenuRenderPrewarmAdapter() {
    }

    @Override
    public void start(OwnerScope owner) {
        RenderPrewarmContributors.registerGpuWarmup(owner, PREWARM_ORDER, MainMenuBackdrop::prewarmCompute);
    }
}
