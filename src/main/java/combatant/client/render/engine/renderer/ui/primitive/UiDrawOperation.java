/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.ui.geometry.UiShape;

public interface UiDrawOperation extends UiRenderComponent {
    @Override default double opacity() { return 1.0; }
    @Override default RenderWarp transform() { return RenderWarp.IDENTITY; }
    @Override default UiShape clip() { return null; }
}
