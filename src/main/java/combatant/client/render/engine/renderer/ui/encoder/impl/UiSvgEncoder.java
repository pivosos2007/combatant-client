/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.renderer.ui.DrawBatch;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiSvgComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiSvgQuad;
import combatant.client.render.engine.svg.SvgMeshBackend;
import combatant.client.render.engine.svg.SvgRegistry;
import java.util.List;
import net.minecraft.resources.Identifier;

import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.appendFlatColorRect;

public final class UiSvgEncoder {
    private UiSvgEncoder() {}

    public static void encode(UiDrawContext context, UiSvgComponent component) {
        if (component.width() == 0 || component.height() == 0) return;
        UiSvgComponent.Source source = component.source();
        if (source instanceof UiSvgComponent.Name name) {
            Identifier id = SvgRegistry.resolve(name.name());
            if (id != null) SvgMeshBackend.draw(context, id, component.x(), component.y(), component.width(),
                    component.height(), component.options());
        } else if (source instanceof UiSvgComponent.Resource resource) {
            SvgMeshBackend.draw(context, resource.id(), component.x(), component.y(), component.width(),
                    component.height(), component.options());
        } else if (source instanceof UiSvgComponent.File file) {
            SvgMeshBackend.draw(context, file.path(), component.x(), component.y(), component.width(),
                    component.height(), component.options());
        }
    }

    public static void drawGeometry(UiDrawContext context, List<UiSvgQuad> quads, double x, double y) {
        if (quads.isEmpty()) return;
        context.record(UiCommandKind.SHAPE);
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.SHAPE, null, null);
        if (batch == null) return;
        batch.mesh.alpha = context.effectiveOpacity();
        for (UiSvgQuad quad : quads) {
            appendFlatColorRect(batch.mesh, x + quad.x(), y + quad.y(), quad.width(), quad.height(),
                    quad.color(), quad.color(), quad.color(), quad.color());
        }
    }
}
