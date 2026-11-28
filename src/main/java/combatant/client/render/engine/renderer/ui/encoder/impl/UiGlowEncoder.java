/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import combatant.client.render.engine.renderer.ui.DrawBatch;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.draw.UiFastShapeParams;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiSquircleProfile;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.uniform.MeshBuilder;

import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.clampRoundedRadius;
import static combatant.client.render.engine.renderer.ui.draw.impl.UiMeshGeometry.computeLinearGradientColors;

public final class UiGlowEncoder {
    private final UiDrawContext context;
    private final int[] gradientTmp = new int[4];

    public UiGlowEncoder(UiDrawContext context) {
        this.context = context;
    }

    private double drawOpacity() {
        return context.effectiveOpacity();
    }

    public void circleSoftShadow(double cx, double cy, double radius, float blur, float innerAlpha, int argb) {
        if (radius <= 0.0) return;
        double size = radius * 2.0;
        roundedRectSoftShadow(cx - radius, cy - radius, size, size, (float) radius, blur, innerAlpha, argb);
    }

    public void roundedRectGlow(double x, double y, double w, double h,
                                float radius, float softness, float glow, int argb) {
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.GLOW, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();

        mesh.ensureQuadCapacity();

        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        float clampedRadius = clampRoundedRadius(radius, w, h);

        double expand = glow;
        double gx = x - expand;
        double gy = y - expand;
        double gw = w + expand * 2.0f;
        double gh = h + expand * 2.0f;

        UiRect bounds = UiRect.of(x, y, w, h);
        int i1 = UiSdfMeshWriter.appendGlowVertex(mesh, gx, gy, argb, bounds, 1f, clampedRadius, softness, glow, 0f, 0f);
        int i2 = UiSdfMeshWriter.appendGlowVertex(mesh, gx, gy + gh, argb, bounds, 1f, clampedRadius, softness, glow, 0f, 0f);
        int i3 = UiSdfMeshWriter.appendGlowVertex(mesh, gx + gw, gy + gh, argb, bounds, 1f, clampedRadius, softness, glow, 0f, 0f);
        int i4 = UiSdfMeshWriter.appendGlowVertex(mesh, gx + gw, gy, argb, bounds, 1f, clampedRadius, softness, glow, 0f, 0f);
        mesh.quad(i1, i2, i3, i4);

        context.endAutoBatch(auto);
    }

    public void roundedRectShadow(double x, double y, double w, double h,
                                  float radius, float softness, float spread, int argb) {
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.SHAPE, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();

        mesh.ensureQuadCapacity();

        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        float clampedRadius = clampRoundedRadius(radius, w, h);

        double expandX = 2.0f;
        double expandY = spread + 2.0f;
        double gx = x - expandX;
        double gw = w + expandX * 2.0f;
        double gy = y;
        double gh = h + expandY;

        UiRect bounds = UiRect.of(x, y, w, h);
        int i1 = UiSdfMeshWriter.appendGeometryVertex(mesh, gx, gy, argb, bounds,
                UiFastShapeParams.KIND_SHADOW, clampedRadius, softness, spread);
        int i2 = UiSdfMeshWriter.appendGeometryVertex(mesh, gx, gy + gh, argb, bounds,
                UiFastShapeParams.KIND_SHADOW, clampedRadius, softness, spread);
        int i3 = UiSdfMeshWriter.appendGeometryVertex(mesh, gx + gw, gy + gh, argb, bounds,
                UiFastShapeParams.KIND_SHADOW, clampedRadius, softness, spread);
        int i4 = UiSdfMeshWriter.appendGeometryVertex(mesh, gx + gw, gy, argb, bounds,
                UiFastShapeParams.KIND_SHADOW, clampedRadius, softness, spread);
        mesh.quad(i1, i2, i3, i4);

        context.endAutoBatch(auto);
    }

