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
import combatant.client.render.engine.renderer.ui.draw.impl.UiAnalyticFieldPayload;
import combatant.client.render.engine.renderer.ui.draw.impl.UiMeshPaint;
import combatant.client.render.engine.renderer.ui.draw.impl.UiPolygonMeshPayload;
import combatant.client.render.engine.renderer.ui.draw.impl.UiPathCoveragePayload;
import combatant.client.render.engine.renderer.ui.draw.impl.UiProjectedRaster;
import combatant.client.render.engine.ui.geometry.UiConvexCoverage;
import combatant.client.render.engine.ui.geometry.UiAnalyticBoxCoverage;
import combatant.client.render.engine.ui.geometry.UiAnalyticFieldCoverage;
import combatant.client.render.engine.ui.geometry.UiPolygonMeshCoverage;
import combatant.client.render.engine.ui.geometry.UiMultiContourCoverage;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.UiPathStrokeCoverage;
import combatant.client.render.engine.ui.geometry.UiPathFillCoverage;
import combatant.client.render.engine.ui.geometry.impl.UiAnalyticOutline;
import combatant.client.render.engine.ui.material.UiGradient;
import combatant.client.render.engine.ui.material.UiGradientStops;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiPaintKind;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import combatant.client.util.logging.DebugLog;

/** Shared logical coverage lowering. Geometry scratch is consumed before another draw may reuse it;
 * the batch owns its vertices, immutable gradient stops and optional material binding.
 */
public final class UiCoverageEncoder {
    private final UiDrawContext context;
    private final int[] gradientTmp = new int[4];
    private final float[] primitivePointsTmp = new float[16];

    public UiCoverageEncoder(UiDrawContext context) { this.context = context; }
    private double drawOpacity() { return context.effectiveOpacity(); }

    public static String rejection(UiShape geometry, UiPaint paint) {
        if (paint == null || paint.kind() == null || paint.kind() == UiPaintKind.TEXTURE)
            return "Coverage requires color paint";
        if (paint.kind() == UiPaintKind.LINEAR_GRADIENT
                && (!Float.isFinite(paint.angleDeg()) || !Float.isFinite(paint.offsetPx())))
            return "Coverage requires finite linear paint parameters";
        if (geometry == null) return "Missing geometry";
        if (geometry instanceof UiPathStrokeCoverage path && !UiPathStrokeCoverage.supports(path))
            return "Invalid path stroke coverage";
        if (!(geometry instanceof UiAnalyticOutline) && !(geometry instanceof UiAnalyticFieldCoverage) && !(geometry instanceof UiPathStrokeCoverage)
                && !(geometry instanceof UiPathFillCoverage pathFill && UiPathFillCoverage.supports(pathFill))
                && !(geometry instanceof UiMultiContourCoverage)
                && analyticBox(geometry) == null && !UiPolygonLowering.supportsAnalytic(geometry)
                && !(geometry instanceof UiPolygonMeshCoverage polygon && UiPolygonMeshCoverage.supports(polygon)))
            return "Coverage requires analytic coverage, closed contours or a stroked path";
        UiRect b = geometry.bounds();
        if (b == null || !Float.isFinite(b.x()) || !Float.isFinite(b.y()) || !Float.isFinite(b.width()) || !Float.isFinite(b.height())
                || b.width() <= 0f || b.height() <= 0f)
            return "Coverage requires finite positive bounds";
        return null;
    }

    private UiMeshPaint coveragePaint;
    private UiAnalyticFieldPayload field;
    private UiPolygonMeshPayload polygon;

    private static UiAnalyticBoxCoverage analyticBox(UiShape geometry) {
        return geometry instanceof UiAnalyticBoxCoverage box && box.providesAnalyticBoxCoverage() ? box : null;
    }

    /** Plain paint and registered shader content share geometry preparation and emission. */
    public void paint(UiShape geometry, UiPaint paint) {
        String reason = rejection(geometry, paint);
        if (reason != null) throw new IllegalArgumentException(reason);
        draw(geometry, paint, null);
    }

    void material(UiShape geometry, UiPaint paint, UiShaderMaterialSpec material) {
        java.util.Objects.requireNonNull(material, "shader material");
        draw(geometry, paint, material);
    }

