/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.draw.impl.UiMeshPaint;
import combatant.client.render.engine.renderer.ui.encoder.UiPrimitiveEncoder;
import combatant.client.render.engine.renderer.ui.primitive.UiGeometryComponent;
import combatant.client.render.engine.ui.geometry.*;
import combatant.client.render.engine.ui.geometry.impl.UiPrimitive;
import combatant.client.render.engine.ui.material.*;

public final class UiPolygonEncoder implements UiPrimitiveEncoder<UiPrimitive, UiPaint> {
    private final int[] gradientTmp = new int[4];
    private final float[] primitivePointsTmp = new float[16];
    private double[] coordinates = new double[128];

    @Override public void encode(UiDrawContext context, UiGeometryComponent<UiPrimitive, UiPaint> component) {
        UiPrimitive geometry = component.geometry();
        UiMeshPaint.requireColorPaint(component.material());
        if (geometry.pointCount() < 3 || (!component.filled() && !component.stroke().enabled())) return;
        boolean styled = !component.filled() && component.stroke().hasCustomStyle();
        if (styled && (geometry.hasRoundedCorners() || geometry.rounding() > 0f))
            throw new IllegalArgumentException("Custom stroke style requires an explicit unrounded centerline contour");
        context.record(UiCommandKind.SHAPE);
        if (!styled && UiPolygonLowering.supportsAnalytic(geometry)) {
            analytic(context, geometry, component.material(), component.stroke(), component.filled());
        } else {
            tessellated(context, component);
        }
    }

    private void tessellated(UiDrawContext context, UiGeometryComponent<UiPrimitive, UiPaint> component) {
        UiPrimitive geometry = component.geometry();
        int count = geometry.pointCount();
        if (count > coordinates.length / 2) {
            coordinates = new double[Math.max(count, coordinates.length) * 2];
        }
        geometry.copyPoints(coordinates);
        if (component.filled()) {
            context.pathMesh().polygonPaint(coordinates, count, geometry.bounds(), component.material());
        } else {
            context.pathMesh().polylinePaint(coordinates, count, true, component.stroke(), geometry.bounds(), component.material());
        }
    }

    private void analytic(UiDrawContext context, UiPrimitive primitive, UiPaint paint, UiStroke stroke, boolean fill) {
        UiRect bounds = primitive.bounds();
        double w = bounds.width();
        double h = bounds.height();
        if (w <= 0.0 || h <= 0.0 || (!fill && (stroke == null || !stroke.enabled()))) return;

        UiPolygonLowering.writeVertices(primitive, primitivePointsTmp);
        float strokeWidth = !fill && stroke != null ? stroke.thickness() : 0.0f;
        float flags = fill ? 1.0f : 2.0f;
        float rounding = Math.min(primitive.rounding(), (float) Math.min(w, h) * 0.45f);
        double outset = !fill ? strokeWidth * 0.5 : 0.0;

        UiMeshPaint.submitPrimitiveQuad(context, bounds, paint, gradientTmp, primitivePointsTmp,
                primitive.pointCount(), rounding, strokeWidth, flags, outset);
    }
}