    public void roundedRectSoftShadow(double x, double y, double w, double h,
                                      float radius, float blur, float innerAlpha, int argb) {
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.SHAPE, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();

        mesh.ensureQuadCapacity();

        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        double expand = blur * 2.0;
        double sx = x - expand;
        double sy = y - expand;
        double sw = w + expand * 2.0;
        double sh = h + expand * 2.0;

        UiRect bounds = UiRect.of(x, y, w, h);
        int i1 = UiSdfMeshWriter.appendGeometryVertex(mesh, sx, sy, argb, bounds,
                UiFastShapeParams.KIND_SOFT_SHADOW, radius, blur, innerAlpha);
        int i2 = UiSdfMeshWriter.appendGeometryVertex(mesh, sx, sy + sh, argb, bounds,
                UiFastShapeParams.KIND_SOFT_SHADOW, radius, blur, innerAlpha);
        int i3 = UiSdfMeshWriter.appendGeometryVertex(mesh, sx + sw, sy + sh, argb, bounds,
                UiFastShapeParams.KIND_SOFT_SHADOW, radius, blur, innerAlpha);
        int i4 = UiSdfMeshWriter.appendGeometryVertex(mesh, sx + sw, sy, argb, bounds,
                UiFastShapeParams.KIND_SOFT_SHADOW, radius, blur, innerAlpha);
        mesh.quad(i1, i2, i3, i4);

        context.endAutoBatch(auto);
    }

    public void roundedRectSoftShadowGradient(double x, double y, double w, double h,
                                              float radius, float blur, float innerAlpha,
                                              int startArgb, int endArgb, float angleDeg) {
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.SHAPE, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();

        mesh.ensureQuadCapacity();

        double expand = blur * 2.0;
        double sx = x - expand;
        double sy = y - expand;
        double sw = w + expand * 2.0;
        double sh = h + expand * 2.0;

        computeLinearGradientColors((float) sw, (float) sh, startArgb, endArgb, angleDeg, 0.0f, gradientTmp);
        int topLeft = gradientTmp[0];
        int topRight = gradientTmp[1];
        int bottomRight = gradientTmp[2];
        int bottomLeft = gradientTmp[3];

        int tlA = (topLeft >>> 24) & 0xFF;
        int tlR = (topLeft >>> 16) & 0xFF;
        int tlG = (topLeft >>> 8) & 0xFF;
        int tlB = topLeft & 0xFF;
        int trA = (topRight >>> 24) & 0xFF;
        int trR = (topRight >>> 16) & 0xFF;
        int trG = (topRight >>> 8) & 0xFF;
        int trB = topRight & 0xFF;
        int brA = (bottomRight >>> 24) & 0xFF;
        int brR = (bottomRight >>> 16) & 0xFF;
        int brG = (bottomRight >>> 8) & 0xFF;
        int brB = bottomRight & 0xFF;
        int blA = (bottomLeft >>> 24) & 0xFF;
        int blR = (bottomLeft >>> 16) & 0xFF;
        int blG = (bottomLeft >>> 8) & 0xFF;
        int blB = bottomLeft & 0xFF;

        UiRect bounds = UiRect.of(x, y, w, h);
        int i1 = UiSdfMeshWriter.appendGeometryVertex(mesh, sx, sy, topLeft, bounds,
                UiFastShapeParams.KIND_SOFT_SHADOW, radius, blur, innerAlpha);
        int i2 = UiSdfMeshWriter.appendGeometryVertex(mesh, sx, sy + sh, bottomLeft, bounds,
                UiFastShapeParams.KIND_SOFT_SHADOW, radius, blur, innerAlpha);
        int i3 = UiSdfMeshWriter.appendGeometryVertex(mesh, sx + sw, sy + sh, bottomRight, bounds,
                UiFastShapeParams.KIND_SOFT_SHADOW, radius, blur, innerAlpha);
        int i4 = UiSdfMeshWriter.appendGeometryVertex(mesh, sx + sw, sy, topRight, bounds,
                UiFastShapeParams.KIND_SOFT_SHADOW, radius, blur, innerAlpha);
        mesh.quad(i1, i2, i3, i4);

        context.endAutoBatch(auto);
    }

    private void squircleSoftShadow(double x, double y, double w, double h,
                                   UiSquircleProfile profile, float blur, float innerAlpha, int argb) {
        UiSquircleProfile safe = profile != null ? profile : UiSquircleProfile.STANDARD;
        squircleSoftShadow(x, y, w, h, safe.exponent(), blur, innerAlpha, argb);
    }

