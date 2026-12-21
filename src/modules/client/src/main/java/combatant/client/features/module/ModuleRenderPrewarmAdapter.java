/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.render.engine.prewarm.RenderPrewarmManager;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.discovery.ClientService;
import combatant.client.runtime.discovery.ClientServiceProvider;

/** Forwards module activation changes into the render prewarm scheduler. */
@ClientService
public final class ModuleRenderPrewarmAdapter implements ClientServiceProvider {
    public ModuleRenderPrewarmAdapter() {
    }

    @Override
    public void start(OwnerScope owner) {
        owner.own(ModuleStateEvents.addListener((module, enabled) -> {
            if (enabled) RenderPrewarmManager.onVisualConfigurationChanged();
        }));
    }
}
