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
import combatant.client.render.engine.ui.geometry.*;
import combatant.client.render.engine.ui.geometry.impl.UiPrimitive;
import combatant.client.render.engine.ui.material.*;
import combatant.client.render.engine.uniform.MeshBuilder;
import java.util.Arrays;

import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.*;

public final class UiPolygonEncoder implements UiPrimitiveEncoder<UiPrimitive, UiPaint> {
    private final int[] gradientTmp = new int[4];
    private final float[] primitivePointsTmp = new float[16];
    private double[] coordinates = new double[128];
    private int[] indices = new int[64];
    private int[] vertices = new int[64];
    private final UiPathRenderer paths = new UiPathRenderer();

    @Override public void encode(UiDrawContext context, UiGeometryComponent<UiPrimitive, UiPaint> component) {
        UiPrimitive geometry = component.geometry();
        if (geometry.pointCount() < 3 || (!component.filled() && !component.stroke().enabled())) return;
        context.record(UiCommandKind.SHAPE);
        if (UiPolygonLowering.supportsAnalytic(geometry)) {
            analytic(context, geometry, component.material(), component.stroke(), component.filled());
        } else {
            tessellated(context, component);
        }
    }

    private void tessellated(UiDrawContext context, UiGeometryComponent<UiPrimitive, UiPaint> component) {
        UiPrimitive geometry = component.geometry();
        UiPaint paint = component.material();
        UiRect bounds = geometry.bounds();
        int count = geometry.pointCount();
        if (count > indices.length) {
            int capacity = Math.max(count, indices.length * 2);
            coordinates = new double[capacity * 2];
            indices = new int[capacity];
            vertices = new int[capacity];
        }
        geometry.copyPoints(coordinates);
        context.record(UiCommandKind.PATH);
        if (component.filled()) {
            DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.SHAPE, null, null);
            if (batch == null) return;
            batch.mesh.alpha = context.effectiveOpacity();
            if (paint.kind() == UiPaintKind.LINEAR_GRADIENT) {
                appendPolygonGradient(batch.mesh, coordinates, count, indices, vertices,
                        bounds.x(), bounds.y(), bounds.width(), bounds.height(),
                        paint.topLeft(), paint.topRight(), paint.angleDeg(), paint.offsetPx());
            } else {
                appendPolygon(batch.mesh, coordinates, count, indices, vertices, paint.solidColor());
            }
        } else {
            int resolved = paths.resolvePolyline(coordinates, count, true);
            if (resolved < 2) return;
            DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.PATH, null, null);
            if (batch == null) return;
            batch.mesh.alpha = context.effectiveOpacity();
            UiStroke stroke = component.stroke();
            boolean round = stroke.cap() == UiPathCap.ROUND || stroke.join() == UiPathJoin.ROUND;
            UiPathCap cap = round ? UiPathCap.ROUND : UiPathCap.BUTT;
            UiPathJoin join = round ? UiPathJoin.ROUND : UiPathJoin.MITER;
            if (paint.kind() == UiPaintKind.LINEAR_GRADIENT) {
                paths.appendStrokeLinearGradient(batch.mesh, resolved, true, stroke.thickness(), cap, join,
                        bounds.x(), bounds.y(), bounds.width(), bounds.height(),
                        paint.topLeft(), paint.topRight(), paint.angleDeg(), paint.offsetPx());
            } else {
                paths.appendStroke(batch.mesh, resolved, true, stroke.thickness(), cap, join,
                        paint.solidColor(), paint.solidColor());
            }
        }
    }
    private void analytic(UiDrawContext context, UiPrimitive primitive, UiPaint paint, UiStroke stroke, boolean fill) {
        UiRect bounds = primitive.bounds();
        double x = bounds.x();
        double y = bounds.y();
        double w = bounds.width();
        double h = bounds.height();
        if (w <= 0.0 || h <= 0.0 || (!fill && (stroke == null || !stroke.enabled()))) return;

        int cTL = paint.topLeft();
        int cTR = paint.topRight();
        int cBR = paint.bottomRight();
        int cBL = paint.bottomLeft();
        if (paint.kind() == UiPaintKind.LINEAR_GRADIENT) {
            computeLinearGradientColors((float) w, (float) h,
                    paint.topLeft(), paint.topRight(), paint.angleDeg(), paint.offsetPx(), gradientTmp);
            cTL = gradientTmp[0];
            cTR = gradientTmp[1];
            cBR = gradientTmp[2];
            cBL = gradientTmp[3];
        }

        Arrays.fill(primitivePointsTmp, 0.0f);
        for (int i = 0; i < primitive.pointCount(); i++) {
            primitivePointsTmp[i * 2] = primitive.localX(i);
            primitivePointsTmp[i * 2 + 1] = primitive.localY(i);
        }
        float strokeWidth = !fill && stroke != null ? stroke.thickness() : 0.0f;
        float flags = fill ? 1.0f : 2.0f;
        float rounding = Math.min(primitive.rounding(), (float) Math.min(w, h) * 0.45f);
        double outset = !fill ? strokeWidth * 0.5 : 0.0;

        DrawBatch batch = context.batches().getOrCreateGeometry(UiBatchDescriptors.PRIMITIVE,
                x - outset, y - outset, x + w + outset, y + h + outset);
        if (batch == null) {
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = context.effectiveOpacity();
        mesh.ensureQuadCapacity();
        int i1 = appendPrimitiveVertex(mesh, x - outset, y - outset, cTL, bounds, primitivePointsTmp,
                primitive.pointCount(), rounding, strokeWidth, flags);
        int i2 = appendPrimitiveVertex(mesh, x - outset, y + h + outset, cBL, bounds, primitivePointsTmp,
                primitive.pointCount(), rounding, strokeWidth, flags);
        int i3 = appendPrimitiveVertex(mesh, x + w + outset, y + h + outset, cBR, bounds, primitivePointsTmp,
                primitive.pointCount(), rounding, strokeWidth, flags);
        int i4 = appendPrimitiveVertex(mesh, x + w + outset, y - outset, cTR, bounds, primitivePointsTmp,
                primitive.pointCount(), rounding, strokeWidth, flags);
        mesh.quad(i1, i2, i3, i4);
    }
    private static int appendPrimitiveVertex(MeshBuilder mesh,
                                             double x,
                                             double y,
                                             int argb,
                                             UiRect bounds,
                                             float[] points,
                                             int pointCount,
                                             float rounding,
                                             float strokeWidth,
                                             float flags) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        return mesh.vec2(x, y).local2(x, y).color(r, g, b, a)
                .vec4(bounds.x(), bounds.y(), bounds.width(), bounds.height())
                .vec4(points[0], points[1], points[2], points[3])
                .vec4(points[4], points[5], points[6], points[7])
                .vec4(points[8], points[9], points[10], points[11])
                .vec4(points[12], points[13], points[14], points[15])
                .vec4(pointCount, rounding, strokeWidth, flags)
                .next();
    }
}
