/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.ui.geometry.UiShape;

public interface UiRenderComponent {
    double opacity();
    RenderWarp transform();
    UiShape clip();
    void encode(UiDrawContext context);
}
