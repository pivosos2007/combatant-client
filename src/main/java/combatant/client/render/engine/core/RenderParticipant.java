/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.core;

import combatant.client.render.engine.hud.HudRenderContributions;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.runtime.OwnerScope;

public interface RenderParticipant extends OwnerScope.Participant {
    @Override
    default void attachTo(OwnerScope owner) {
        if (this instanceof WorldRenderContributions.Participant world) {
            WorldRenderContributions.register(owner, world);
        }
        if (this instanceof HudRenderContributions.Participant hud) {
            HudRenderContributions.register(owner, hud);
        }
        if (this instanceof PostProcessManager.Owner postProcess) {
            PostProcessManager.registerOwner(owner, postProcess);
        }
    }
}
