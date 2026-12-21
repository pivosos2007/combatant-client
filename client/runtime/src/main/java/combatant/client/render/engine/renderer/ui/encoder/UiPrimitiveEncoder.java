/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder;

import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiGeometryComponent;
import combatant.client.render.engine.ui.geometry.UiShape;

@FunctionalInterface
public interface UiPrimitiveEncoder<G extends UiShape, M> {
    void encode(UiDrawContext context, UiGeometryComponent<G, M> component);
}
