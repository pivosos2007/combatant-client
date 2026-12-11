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
import combatant.client.render.engine.uniform.MeshBuilder;

public final class UiSdfMeshWriter {
    private final int[] projectedVertices = new int[16];

    public static int appendShapeVertex(MeshBuilder mesh, double x, double y, int argb,
                                         UiRect bounds, UiFastShapeParams p) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        mesh.vec2(x, y).local2(x, y);
        return mesh.color(r, g, b, a)
                .vec4(bounds.x(), bounds.y(), bounds.width(), bounds.height())
                .vec4(p.kind(), p.shape(), p.strokeWidth(), p.flags())
                .vec4(0f, 0f, 0f, 0f)
                .vec4(0f, 0f, 0f, 0f).next();
    }

    public static int appendGeometryVertex(MeshBuilder mesh, double x, double y, int argb, UiRect bounds,
                                            float p0, float p1, float p2, float p3) {
        return appendGeometryVertex(mesh, x, y, argb, bounds, p0, p1, p2, p3,
                0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f);
    }

    public static int appendGeometryVertex(MeshBuilder mesh, double x, double y, int argb, UiRect bounds,
                                            float p0, float p1, float p2, float p3,
                                            float p20, float p21, float p22, float p23) {
        return appendGeometryVertex(mesh, x, y, argb, bounds, p0, p1, p2, p3,
                p20, p21, p22, p23, 0f, 0f, 0f, 0f);
    }

    public static int appendGeometryVertex(MeshBuilder mesh, double x, double y, int argb, UiRect bounds,
                                            float p0, float p1, float p2, float p3,
                                            float p20, float p21, float p22, float p23,
                                            float p30, float p31, float p32, float p33) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        return mesh.vec2(x, y).local2(x, y).color(r, g, b, a)
                .vec4(bounds.x(), bounds.y(), bounds.width(), bounds.height())
                .vec4(p0, p1, p2, p3)
                .vec4(p20, p21, p22, p23)
                .vec4(p30, p31, p32, p33).next();
    }

    static void appendGeometryQuad(MeshBuilder mesh,
                                           double x, double y, double width, double height,
                                           int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft) {
        mesh.ensureQuadCapacity();
        UiRect bounds = UiRect.of(x, y, width, height);
        int i1 = appendGeometryVertex(mesh, x, y, cTopLeft, bounds,
                UiFastShapeParams.KIND_RECT, 0f, 0f, 0f);
        int i2 = appendGeometryVertex(mesh, x, y + height, cBottomLeft, bounds,
                UiFastShapeParams.KIND_RECT, 0f, 0f, 0f);
        int i3 = appendGeometryVertex(mesh, x + width, y + height, cBottomRight, bounds,
                UiFastShapeParams.KIND_RECT, 0f, 0f, 0f);
        int i4 = appendGeometryVertex(mesh, x + width, y, cTopRight, bounds,
                UiFastShapeParams.KIND_RECT, 0f, 0f, 0f);
        mesh.quad(i1, i2, i3, i4);
    }

    public static int appendGlowVertex(MeshBuilder mesh, double x, double y, int argb, UiRect bounds,
                                        float kind, float radius, float softness, float glowRadius,
                                        float centerX, float centerY) {
        return appendGlowVertex(mesh, x, y, argb, bounds, kind, radius, softness, glowRadius,
                kind < 1.5f ? 0f : centerX, kind < 1.5f ? 0f : centerY, kind < 1.5f ? 1f : 0f, 0f);
    }

    /** Params2 is (falloff id, core width, intensity, 0) for exterior glow; (center x, center y, 0, 0) for masked effects. */
    public static int appendGlowVertex(MeshBuilder mesh, double x, double y, int argb, UiRect bounds,
                                       float kind, float radius, float softness, float glowRadius,
                                       float p0, float p1, float p2, float p3) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        return mesh.vec2(x, y).rawLocal2(x, y).color(r, g, b, a)
                .vec4(bounds.x(), bounds.y(), bounds.width(), bounds.height())
                .vec4(kind, radius, softness, glowRadius)
                .vec4(p0, p1, p2, p3).next();
    }

    public void appendProjectedSdfQuad(MeshBuilder mesh, double x, double y, double width, double height,
                                       int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft,
                                       UiRect sdfBounds, float param0, float param1, float param2, float param3,
                                       boolean expandCoverage, float softness) {
        if (width <= 0.0 || height <= 0.0) return;
        UiRect source = UiRect.of(x, y, width, height);
        UiRect raster = rasterBounds(source, x, y, width, height, expandCoverage, softness, 0.0);
        writeSdfQuad(mesh, x, y, width, height, source, raster,
                cTopLeft, cTopRight, cBottomRight, cBottomLeft,
                sdfBounds, param0, param1, param2, param3, 0f, 0f, 0f, 0f);
    }

    /** Selects a batch using the same raster support that is passed to the mesh writer. */
    void submitSdfQuad(UiDrawContext context, double x, double y, double width, double height,
                       int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft,
                       UiRect sdfBounds, float param0, float param1, float param2, float param3,
                       float p20, float p21, float p22, float p23,
                       boolean expandCoverage, float softness, double strokeOutset) {
        if (width <= 0.0 || height <= 0.0) return;
        UiRect source = UiRect.of(x, y, width, height);
        UiRect raster = rasterBounds(source, x, y, width, height, expandCoverage, softness, strokeOutset);
        // Expanded gradients also emit source-rect vertices; include both extents before float conversion.
        DrawBatch batch = context.batches().getOrCreateGeometry(UiBatchDescriptors.SHAPE,
                Math.min(x, raster.x()), Math.min(y, raster.y()),
                Math.max(x + width, (double) raster.x() + raster.width()),
                Math.max(y + height, (double) raster.y() + raster.height()));
        if (batch == null) return;
        batch.mesh.alpha = context.effectiveOpacity();
        writeSdfQuad(batch.mesh, x, y, width, height, source, raster,
                cTopLeft, cTopRight, cBottomRight, cBottomLeft,
                sdfBounds, param0, param1, param2, param3, p20, p21, p22, p23);
    }

    private static UiRect rasterBounds(UiRect source, double x, double y, double width, double height,
                                       boolean expandCoverage, float softness, double strokeOutset) {
        UiRect support = strokeOutset > 0.0
                ? UiRect.of(x - strokeOutset, y - strokeOutset,
                        width + 2.0 * strokeOutset, height + 2.0 * strokeOutset)
                : source;
        return expandCoverage ? UiProjectedRaster.padded(support, softness) : support;
    }

    /** Paint corners stay anchored to the source rect; stroke and AA expand only raster support. */
    private void writeSdfQuad(MeshBuilder mesh, double x, double y, double width, double height,
                              UiRect source, UiRect raster,
                              int cTopLeft, int cTopRight, int cBottomRight, int cBottomLeft,
                              UiRect sdfBounds, float param0, float param1, float param2, float param3,
                              float p20, float p21, float p22, float p23) {
        double left = raster.x(), top = raster.y();
        double right = (double) raster.x() + raster.width(), bottom = (double) raster.y() + raster.height();
        if (cTopLeft == cTopRight && cTopLeft == cBottomRight && cTopLeft == cBottomLeft
                || raster.equals(source)) {
            mesh.ensureQuadCapacity();
            int a = appendGeometryVertex(mesh, left, top, cTopLeft, sdfBounds, param0, param1, param2, param3, p20, p21, p22, p23);
            int b = appendGeometryVertex(mesh, left, bottom, cBottomLeft, sdfBounds, param0, param1, param2, param3, p20, p21, p22, p23);
            int c = appendGeometryVertex(mesh, right, bottom, cBottomRight, sdfBounds, param0, param1, param2, param3, p20, p21, p22, p23);
            int d = appendGeometryVertex(mesh, right, top, cTopRight, sdfBounds, param0, param1, param2, param3, p20, p21, p22, p23);
            mesh.quad(a, b, c, d);
            return;
        }
        mesh.ensureCapacity(16, 54);
        for (int row = 0; row < 4; row++) {
            double py = switch (row) { case 0 -> top; case 1 -> y; case 2 -> y + height; default -> bottom; };
            for (int col = 0; col < 4; col++) {
                double px = switch (col) { case 0 -> left; case 1 -> x; case 2 -> x + width; default -> right; };
                int color = row < 2 ? (col < 2 ? cTopLeft : cTopRight) : (col < 2 ? cBottomLeft : cBottomRight);
                projectedVertices[row * 4 + col] = appendGeometryVertex(mesh, px, py, color, sdfBounds,
                        param0, param1, param2, param3, p20, p21, p22, p23);
            }
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                int i = row * 4 + col;
                mesh.quad(projectedVertices[i], projectedVertices[i + 4], projectedVertices[i + 5], projectedVertices[i + 1]);
            }
        }
    }

}