    private void squircleSoftShadow(double x, double y, double w, double h,
                                   float exponent, float blur, float innerAlpha, int argb) {
        UiBoxShape shape = UiBoxShape.squircle(x, y, w, h, exponent);
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.SHAPE, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();
        mesh.ensureQuadCapacity();

        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        double expand = blur * 2.0;
        double sx = x - expand;
        double sy = y - expand;
        double sw = w + expand * 2.0;
        double sh = h + expand * 2.0;
        float encodedShape = -shape.squircleExponent();

        UiRect bounds = UiRect.of(x, y, w, h);
        int i1 = UiSdfMeshWriter.appendGeometryVertex(mesh, sx, sy, argb, bounds,
                UiFastShapeParams.KIND_SOFT_SHADOW, encodedShape, blur, innerAlpha);
        int i2 = UiSdfMeshWriter.appendGeometryVertex(mesh, sx, sy + sh, argb, bounds,
                UiFastShapeParams.KIND_SOFT_SHADOW, encodedShape, blur, innerAlpha);
        int i3 = UiSdfMeshWriter.appendGeometryVertex(mesh, sx + sw, sy + sh, argb, bounds,
                UiFastShapeParams.KIND_SOFT_SHADOW, encodedShape, blur, innerAlpha);
        int i4 = UiSdfMeshWriter.appendGeometryVertex(mesh, sx + sw, sy, argb, bounds,
                UiFastShapeParams.KIND_SOFT_SHADOW, encodedShape, blur, innerAlpha);
        mesh.quad(i1, i2, i3, i4);
        context.endAutoBatch(auto);
    }

    public void radialGlowMasked(double x, double y, double w, double h,
                                 float radius, float softness,
                                 float glowRadius, float cx, float cy,
                                 int argb) {
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.GLOW, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();

        mesh.ensureQuadCapacity();

        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        float clampedRadius = clampRoundedRadius(radius, w, h);

        UiRect bounds = UiRect.of(x, y, w, h);
        int i1 = UiSdfMeshWriter.appendGlowVertex(mesh, x, y, argb, bounds, 2f, clampedRadius, softness, glowRadius, cx, cy);
        int i2 = UiSdfMeshWriter.appendGlowVertex(mesh, x, y + h, argb, bounds, 2f, clampedRadius, softness, glowRadius, cx, cy);
        int i3 = UiSdfMeshWriter.appendGlowVertex(mesh, x + w, y + h, argb, bounds, 2f, clampedRadius, softness, glowRadius, cx, cy);
        int i4 = UiSdfMeshWriter.appendGlowVertex(mesh, x + w, y, argb, bounds, 2f, clampedRadius, softness, glowRadius, cx, cy);
        mesh.quad(i1, i2, i3, i4);

        context.endAutoBatch(auto);
    }

    public void rippleMasked(double x, double y, double w, double h,
                             float cornerRadius, float aaPx, float diskRadius,
                             float cx, float cy, int argb) {
        if (diskRadius <= 0f || ((argb >>> 24) & 0xFF) == 0) return;
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.GLOW, null, null);
        if (batch == null) { context.endAutoBatch(auto); return; }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();
        mesh.ensureQuadCapacity();
        UiRect bounds = UiRect.of(x, y, w, h);
        float corner = clampRoundedRadius(cornerRadius, w, h);
        float aa = Math.max(.5f, aaPx);
        int i1 = UiSdfMeshWriter.appendGlowVertex(mesh,x,y,argb,bounds,3f,corner,aa,diskRadius,cx,cy);
        int i2 = UiSdfMeshWriter.appendGlowVertex(mesh,x,y+h,argb,bounds,3f,corner,aa,diskRadius,cx,cy);
        int i3 = UiSdfMeshWriter.appendGlowVertex(mesh,x+w,y+h,argb,bounds,3f,corner,aa,diskRadius,cx,cy);
        int i4 = UiSdfMeshWriter.appendGlowVertex(mesh,x+w,y,argb,bounds,3f,corner,aa,diskRadius,cx,cy);
        mesh.quad(i1,i2,i3,i4);
        context.endAutoBatch(auto);
    }
}