    private void draw(UiShape geometry, UiPaint paint, UiShaderMaterialSpec material) {
        if (geometry instanceof UiAnalyticOutline outline) {
            outline(outline, paint, material);
            return;
        }
        if (geometry instanceof UiPathStrokeCoverage path) {
            stroke(path, paint, material);
            return;
        }
        if (geometry instanceof UiPathFillCoverage pathFill && UiPathFillCoverage.supports(pathFill)) {
            if (polygon == null) polygon = new UiPolygonMeshPayload();
            context.pathMesh().pathCoverage().prepareFill(pathFill, polygon);
            appendPolygon(paint, material);
            return;
        }
        if (geometry instanceof UiMultiContourCoverage contours) {
            if (polygon == null) polygon = new UiPolygonMeshPayload();
            polygon.prepare(contours);
            appendPolygon(paint, material);
            return;
        }
        if (geometry instanceof UiAnalyticFieldCoverage field) {
            field(field, paint, material);
            return;
        }
        UiAnalyticBoxCoverage box = analyticBox(geometry);
        if (box == null && !UiPolygonLowering.supportsAnalytic(geometry)) {
            polygon((UiPolygonMeshCoverage) geometry, paint, material);
            return;
        }
        UiConvexCoverage coverage = box == null ? (UiConvexCoverage) geometry : null;
        UiRect b = geometry.bounds();
        var gradient = paint.gradient();
        boolean spatial = box != null || coverage.hasRoundedCorners();
        var domain = gradient != null && !spatial ? gradient.domain().resolve(b) : null;
        int kind = 0;
        int count = 0;
        float radius = 0f;
        // Prepare the same geometry and paint payloads as ordinary draws before recording.
        if (spatial) {
            if (coveragePaint == null) coveragePaint = new UiMeshPaint();
            coveragePaint.set(b, paint);
            if (box != null) kind = UiMeshPaint.writeBoxCoverage(box, primitivePointsTmp);
            else {
                kind = UiMeshPaint.CIRCULAR_BOX;
                java.util.Arrays.fill(primitivePointsTmp, 0, 8, 0f);
                for (int i = 0; i < 4; i++) {
                    float r = coverage.cornerRadius(i);
                    if (!Float.isFinite(r) || r < 0f) throw new IllegalArgumentException("Invalid coverage corner");
                    primitivePointsTmp[i] = r;
                }
            }
        } else {
            count = coverage.pointCount();
            radius = Math.min(coverage.rounding(), Math.min(b.width(), b.height()) * .45f);
            if (!Float.isFinite(radius) || radius < 0f) throw new IllegalArgumentException("Invalid coverage rounding");
            UiPolygonLowering.writeVertices(coverage, primitivePointsTmp);
            for (int i = 0; i < count * 2; i++)
                if (!Float.isFinite(primitivePointsTmp[i])) throw new IllegalArgumentException("Invalid coverage vertex");
            UiMeshPaint.resolvePrimitiveColors(b, paint, gradientTmp);
        }
        UiRect raster = UiProjectedRaster.padded(b, 0f);
        requireRaster(raster);
        double right = (double) raster.x() + raster.width(), bottom = (double) raster.y() + raster.height();
        boolean auto = context.beginAutoBatch();
        try {
            DrawBatch batch = acquire(material, gradient == null ? null : gradient.stops(), domain, raster);
            if (batch == null) return;
            context.record(UiCommandKind.SHAPE);
            if (spatial) {
                batch.mesh.alpha = drawOpacity();
                coveragePaint.appendAnalyticQuad(batch.mesh, raster, kind, 0f, 0f, true, false,
                        primitivePointsTmp[0], primitivePointsTmp[1], primitivePointsTmp[2], primitivePointsTmp[3],
                        primitivePointsTmp[4], primitivePointsTmp[5], primitivePointsTmp[6], primitivePointsTmp[7]);
            } else {
                UiMeshPaint.appendPrimitiveQuad(batch.mesh, drawOpacity(), b, gradientTmp, primitivePointsTmp,
                        count, radius, 0f, 1f, raster.x(), raster.y(), right, bottom);
            }
        } finally {
            context.endAutoBatch(auto);
        }
    }

    private void stroke(UiPathStrokeCoverage geometry, UiPaint paint, UiShaderMaterialSpec material) {
        UiPathCoveragePayload path = context.pathMesh().pathCoverage();
        if (coveragePaint == null) coveragePaint = new UiMeshPaint();
        UiRect reference = path.prepare(geometry);
        if (!path.hasStrokeCoverage()) return;
        coveragePaint.set(reference, paint);
        boolean auto = context.beginAutoBatch();
        try {
            DrawBatch batch = acquire(material, coveragePaint.gradientStops(), null, null);
            if (batch == null) return;
            context.record(UiCommandKind.PATH);
            path.append(batch.mesh, coveragePaint, drawOpacity());
        } finally {
            context.endAutoBatch(auto);
        }
    }

