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
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.uniform.MeshBuilder;
import java.awt.Color;
import net.minecraft.util.Mth;

import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.computeLinearGradientColors;
import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.normalizeDegrees;

public final class UiRadialEncoder {
    private final UiDrawContext context;
    private final int[] gradientTmp = new int[4];

    public UiRadialEncoder(UiDrawContext context) {
        this.context = context;
    }

    private double drawOpacity() {
        return context.effectiveOpacity();
    }

    public void circle(double cx, double cy, double radius, int argb) {
        circle(cx, cy, radius, 1.1f, argb);
    }

    public void circle(double cx, double cy, double radius, Color color) {
        circle(cx, cy, radius, color != null ? color.getRGB() : 0);
    }

    public void circle(double cx, double cy, double radius, float softness, int argb) {
        context.record(UiCommandKind.SHAPE);
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.SHAPE, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();

        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        double outerRadius = radius + Math.max(0.0f, softness);
        double x = cx - outerRadius;
        double y = cy - outerRadius;
        double w = outerRadius * 2.0;
        double h = outerRadius * 2.0;

        if (RenderWarpStack.active()) {
            context.sdfMeshWriter().appendProjectedSdfQuad(mesh, x, y, w, h, argb, argb, argb, argb,
                    UiRect.of(x, y, w, h), UiFastShapeParams.KIND_CIRCLE, (float) radius, softness, 0.0f, true, 0f);
        } else {
            mesh.ensureQuadCapacity();
            int i1 = UiSdfMeshWriter.appendGeometryVertex(mesh, x, y, argb, UiRect.of(x, y, w, h),
                    UiFastShapeParams.KIND_CIRCLE, (float) radius, softness, 0f);
            int i2 = UiSdfMeshWriter.appendGeometryVertex(mesh, x, y + h, argb, UiRect.of(x, y, w, h),
                    UiFastShapeParams.KIND_CIRCLE, (float) radius, softness, 0f);
            int i3 = UiSdfMeshWriter.appendGeometryVertex(mesh, x + w, y + h, argb, UiRect.of(x, y, w, h),
                    UiFastShapeParams.KIND_CIRCLE, (float) radius, softness, 0f);
            int i4 = UiSdfMeshWriter.appendGeometryVertex(mesh, x + w, y, argb, UiRect.of(x, y, w, h),
                    UiFastShapeParams.KIND_CIRCLE, (float) radius, softness, 0f);
            mesh.quad(i1, i2, i3, i4);
        }

        context.endAutoBatch(auto);
    }

    public void circleStroke(double cx, double cy, double radius, double thickness, int argb) {
        circleStroke(cx, cy, radius, thickness, 1.1f, argb);
    }

    public void circleStroke(double cx, double cy, double radius, double thickness, float softness, int argb) {
        context.record(UiCommandKind.SHAPE);
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.SHAPE, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();

        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        float stroke = (float) Math.max(0.0, thickness);
        double outerRadius = radius + stroke * 0.5 + softness;
        double x = cx - outerRadius;
        double y = cy - outerRadius;
        double w = outerRadius * 2.0;
        double h = outerRadius * 2.0;

        if (RenderWarpStack.active()) {
            context.sdfMeshWriter().appendProjectedSdfQuad(mesh, x, y, w, h, argb, argb, argb, argb,
                    UiRect.of(x, y, w, h), UiFastShapeParams.KIND_CIRCLE, (float) radius, softness, stroke, true, 0f);
        } else {
            mesh.ensureQuadCapacity();
            UiRect bounds = UiRect.of(x, y, w, h);
            int i1 = UiSdfMeshWriter.appendGeometryVertex(mesh, x, y, argb, bounds,
                    UiFastShapeParams.KIND_CIRCLE, (float) radius, softness, stroke);
            int i2 = UiSdfMeshWriter.appendGeometryVertex(mesh, x, y + h, argb, bounds,
                    UiFastShapeParams.KIND_CIRCLE, (float) radius, softness, stroke);
            int i3 = UiSdfMeshWriter.appendGeometryVertex(mesh, x + w, y + h, argb, bounds,
                    UiFastShapeParams.KIND_CIRCLE, (float) radius, softness, stroke);
            int i4 = UiSdfMeshWriter.appendGeometryVertex(mesh, x + w, y, argb, bounds,
                    UiFastShapeParams.KIND_CIRCLE, (float) radius, softness, stroke);
            mesh.quad(i1, i2, i3, i4);
        }

        context.endAutoBatch(auto);
    }

