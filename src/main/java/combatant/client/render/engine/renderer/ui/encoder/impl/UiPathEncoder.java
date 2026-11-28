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
import combatant.client.render.engine.renderer.ui.draw.impl.UiPathRenderer;
import combatant.client.render.engine.renderer.ui.encoder.UiPrimitiveEncoder;
import combatant.client.render.engine.renderer.ui.primitive.UiGeometryComponent;
import combatant.client.render.engine.ui.geometry.UiPathCurve;
import combatant.client.render.engine.ui.geometry.impl.UiStreamPath;
import combatant.client.render.engine.ui.material.UiPathPaint;
import combatant.client.render.engine.uniform.MeshBuilder;

public final class UiPathEncoder implements UiPrimitiveEncoder<UiStreamPath, UiPathPaint> {
    private final UiPathRenderer paths = new UiPathRenderer();

    @Override public void encode(UiDrawContext context, UiGeometryComponent<UiStreamPath, UiPathPaint> component) {
        UiStreamPath path = component.geometry();
        UiPathPaint paint = component.material();
        boolean area = !path.closed() && paint.area() != null && paint.area().enabled();
        boolean glow = paint.glow() != null && paint.glow().enabled();
        boolean stroke = paint.stroke() != null && paint.stroke().enabled();
        if (path.count() < 2 || (!area && !glow && !stroke)) return;
        int count = path.curve() == UiPathCurve.SPLINE
                ? paths.resolveSpline(path.coordinates(), path.count(), path.closed())
                : paths.resolvePolyline(path.coordinates(), path.count(), path.closed());
        if (count < 2) return;
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.PATH, null, null);
        if (batch == null) return;
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = context.effectiveOpacity();
        if (area) {
            context.record(UiCommandKind.PATH);
            var layer = paint.area();
            paths.appendAreaToBaseline(mesh, count, layer.baseline(), layer.topStartArgb(), layer.topEndArgb(),
                    layer.bottomStartArgb(), layer.bottomEndArgb());
        }
        if (glow) {
            context.record(UiCommandKind.PATH);
            var layer = paint.glow();
            paths.appendStroke(mesh, count, path.closed(), layer.width(), layer.cap(), layer.join(),
                    layer.startArgb(), layer.endArgb());
        }
        if (stroke) {
            context.record(UiCommandKind.PATH);
            var layer = paint.stroke();
            paths.appendStroke(mesh, count, path.closed(), layer.width(), layer.cap(), layer.join(),
                    layer.startArgb(), layer.endArgb());
        }
    }
}
