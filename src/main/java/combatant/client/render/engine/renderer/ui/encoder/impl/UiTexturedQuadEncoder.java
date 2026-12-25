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
import combatant.client.render.engine.renderer.ui.primitive.UiTexturedQuadComponent;
import combatant.client.render.engine.uniform.MeshBuilder;

public final class UiTexturedQuadEncoder {
    private UiTexturedQuadEncoder() {}

    public static void encode(UiDrawContext context, UiTexturedQuadComponent quad) {
        if (quad.texture() == null || quad.sampler() == null || quad.width() == 0 || quad.height() == 0) return;
        if (quad.msdf() && (quad.atlasWidth() <= 0 || quad.atlasHeight() <= 0)) return;
        context.record(UiCommandKind.TEXTURE);
        DrawBatch batch = quad.msdf()
                ? context.batches().getOrCreateMsdf(quad.texture(), quad.sampler(),
                        quad.msdfPxRange(), quad.atlasWidth(), quad.atlasHeight())
                : context.batches().getOrCreate(UiBatchDescriptors.TEXTURED, quad.texture(), quad.sampler());
        if (batch == null) return;
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = context.effectiveOpacity();
        mesh.ensureQuadCapacity();
        double x0 = quad.x();
        double y0 = quad.y();
        double x1 = quad.x();
        double y1 = quad.y() + quad.height();
        double x2 = quad.x() + quad.width();
        double y2 = quad.y() + quad.height();
        double x3 = quad.x() + quad.width();
        double y3 = quad.y();
        if (quad.rotated()) {
            double cos = Math.cos(Math.toRadians(quad.degrees()));
            double sin = Math.sin(Math.toRadians(quad.degrees()));
            double px = quad.x();
            double py = quad.y();
            double pivotX = quad.pivotX();
            double pivotY = quad.pivotY();
            double lx = -pivotX;
            double ly = -pivotY;
            x0 = px + lx * cos - ly * sin;
            y0 = py + lx * sin + ly * cos;
            ly = quad.height() - pivotY;
            x1 = px + lx * cos - ly * sin;
            y1 = py + lx * sin + ly * cos;
            lx = quad.width() - pivotX;
            x2 = px + lx * cos - ly * sin;
            y2 = py + lx * sin + ly * cos;
            ly = -pivotY;
            x3 = px + lx * cos - ly * sin;
            y3 = py + lx * sin + ly * cos;
        }
        int i1 = vertex(mesh, x0, y0, quad.u0(), quad.v0(), quad.topLeft());
        int i2 = vertex(mesh, x1, y1, quad.u0(), quad.v1(), quad.bottomLeft());
        int i3 = vertex(mesh, x2, y2, quad.u1(), quad.v1(), quad.bottomRight());
        int i4 = vertex(mesh, x3, y3, quad.u1(), quad.v0(), quad.topRight());
        mesh.quad(i1, i2, i3, i4);
    }

    private static int vertex(MeshBuilder mesh, double x, double y, double u, double v, int argb) {
        return mesh.vec2(x, y).raw2(u, v)
                .color((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF, (argb >>> 24) & 0xFF)
                .next();
    }
}