    public void arcStroke(double cx, double cy, double radius, double thickness,
                          float startAngleDeg, float endAngleDeg, int argb) {
        arcStroke(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, 1.1f, argb);
    }

    public void arcStroke(double cx, double cy, double radius, double thickness,
                          float startAngleDeg, float endAngleDeg, float softness, int argb) {
        arcStrokeQuad(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, softness, true,
                argb, argb, argb, argb);
    }

    public void arcStrokeFlat(double cx, double cy, double radius, double thickness,
                              float startAngleDeg, float endAngleDeg, float softness, int argb) {
        arcStrokeQuad(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, softness, false,
                argb, argb, argb, argb);
    }

    public void arcStrokeFlat(double cx, double cy, double radius, double thickness,
                              float startAngleDeg, float endAngleDeg, int argb) {
        arcStrokeFlat(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, 0.0f, argb);
    }

    public void arcStrokeGradient(double cx, double cy, double radius, double thickness,
                                  float startAngleDeg, float endAngleDeg, float softness,
                                  int startArgb, int endArgb, float angleDeg) {
        arcStrokeGradient(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, softness,
                startArgb, endArgb, angleDeg, 0.0f);
    }

    public void arcStrokeGradient(double cx, double cy, double radius, double thickness,
                                  float startAngleDeg, float endAngleDeg,
                                  int startArgb, int endArgb, float angleDeg) {
        arcStrokeGradient(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, 0.0f,
                startArgb, endArgb, angleDeg, 0.0f);
    }

    public void arcStrokeGradient(double cx, double cy, double radius, double thickness,
                                  float startAngleDeg, float endAngleDeg,
                                  int startArgb, int endArgb, float angleDeg, float offsetPx) {
        arcStrokeGradient(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, 0.0f,
                startArgb, endArgb, angleDeg, offsetPx);
    }

    public void arcStrokeGradient(double cx, double cy, double radius, double thickness,
                                  float startAngleDeg, float endAngleDeg, float softness,
                                  int startArgb, int endArgb, float angleDeg, float offsetPx) {
        double outerRadius = radius + Math.max(0.0, thickness) * 0.5 + softness;
        computeLinearGradientColors((float) (outerRadius * 2.0), (float) (outerRadius * 2.0),
                startArgb, endArgb, angleDeg, offsetPx, gradientTmp);
        arcStrokeQuad(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, softness, true,
                gradientTmp[0], gradientTmp[1], gradientTmp[2], gradientTmp[3]);
    }

    public void arcStrokeHashedGradient(double cx, double cy, double radius, double thickness,
                                        float startAngleDeg, float endAngleDeg, float softness,
                                        int startArgb, int endArgb, float angleDeg, float offsetPx,
                                        float hashTime) {
        double outerRadius = radius + Math.max(0.0, thickness) * 0.5 + softness;
        computeLinearGradientColors((float) (outerRadius * 2.0), (float) (outerRadius * 2.0),
                startArgb, endArgb, angleDeg, offsetPx, gradientTmp);
        arcStrokeQuadInternal(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, softness, true,
                gradientTmp[0], gradientTmp[1], gradientTmp[2], gradientTmp[3],
                1.0f, Math.max(0.0f, hashTime));
    }

    private void arcStrokeQuad(double cx, double cy, double radius, double thickness,
                              float startAngleDeg, float endAngleDeg, float softness,
                              int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        arcStrokeQuad(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, softness, true,
                cTopLeft, cTopRight, cBottomRight, cBottomLeft);
    }

    private void arcStrokeQuad(double cx, double cy, double radius, double thickness,
                              float startAngleDeg, float endAngleDeg, float softness, boolean caps,
                              int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        arcStrokeQuadInternal(cx, cy, radius, thickness, startAngleDeg, endAngleDeg, softness, caps,
                cTopLeft, cTopRight, cBottomRight, cBottomLeft, 0.0f, 0.0f);
    }

