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
import combatant.client.render.engine.renderer.ui.primitive.UiLineComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiOutlineRectComponent;
import combatant.client.render.engine.uniform.MeshBuilder;

public final class UiLineEncoder {
    private UiLineEncoder() {}

    public static void encode(UiDrawContext context, UiLineComponent component) {
        context.record(UiCommandKind.PATH);
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.LINES, null, null);
        if (batch == null) return;
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = context.effectiveOpacity();
        mesh.ensureLineCapacity();
        mesh.line(vertex(mesh, component.x1(), component.y1(), component.color()),
                vertex(mesh, component.x2(), component.y2(), component.color()));
    }

    public static void encode(UiDrawContext context, UiOutlineRectComponent component) {
        context.record(UiCommandKind.SHAPE);
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.LINES, null, null);
        if (batch == null) return;
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = context.effectiveOpacity();
        mesh.ensureCapacity(4, 8);
        double x = component.x();
        double y = component.y();
        double w = component.width();
        double h = component.height();
        int color = component.color();
        int a = vertex(mesh, x, y, color);
        int b = vertex(mesh, x, y + h, color);
        int c = vertex(mesh, x + w, y + h, color);
        int d = vertex(mesh, x + w, y, color);
        mesh.line(a, b);
        mesh.line(b, c);
        mesh.line(c, d);
        mesh.line(d, a);
    }

    private static int vertex(MeshBuilder mesh, double x, double y, int argb) {
        return mesh.vec2(x, y).color((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF,
                argb & 0xFF, (argb >>> 24) & 0xFF).next();
    }
}
