/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.schematic;

import combatant.client.render.engine.prewarm.RenderPrewarmContributors;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.discovery.ClientService;
import combatant.client.runtime.discovery.ClientServiceProvider;

/** Connects the schematic viewport GPU pipelines to the warmup barrier. */
@ClientService
public final class SchematicRenderPrewarmAdapter implements ClientServiceProvider {
    private static final int PREWARM_ORDER = 320;

    public SchematicRenderPrewarmAdapter() {
    }

    @Override
    public void start(OwnerScope owner) {
        RenderPrewarmContributors.registerGpuWarmup(owner, PREWARM_ORDER, SchematicGpuRenderer::prewarm);
    }
}
