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
import combatant.client.render.engine.renderer.ui.encoder.UiPrimitiveEncoder;
import combatant.client.render.engine.renderer.ui.primitive.UiGeometryComponent;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.impl.UiCompoundSdf;
import combatant.client.render.engine.ui.material.*;
import combatant.client.render.engine.uniform.MeshBuilder;

import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.computeLinearGradientColors;

public final class UiCompoundEncoder implements UiPrimitiveEncoder<UiCompoundSdf, UiPaint> {
    private final int[] gradientTmp = new int[4];
    private final float[] payload = new float[16];
    @Override
    public void encode(UiDrawContext context, UiGeometryComponent<UiCompoundSdf, UiPaint> component) {
        UiCompoundSdf compound = component.geometry();
        UiPaint paint = component.material();
        UiStroke stroke = component.stroke();
        boolean fill = component.filled();
        if (!fill && !stroke.enabled()) return;
        context.record(UiCommandKind.SHAPE);
        UiRect bounds = compound.bounds();
        double x = bounds.x();
        double y = bounds.y();
        double w = bounds.width();
        double h = bounds.height();
        if (w <= 0.0 || h <= 0.0) return;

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

        java.util.Arrays.fill(payload, 0f);
        int mode;
        int sourceCount;
        if (compound.mode() == UiCompoundSdf.Mode.ISLAND_BLOB) {
            mode = 1;
            sourceCount = compound.circleCount();
            for (int i = 0; i < sourceCount; i++) {
                UiCompoundSdf.Circle circle = compound.circle(i);
                int o = i * 4;
                payload[o] = (float) (circle.centerX() - x);
                payload[o + 1] = (float) (circle.centerY() - y);
                payload[o + 2] = (float) circle.radius();
                payload[o + 3] = 0.0f;
            }
        } else {
            mode = compound.mode() == UiCompoundSdf.Mode.SMOOTH_SQUIRCLE_UNION ? 3 : 2;
            sourceCount = 2;
            UiRect first = compound.firstBox();
            UiRect second = compound.secondBox();
            payload[0] = (float) (first.x() - x);
            payload[1] = (float) (first.y() - y);
            payload[2] = first.width();
            payload[3] = first.height();
            payload[4] = (float) (second.x() - x);
            payload[5] = (float) (second.y() - y);
            payload[6] = second.width();
            payload[7] = second.height();
            if (mode == 3) {
                payload[8] = compound.firstSquircleExponent();
                payload[9] = compound.secondSquircleExponent();
            } else {
                payload[8] = compound.firstRadius();
                payload[9] = compound.secondRadius();
            }
        }

        float strokeWidth = !fill && stroke != null ? stroke.thickness() : 0.0f;
        float flags = fill ? 1.0f : 2.0f;
        float packedFlags = mode * 16.0f + flags;
        // Preserve smooth SDF coverage across the fractional outer edge.
        double outset = (!fill ? strokeWidth * 0.5 : 0.0) + 2.0;

        DrawBatch batch = context.batches().getOrCreateGeometry(UiBatchDescriptors.PRIMITIVE,
                x - outset, y - outset, x + w + outset, y + h + outset);
        if (batch == null) {
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = context.effectiveOpacity();
        mesh.ensureQuadCapacity();
        int i1 = appendCompoundSdfVertex(mesh, x - outset, y - outset, cTL, bounds, payload,
                sourceCount, compound.smoothing(), strokeWidth, packedFlags);
        int i2 = appendCompoundSdfVertex(mesh, x - outset, y + h + outset, cBL, bounds, payload,
                sourceCount, compound.smoothing(), strokeWidth, packedFlags);
        int i3 = appendCompoundSdfVertex(mesh, x + w + outset, y + h + outset, cBR, bounds, payload,
                sourceCount, compound.smoothing(), strokeWidth, packedFlags);
        int i4 = appendCompoundSdfVertex(mesh, x + w + outset, y - outset, cTR, bounds, payload,
                sourceCount, compound.smoothing(), strokeWidth, packedFlags);
        mesh.quad(i1, i2, i3, i4);
    }
    private static int appendCompoundSdfVertex(MeshBuilder mesh,
                                               double x,
                                               double y,
                                               int argb,
                                               UiRect bounds,
                                               float[] payload,
                                               int sourceCount,
                                               float smoothing,
                                               float strokeWidth,
                                               float packedFlags) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        return mesh.vec2(x, y).local2(x, y).color(r, g, b, a)
                .vec4(bounds.x(), bounds.y(), bounds.width(), bounds.height())
                .vec4(payload[0], payload[1], payload[2], payload[3])
                .vec4(payload[4], payload[5], payload[6], payload[7])
                .vec4(payload[8], payload[9], payload[10], payload[11])
                .vec4(payload[12], payload[13], payload[14], payload[15])
                .vec4(sourceCount, smoothing, strokeWidth, packedFlags)
                .next();
    }
}