    private void arcStrokeQuadInternal(double cx, double cy, double radius, double thickness,
                                       float startAngleDeg, float endAngleDeg, float softness, boolean caps,
                                       int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft,
                                       float historyMode, float historyTime) {
        float rawSweep = endAngleDeg - startAngleDeg;
        float start = normalizeDegrees(startAngleDeg);
        float sweep;
        if (historyMode > 0.5f) {
            // The history shader needs the complete ring quad so already completed virtual
            // layers remain visible underneath the current-hour sweep.
            sweep = 360.0f;
        } else {
            if (Math.abs(rawSweep) <= 0.001f) {
                return;
            }
            if (Math.abs(rawSweep) >= 359.99f) {
                sweep = 360.0f;
            } else {
                sweep = rawSweep % 360.0f;
                if (sweep <= 0.0f) sweep += 360.0f;
            }
        }
        float end = normalizeDegrees(start + sweep);

        context.record(UiCommandKind.SHAPE);
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.SHAPE, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();

        mesh.ensureQuadCapacity();

        float stroke = (float) Math.max(0.0, thickness);
        double outerRadius = radius + stroke * 0.5 + softness;
        double x = cx - outerRadius;
        double y = cy - outerRadius;
        double w = outerRadius * 2.0;
        double h = outerRadius * 2.0;

        int tlA = (cTopLeft >>> 24) & 0xFF;
        int tlR = (cTopLeft >>> 16) & 0xFF;
        int tlG = (cTopLeft >>> 8) & 0xFF;
        int tlB = cTopLeft & 0xFF;
        int trA = (cTopRight >>> 24) & 0xFF;
        int trR = (cTopRight >>> 16) & 0xFF;
        int trG = (cTopRight >>> 8) & 0xFF;
        int trB = cTopRight & 0xFF;
        int brA = (cBottomRight >>> 24) & 0xFF;
        int brR = (cBottomRight >>> 16) & 0xFF;
        int brG = (cBottomRight >>> 8) & 0xFF;
        int brB = cBottomRight & 0xFF;
        int blA = (cBottomLeft >>> 24) & 0xFF;
        int blR = (cBottomLeft >>> 16) & 0xFF;
        int blG = (cBottomLeft >>> 8) & 0xFF;
        int blB = cBottomLeft & 0xFF;

        UiRect arcBounds = UiRect.of(x, y, w, h);
        int i1 = UiSdfMeshWriter.appendGeometryVertex(mesh, x, y, cTopLeft, arcBounds,
                UiFastShapeParams.KIND_ARC, (float) radius, softness, stroke, start, end, caps ? 1f : 0f, 0f,
                historyMode, historyTime, 0f, 0f);
        int i2 = UiSdfMeshWriter.appendGeometryVertex(mesh, x, y + h, cBottomLeft, arcBounds,
                UiFastShapeParams.KIND_ARC, (float) radius, softness, stroke, start, end, caps ? 1f : 0f, 0f,
                historyMode, historyTime, 0f, 0f);
        int i3 = UiSdfMeshWriter.appendGeometryVertex(mesh, x + w, y + h, cBottomRight, arcBounds,
                UiFastShapeParams.KIND_ARC, (float) radius, softness, stroke, start, end, caps ? 1f : 0f, 0f,
                historyMode, historyTime, 0f, 0f);
        int i4 = UiSdfMeshWriter.appendGeometryVertex(mesh, x + w, y, cTopRight, arcBounds,
                UiFastShapeParams.KIND_ARC, (float) radius, softness, stroke, start, end, caps ? 1f : 0f, 0f,
                historyMode, historyTime, 0f, 0f);
        mesh.quad(i1, i2, i3, i4);

        context.endAutoBatch(auto);
    }

