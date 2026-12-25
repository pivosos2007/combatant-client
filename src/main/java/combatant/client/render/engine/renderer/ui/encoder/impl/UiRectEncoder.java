/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.renderer.ui.DrawBatch;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.draw.UiFastShapeParams;
import combatant.client.render.engine.renderer.ui.primitive.UiRectComponent;
import combatant.client.render.engine.ui.geometry.UiRect;

import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.appendFlatColorRect;

public final class UiRectEncoder {
    private UiRectEncoder() {}

    public static void encode(UiDrawContext context, UiRectComponent rect) {
        context.record(UiCommandKind.SHAPE);
        DrawBatch batch = context.batches().getOrCreateGeometry(UiBatchDescriptors.SHAPE,
                rect.x(), rect.y(), rect.x() + rect.width(), rect.y() + rect.height());
        if (batch == null) return;
        batch.mesh.alpha = context.effectiveOpacity();
        if (RenderWarpStack.active()) {
            UiRect bounds = UiRect.of(rect.x(), rect.y(), rect.width(), rect.height());
            context.sdfMeshWriter().appendProjectedSdfQuad(batch.mesh, rect.x(), rect.y(), rect.width(), rect.height(),
                    rect.topLeft(), rect.topRight(), rect.bottomRight(), rect.bottomLeft(), bounds,
                    UiFastShapeParams.KIND_COVERAGE_RECT, 0f, 0f, 0f, true, 0f);
            return;
        }
        appendFlatColorRect(batch.mesh, rect.x(), rect.y(), rect.width(), rect.height(),
                rect.topLeft(), rect.topRight(), rect.bottomRight(), rect.bottomLeft());
    }
}
