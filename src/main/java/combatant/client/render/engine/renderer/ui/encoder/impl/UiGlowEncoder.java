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
import combatant.client.render.engine.renderer.ui.draw.impl.UiProjectedRaster;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiSquircleProfile;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.material.UiGlowSpec;
import combatant.client.render.engine.ui.material.UiShadowSpec;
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
        roundedRectGlow(x, y, w, h, radius, UiGlowSpec.linear(softness, glow), argb);
    }

    public void roundedRectGlow(double x, double y, double w, double h,
                                float radius, UiGlowSpec spec, int argb) {
        if (!validBounds(x, y, w, h) || !Float.isFinite(radius)) return;
        appendProfiledGlow(x, y, w, h, clampRoundedRadius(radius, w, h), spec, argb);
    }

    public void squircleGlow(double x, double y, double w, double h,
                             float exponent, UiGlowSpec spec, int argb) {
        if (!validBounds(x, y, w, h) || !Float.isFinite(exponent)) return;
        appendProfiledGlow(x, y, w, h, -UiBoxShape.squircle(x, y, w, h, exponent).squircleExponent(), spec, argb);
    }

    private void appendProfiledGlow(double x, double y, double w, double h,
                                    float shape, UiGlowSpec spec, int argb) {
        if (spec == null || spec.intensity() <= 0.0f || (argb >>> 24) == 0) return;
        double reach = (double) spec.coreWidth() + spec.haloRadius();
        boolean inner = spec.side() == UiGlowSpec.Side.INNER;
        if (reach <= 0.0 || !inner && !validBounds(x - reach, y - reach, w + 2.0 * reach, h + 2.0 * reach)) return;
        UiRect bounds = UiRect.of(x, y, w, h);
        UiRect support = inner ? bounds : UiRect.of(x - reach, y - reach, w + 2.0 * reach, h + 2.0 * reach);
        UiRect raster = UiProjectedRaster.padded(support, 0.0f);
        if (!validBounds(raster.x(), raster.y(), raster.width(), raster.height())) return;
        appendGlowQuad(bounds, raster, inner ? 4f : 1f, shape, spec.softness(), spec.haloRadius(),
                spec.falloff().shaderId(), spec.coreWidth(), spec.intensity(), argb);
    }

    private void appendGlowQuad(UiRect bounds, UiRect raster, float kind, float shape, float softness,
                                float radius, float p0, float p1, float p2, int argb) {
        boolean auto = context.beginAutoBatch();
        try {
            DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.GLOW, null, null);
            if (batch == null) return;
            MeshBuilder mesh = batch.mesh;
            mesh.alpha = drawOpacity();
            mesh.ensureQuadCapacity();
            double x = raster.x(), y = raster.y();
            double right = x + raster.width(), bottom = y + raster.height();
            int i1 = UiSdfMeshWriter.appendGlowVertex(mesh, x, y, argb, bounds, kind, shape, softness, radius, p0, p1, p2, 0f);
            int i2 = UiSdfMeshWriter.appendGlowVertex(mesh, x, bottom, argb, bounds, kind, shape, softness, radius, p0, p1, p2, 0f);
            int i3 = UiSdfMeshWriter.appendGlowVertex(mesh, right, bottom, argb, bounds, kind, shape, softness, radius, p0, p1, p2, 0f);
            int i4 = UiSdfMeshWriter.appendGlowVertex(mesh, right, y, argb, bounds, kind, shape, softness, radius, p0, p1, p2, 0f);
            mesh.quad(i1, i2, i3, i4);
        } finally {
            context.endAutoBatch(auto);
        }
    }

    /** Analytic shadow with independent displacement, spread, blur and opacity. */
    public void shadow(double x, double y, double w, double h, float shape, UiShadowSpec spec, int argb) {
        if (spec == null || !validBounds(x, y, w, h) || !Float.isFinite(shape)
                || (argb >>> 24) == 0) return;
        UiRect bounds = UiRect.of(x, y, w, h);
        UiRect support = spec.support(bounds);
        if (support == null) return;
        UiRect raster = UiProjectedRaster.padded(support, 0f);
        if (!validBounds(raster.x(), raster.y(), raster.width(), raster.height())) return;
        boolean auto = context.beginAutoBatch();
        try {
            DrawBatch batch = context.batches().getOrCreateGeometry(UiBatchDescriptors.SHAPE,
                    raster.x(), raster.y(), (double) raster.x() + raster.width(), (double) raster.y() + raster.height());
            if (batch == null) return;
            MeshBuilder mesh = batch.mesh;
            mesh.alpha = drawOpacity();
            mesh.ensureQuadCapacity();
            double left = raster.x(), top = raster.y();
            double right = left + raster.width(), bottom = top + raster.height();
            float kind = UiFastShapeParams.KIND_PROFILED_SHADOW;
            float side = spec.side() == UiShadowSpec.Side.INNER ? 1f : 0f;
            int a = UiSdfMeshWriter.appendGeometryVertex(mesh, left, top, argb, bounds,
                    kind, shape, spec.blurRadius(), spec.opacity(), spec.offsetX(), spec.offsetY(), spec.spread(), side);
            int b = UiSdfMeshWriter.appendGeometryVertex(mesh, left, bottom, argb, bounds,
                    kind, shape, spec.blurRadius(), spec.opacity(), spec.offsetX(), spec.offsetY(), spec.spread(), side);
            int c = UiSdfMeshWriter.appendGeometryVertex(mesh, right, bottom, argb, bounds,
                    kind, shape, spec.blurRadius(), spec.opacity(), spec.offsetX(), spec.offsetY(), spec.spread(), side);
            int d = UiSdfMeshWriter.appendGeometryVertex(mesh, right, top, argb, bounds,
                    kind, shape, spec.blurRadius(), spec.opacity(), spec.offsetX(), spec.offsetY(), spec.spread(), side);
            mesh.quad(a, b, c, d);
        } finally {
            context.endAutoBatch(auto);
        }
    }

    public void roundedRectShadow(double x, double y, double w, double h,
                                  float radius, float softness, float spread, int argb) {
        if (!validBounds(x, y, w, h) || !Float.isFinite(radius)
                || !Float.isFinite(softness) || !Float.isFinite(spread) || spread <= 0.0f
                || !Float.isFinite((float) (y + h + spread)) || !Float.isFinite((float) (h + spread))) return;
        UiRect bounds = UiRect.of(x, y, w, h);
        UiRect raster = UiProjectedRaster.padded(UiRect.of(x, y, w, h + spread), 0.0f);
        float clampedRadius = clampRoundedRadius(radius, w, h);
        appendShadowQuad(bounds, raster, UiFastShapeParams.KIND_SHADOW, clampedRadius,
                Math.max(0.0f, softness), spread, argb, argb, argb, argb);
    }

    public void roundedRectSoftShadow(double x, double y, double w, double h,
                                      float radius, float blur, float innerAlpha, int argb) {
        if (!validSoftShadow(x, y, w, h, radius, blur, innerAlpha)) return;
        UiRect bounds = UiRect.of(x, y, w, h);
        appendShadowQuad(bounds, softShadowRaster(bounds, blur), UiFastShapeParams.KIND_SOFT_SHADOW,
                clampRoundedRadius(radius, w, h), Math.max(0.0f, blur), innerAlpha,
                argb, argb, argb, argb);
    }

    public void roundedRectSoftShadowGradient(double x, double y, double w, double h,
                                              float radius, float blur, float innerAlpha,
                                              int startArgb, int endArgb, float angleDeg) {
        if (!validSoftShadow(x, y, w, h, radius, blur, innerAlpha) || !Float.isFinite(angleDeg)) return;
        UiRect bounds = UiRect.of(x, y, w, h);
        UiRect raster = softShadowRaster(bounds, blur);
        computeLinearGradientColors(raster.width(), raster.height(), startArgb, endArgb, angleDeg, 0.0f, gradientTmp);
        appendShadowQuad(bounds, raster, UiFastShapeParams.KIND_SOFT_SHADOW,
                clampRoundedRadius(radius, w, h), Math.max(0.0f, blur), innerAlpha,
                gradientTmp[0], gradientTmp[3], gradientTmp[2], gradientTmp[1]);
    }

    private void squircleSoftShadow(double x, double y, double w, double h,
                                   UiSquircleProfile profile, float blur, float innerAlpha, int argb) {
        UiSquircleProfile safe = profile != null ? profile : UiSquircleProfile.STANDARD;
        squircleSoftShadow(x, y, w, h, safe.exponent(), blur, innerAlpha, argb);
    }

    private void squircleSoftShadow(double x, double y, double w, double h,
                                   float exponent, float blur, float innerAlpha, int argb) {
        if (!validSoftShadow(x, y, w, h, exponent, blur, innerAlpha)) return;
        UiBoxShape shape = UiBoxShape.squircle(x, y, w, h, exponent);
        UiRect bounds = UiRect.of(x, y, w, h);
        appendShadowQuad(bounds, softShadowRaster(bounds, blur), UiFastShapeParams.KIND_SOFT_SHADOW,
                -shape.squircleExponent(), Math.max(0.0f, blur), innerAlpha, argb, argb, argb, argb);
    }

    private static boolean validBounds(double x, double y, double w, double h) {
        return w > 0.0 && h > 0.0 && Float.isFinite((float) x) && Float.isFinite((float) y)
                && Float.isFinite((float) w) && Float.isFinite((float) h)
                && Float.isFinite((float) (x + w)) && Float.isFinite((float) (y + h));
    }

    private static boolean validSoftShadow(double x, double y, double w, double h,
                                           float shape, float blur, float innerAlpha) {
        if (!validBounds(x, y, w, h) || !Float.isFinite(shape)
                || !Float.isFinite(blur) || !Float.isFinite(innerAlpha)) return false;
        double expand = Math.max(0.0, blur) * 2.0;
        return validBounds(x - expand, y - expand, w + 2.0 * expand, h + 2.0 * expand);
    }

    private static UiRect softShadowRaster(UiRect bounds, float blur) {
        double expand = Math.max(0.0, blur) * 2.0;
        UiRect support = UiRect.of(bounds.x() - expand, bounds.y() - expand,
                bounds.width() + expand * 2.0, bounds.height() + expand * 2.0);
        return UiProjectedRaster.padded(support, 0.0f);
    }

    private void appendShadowQuad(UiRect bounds, UiRect raster, float kind, float shape, float softness,
                                  float amount, int topLeft, int bottomLeft, int bottomRight, int topRight) {
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreateGeometry(UiBatchDescriptors.SHAPE,
                raster.x(), raster.y(), (double) raster.x() + raster.width(), (double) raster.y() + raster.height());
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();
        mesh.ensureQuadCapacity();
        double x = raster.x(), y = raster.y();
        double right = x + raster.width(), bottom = y + raster.height();
        int i1 = UiSdfMeshWriter.appendGeometryVertex(mesh, x, y, topLeft, bounds, kind, shape, softness, amount);
        int i2 = UiSdfMeshWriter.appendGeometryVertex(mesh, x, bottom, bottomLeft, bounds, kind, shape, softness, amount);
        int i3 = UiSdfMeshWriter.appendGeometryVertex(mesh, right, bottom, bottomRight, bounds, kind, shape, softness, amount);
        int i4 = UiSdfMeshWriter.appendGeometryVertex(mesh, right, y, topRight, bounds, kind, shape, softness, amount);
        mesh.quad(i1, i2, i3, i4);
        context.endAutoBatch(auto);
    }

    public void radialGlowMasked(double x, double y, double w, double h,
                                 float radius, float softness,
                                 float glowRadius, float cx, float cy,
                                 int argb) {
        if (!validBounds(x, y, w, h) || !Float.isFinite(radius) || !Float.isFinite(softness)
                || !Float.isFinite(glowRadius) || glowRadius <= 0f || !Float.isFinite(cx)
                || !Float.isFinite(cy) || (argb >>> 24) == 0) return;
        UiRect bounds = UiRect.of(x, y, w, h);
        appendGlowQuad(bounds, bounds, 2f, clampRoundedRadius(radius, w, h),
                Math.max(0f, softness), glowRadius, cx, cy, 0f, argb);
    }

    public void rippleMasked(double x, double y, double w, double h,
                             float cornerRadius, float aaPx, float diskRadius,
                             float cx, float cy, int argb) {
        if (!validBounds(x, y, w, h) || !Float.isFinite(cornerRadius) || !Float.isFinite(aaPx)
                || !Float.isFinite(diskRadius) || diskRadius <= 0f || !Float.isFinite(cx)
                || !Float.isFinite(cy) || (argb >>> 24) == 0) return;
        UiRect bounds = UiRect.of(x, y, w, h);
        appendGlowQuad(bounds, bounds, 3f, clampRoundedRadius(cornerRadius, w, h),
                Math.max(.5f, aaPx), diskRadius, cx, cy, 0f, argb);
    }
}