    private void polygon(UiPolygonMeshCoverage geometry, UiPaint paint, UiShaderMaterialSpec material) {
        if (polygon == null) polygon = new UiPolygonMeshPayload();
        polygon.prepare(geometry);
        appendPolygon(paint, material);
    }

    private void appendPolygon(UiPaint paint, UiShaderMaterialSpec material) {
        if (coveragePaint == null) coveragePaint = new UiMeshPaint();
        coveragePaint.set(polygon.bounds(), paint);
        String fringeRejection = polygon.boundaryFringeRejection();
        if (fringeRejection != null) DebugLog.warnOnce("ui.coverage.polygon.boundary-fringe." + fringeRejection,
                "[UI] Polygon coverage uses core mesh without AA fringe: {}", fringeRejection);
        boolean auto = context.beginAutoBatch();
        try {
            // Spatial mode 4 keeps the gradient domain per vertex; no batch-owned domain.
            DrawBatch batch = acquire(material, coveragePaint.gradientStops(), null, null);
            if (batch == null) return;
            context.record(UiCommandKind.PATH);
            polygon.append(batch.mesh, coveragePaint, drawOpacity());
        } finally {
            context.endAutoBatch(auto);
        }
    }

    private void field(UiAnalyticFieldCoverage geometry, UiPaint paint, UiShaderMaterialSpec material) {
        if (field == null) field = new UiAnalyticFieldPayload();
        field.prepare(geometry);
        UiRect bounds = geometry.bounds();
        UiMeshPaint.resolvePrimitiveColors(bounds, paint, gradientTmp);
        var gradient = paint.gradient();
        var domain = gradient != null ? gradient.domain().resolve(bounds) : null;
        boolean auto = context.beginAutoBatch();
        try {
            DrawBatch batch = acquire(material, gradient == null ? null : gradient.stops(), domain, null);
            if (batch == null) return;
            context.record(UiCommandKind.SHAPE);
            field.append(batch.mesh, drawOpacity(), gradientTmp, 0f, true);
        } finally {
            context.endAutoBatch(auto);
        }
    }

    private void outline(UiAnalyticOutline outline, UiPaint paint, UiShaderMaterialSpec material) {
        UiRect reference = outline.source().bounds();
        if (coveragePaint == null) coveragePaint = new UiMeshPaint();
        coveragePaint.set(reference, paint);
        int kind = UiMeshPaint.writeBoxCoverage(outline.source(), primitivePointsTmp);
        UiRect raster = UiProjectedRaster.padded(outline.bounds(), 0f);
        requireRaster(raster);
        boolean auto = context.beginAutoBatch();
        try {
            DrawBatch batch = acquire(material, coveragePaint.gradientStops(), null, raster);
            if (batch == null) return;
            context.record(UiCommandKind.SHAPE);
            batch.mesh.alpha = drawOpacity();
            coveragePaint.appendAnalyticQuad(batch.mesh, raster, kind, 0f, outline.thickness(),
                    false, outline.alignment(), primitivePointsTmp[0], primitivePointsTmp[1],
                    primitivePointsTmp[2], primitivePointsTmp[3], primitivePointsTmp[4], primitivePointsTmp[5],
                    primitivePointsTmp[6], primitivePointsTmp[7]);
        } finally {
            context.endAutoBatch(auto);
        }
    }

    private static void requireRaster(UiRect raster) {
        if (!Float.isFinite(raster.x()) || !Float.isFinite(raster.y())
                || !Float.isFinite(raster.width()) || !Float.isFinite(raster.height())
                || !Float.isFinite(raster.x() + raster.width()) || !Float.isFinite(raster.y() + raster.height())
                || !(raster.x() + raster.width() > raster.x())
                || !(raster.y() + raster.height() > raster.y()))
            throw new IllegalArgumentException("Invalid coverage raster support");
    }

    /** No material table for ordinary paint. Keep unknown mesh bounds ordered rather than
     * offering reference-only bounds to disjoint-geometry reordering.
     */
    private DrawBatch acquire(UiShaderMaterialSpec material, UiGradientStops stops,
                              UiGradient.Parameters domain, UiRect raster) {
        if (material != null) return context.batches().getOrCreateShaderMaterial(material, stops, domain);
        if (stops != null) return context.batches().getOrCreateGradient(stops, domain);
        if (raster == null) return context.batches().getOrCreate(UiBatchDescriptors.PRIMITIVE, null, null);
        return context.batches().getOrCreateGeometry(UiBatchDescriptors.PRIMITIVE, raster.x(), raster.y(),
                (double) raster.x() + raster.width(), (double) raster.y() + raster.height());
    }
}