    public void orbizRing(double cx, double cy,
                          double radius, double thickness,
                          float startAngleDeg, float sweepAngleDeg,
                          float softness, float glowRadius, float glowStrength,
                          int primaryArgb, int secondaryArgb,
                          int colorMode, float angularOffset, float angularCycles,
                          float trackAlpha, float bodyAlpha, float headBoost,
                          float trackGlow, boolean caps) {
        if (radius <= 0.0 || thickness <= 0.0) return;
        if (((primaryArgb >>> 24) & 0xFF) <= 0 && ((secondaryArgb >>> 24) & 0xFF) <= 0) return;

        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.ORBIZ_RING, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();

        mesh.ensureQuadCapacity();

        int a = (primaryArgb >>> 24) & 0xFF;
        int r = (primaryArgb >>> 16) & 0xFF;
        int g = (primaryArgb >>> 8) & 0xFF;
        int b = primaryArgb & 0xFF;

        float sr = ((secondaryArgb >>> 16) & 0xFF) / 255.0f;
        float sg = ((secondaryArgb >>> 8) & 0xFF) / 255.0f;
        float sb = (secondaryArgb & 0xFF) / 255.0f;
        float sa = ((secondaryArgb >>> 24) & 0xFF) / 255.0f;

        float stroke = (float) Math.max(0.0, thickness);
        float ringRadius = (float) Math.max(0.0, radius);
        float soft = Math.max(0.0f, softness);
        float glow = Math.max(0.0f, glowRadius);
        float expand = stroke * 0.5f + soft + glow + 1.0f;
        double outerRadius = radius + expand;
        double x = cx - outerRadius;
        double y = cy - outerRadius;
        double w = outerRadius * 2.0;
        double h = outerRadius * 2.0;
        double ringX = cx - radius;
        double ringY = cy - radius;
        double ringSize = radius * 2.0;

        float start = normalizeDegrees(startAngleDeg);
        float sweep = Math.clamp(sweepAngleDeg, 0.0f, 360.0f);
        float offset = angularOffset - (float) Math.floor(angularOffset);
        float cycles = Math.max(0.001f, angularCycles);
        float mode = Math.max(0, colorMode);
        float track = Math.clamp(trackAlpha, 0.0f, 1.0f);
        float body = Math.clamp(bodyAlpha, 0.0f, 1.0f);
        float glowPower = Math.max(0.0f, glowStrength);
        float head = Math.max(0.0f, headBoost);
        float trackGlowAmount = Math.clamp(trackGlow, 0.0f, 1.0f);

        int i1 = mesh.vec2(x, y).local2(x, y).color(r, g, b, a)
                .vec4(ringX, ringY, ringSize, ringSize)
                .vec4(ringRadius, soft, stroke, start)
                .vec4(sweep, glow, glowPower, mode)
                .vec4(sr, sg, sb, sa)
                .vec4(offset, cycles, 0.0f, caps ? 1.0f : 0.0f)
                .vec4(track, body, head, trackGlowAmount)
                .next();
        int i2 = mesh.vec2(x, y + h).local2(x, y + h).color(r, g, b, a)
                .vec4(ringX, ringY, ringSize, ringSize)
                .vec4(ringRadius, soft, stroke, start)
                .vec4(sweep, glow, glowPower, mode)
                .vec4(sr, sg, sb, sa)
                .vec4(offset, cycles, 0.0f, caps ? 1.0f : 0.0f)
                .vec4(track, body, head, trackGlowAmount)
                .next();
        int i3 = mesh.vec2(x + w, y + h).local2(x + w, y + h).color(r, g, b, a)
                .vec4(ringX, ringY, ringSize, ringSize)
                .vec4(ringRadius, soft, stroke, start)
                .vec4(sweep, glow, glowPower, mode)
                .vec4(sr, sg, sb, sa)
                .vec4(offset, cycles, 0.0f, caps ? 1.0f : 0.0f)
                .vec4(track, body, head, trackGlowAmount)
                .next();
        int i4 = mesh.vec2(x + w, y).local2(x + w, y).color(r, g, b, a)
                .vec4(ringX, ringY, ringSize, ringSize)
                .vec4(ringRadius, soft, stroke, start)
                .vec4(sweep, glow, glowPower, mode)
                .vec4(sr, sg, sb, sa)
                .vec4(offset, cycles, 0.0f, caps ? 1.0f : 0.0f)
                .vec4(track, body, head, trackGlowAmount)
                .next();
        mesh.quad(i1, i2, i3, i4);

        context.endAutoBatch(auto);
    }
}
