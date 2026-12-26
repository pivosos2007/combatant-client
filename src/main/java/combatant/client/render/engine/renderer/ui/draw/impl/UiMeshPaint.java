/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw.impl;

import combatant.client.render.engine.renderer.ui.DrawBatch;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.draw.UiFastShapeParams;
import combatant.client.render.engine.ui.geometry.UiAnalyticBoxCoverage;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiStrokeAlignment;
import combatant.client.render.engine.ui.material.UiGradient;
import combatant.client.render.engine.ui.material.UiGradientStops;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiPaintKind;
import combatant.client.render.engine.uniform.MeshBuilder;

import java.util.Arrays;

/** Render-thread scratch; emitted vertices own the paint data and never reference this object. */
public final class UiMeshPaint {
    static final double MESH_EDGE_FRINGE = 0.85;
    static final int PRIMITIVE_MODE = 4;
    static final int CORNERS = 0;
    static final int LINEAR = 1;
    public static final int CIRCULAR_BOX = (int) UiFastShapeParams.KIND_ROUNDED_CORNERS;
    public static final int CHAMFER_BOX = (int) UiFastShapeParams.KIND_CHAMFER;
    public static final int SQUIRCLE = (int) UiFastShapeParams.KIND_SQUIRCLE;
    private static final int FILL = 1, INNER_STROKE = 2, OUTER_STROKE = 4;
    private static final int COVERAGE_BITS = 4;
    private UiRect bounds;
    private UiPaint paint;
    private UiGradient.Parameters gradientDomain;

    public UiGradientStops gradientStops() {
        return paint == null || paint.gradient() == null ? null : paint.gradient().stops();
    }
    private float dx, dy, bias, inverseRange;
    private float c0rg, c0ba, c1rg, c1ba, c2rg, c2ba, c3rg, c3ba;

    public static void requireColorPaint(UiPaint paint) {
        if (paint == null || paint.kind() == null || paint.kind() == UiPaintKind.TEXTURE) {
            throw new IllegalArgumentException("Mesh paint requires a solid or gradient color paint");
        }
        if (paint.kind() == UiPaintKind.LINEAR_GRADIENT
                && (!Float.isFinite(paint.angleDeg()) || !Float.isFinite(paint.offsetPx()))) {
            throw new IllegalArgumentException("Nonfinite linear gradient angle or offset");
        }
    }

    public void set(UiRect bounds, UiPaint paint) {
        requireColorPaint(paint);
        if (bounds == null || !Float.isFinite(bounds.x()) || !Float.isFinite(bounds.y())
                || !Float.isFinite(bounds.width()) || !Float.isFinite(bounds.height())
                || bounds.width() < 0 || bounds.height() < 0) {
            throw new IllegalArgumentException("Invalid mesh paint reference bounds");
        }
        if (paint.gradient() != null) {
            gradientDomain = paint.gradient().domain().resolve(bounds);
            this.bounds = bounds;
            this.paint = paint;
            return;
        }
        gradientDomain = null;
        if (paint.kind() == UiPaintKind.LINEAR_GRADIENT) {
            double angle = Math.toRadians((double) paint.angleDeg() % 360.0);
            double x = Math.cos(angle), y = Math.sin(angle);
            double px = bounds.width() * x, py = bounds.height() * y;
            double min = Math.min(0.0, px) + Math.min(0.0, py);
            double range = Math.max(0.0001, Math.abs(px) + Math.abs(py));
            float normalizedBias = (float) (((double) paint.offsetPx() - min) / range);
            if (!Float.isFinite(normalizedBias)) {
                throw new IllegalArgumentException("Linear gradient offset exceeds mesh paint representation");
            }
            dx = (float) x;
            dy = (float) y;
            bias = normalizedBias;
            inverseRange = (float) (1.0 / range);
        }
        this.bounds = bounds;
        this.paint = paint;
        int c0 = paint.topLeft();
        int c1 = paint.kind() == UiPaintKind.SOLID ? c0 : paint.topRight();
        int c2 = paint.kind() == UiPaintKind.SOLID ? c0 : paint.bottomRight();
        int c3 = paint.kind() == UiPaintKind.SOLID ? c0 : paint.bottomLeft();
        c0rg = rg(c0); c0ba = ba(c0);
        c1rg = rg(c1); c1ba = ba(c1);
        c2rg = rg(c2); c2ba = ba(c2);
        c3rg = rg(c3); c3ba = ba(c3);
    }

    /** Writes the existing spatial analytic coverage payload, independent of paint and material. */
    public static int writeBoxCoverage(UiAnalyticBoxCoverage box, float[] out) {
        if (box == null || !box.providesAnalyticBoxCoverage() || out.length < 8)
            throw new IllegalArgumentException("Unsupported analytic box coverage");
        Arrays.fill(out, 0, 8, 0f);
        if (box.isSquircle()) {
            float exponent = box.squircleExponent();
            if (!Float.isFinite(exponent) || exponent <= 0f)
                throw new IllegalArgumentException("Invalid squircle exponent");
            out[0] = exponent;
            return SQUIRCLE;
        }
        boolean chamfer = box.supportsChamferCorners();
        for (int i = 0; i < 4; i++) {
            var corner = box.corner(i);
            out[i] = chamfer ? corner.cutX() : corner.radiusX();
            if (chamfer) out[i + 4] = corner.cutY();
            if (!Float.isFinite(out[i]) || out[i] < 0f || !Float.isFinite(out[i + 4]) || out[i + 4] < 0f)
                throw new IllegalArgumentException("Invalid analytic box corner");
        }
        return chamfer ? CHAMFER_BOX : CIRCULAR_BOX;
    }

    /** Full primitive modes retain four geometry vectors. Use their existing corner-color approximation
     * for inline paint; white carries opacity when a separate gradient table supplies the color.
     */
    public static void resolvePrimitiveColors(UiRect bounds, UiPaint paint, int[] colors) {
        requireColorPaint(paint);
        if (colors.length < 4) throw new IllegalArgumentException("Four primitive colors required");
        if (paint.gradient() != null) Arrays.fill(colors, 0, 4, -1);
        else if (paint.kind() == UiPaintKind.LINEAR_GRADIENT) {
            UiMeshGeometry.computeLinearGradientColors(bounds.width(), bounds.height(),
                    paint.topLeft(), paint.topRight(), paint.angleDeg(), paint.offsetPx(), colors);
        } else {
            colors[0] = paint.topLeft(); colors[1] = paint.topRight();
            colors[2] = paint.bottomRight(); colors[3] = paint.bottomLeft();
        }
    }

    /** The caller selects the existing PRIMITIVE vertex layout. Fringe zero denotes a filled mesh. */
    public int appendVertex(MeshBuilder mesh, double x, double y, double edgeDistance, double fringeWidth) {
        return appendCoverageVertex(mesh, x, y, 0, 0f, 0,
                (float) edgeDistance, (float) fringeWidth, 0f, 0f, 0f, 0f, 0f, 0f);
    }

    /** Geometry and paint use independent payloads; raster support is not the paint reference box. */
    public void appendAnalyticQuad(MeshBuilder mesh, UiRect raster, int kind, float softness,
                                   float strokeWidth, boolean fill, boolean innerStroke,
                                   float a0, float a1, float a2, float a3,
                                   float b0, float b1, float b2, float b3) {
        appendAnalyticQuad(mesh, raster, kind, softness, strokeWidth, fill,
                innerStroke ? UiStrokeAlignment.INSIDE : UiStrokeAlignment.CENTER,
                a0, a1, a2, a3, b0, b1, b2, b3);
    }

    public void appendAnalyticQuad(MeshBuilder mesh, UiRect raster, int kind, float softness,
                                   float strokeWidth, boolean fill, UiStrokeAlignment alignment,
                                   float a0, float a1, float a2, float a3,
                                   float b0, float b1, float b2, float b3) {
        java.util.Objects.requireNonNull(alignment, "alignment");
        if (kind != CIRCULAR_BOX && kind != CHAMFER_BOX && kind != SQUIRCLE) {
            throw new IllegalArgumentException("Unsupported spatial analytic coverage: " + kind);
        }
        if (!Float.isFinite(softness) || softness < 0f || !Float.isFinite(strokeWidth)
                || (!fill && strokeWidth <= 0f)) {
            throw new IllegalArgumentException("Invalid spatial analytic stroke/softness");
        }
        if (paint == null) throw new IllegalStateException("Mesh paint is not configured");
        if (raster == null || raster.width() <= 0f || raster.height() <= 0f
                || !Float.isFinite(raster.x()) || !Float.isFinite(raster.y())
                || !Float.isFinite(raster.width()) || !Float.isFinite(raster.height())
                || !Float.isFinite(a0) || !Float.isFinite(a1) || !Float.isFinite(a2) || !Float.isFinite(a3)
                || !Float.isFinite(b0) || !Float.isFinite(b1) || !Float.isFinite(b2) || !Float.isFinite(b3)) {
            throw new IllegalArgumentException("Invalid spatial analytic geometry/raster");
        }
        int quantizedSoftness = Math.min(1023, Math.round(softness * 16f));
        int coverage = (quantizedSoftness << COVERAGE_BITS) | kind;
        int flags = fill ? FILL : switch (alignment) {
            case CENTER -> 0;
            case INSIDE -> INNER_STROKE;
            case OUTSIDE -> OUTER_STROKE;
        };
        double x = raster.x(), y = raster.y();
        double right = x + raster.width(), bottom = y + raster.height();
        mesh.ensureQuadCapacity();
        int i0 = appendCoverageVertex(mesh, x, y, coverage, strokeWidth, flags, a0, a1, a2, a3, b0, b1, b2, b3);
        int i1 = appendCoverageVertex(mesh, x, bottom, coverage, strokeWidth, flags, a0, a1, a2, a3, b0, b1, b2, b3);
        int i2 = appendCoverageVertex(mesh, right, bottom, coverage, strokeWidth, flags, a0, a1, a2, a3, b0, b1, b2, b3);
        int i3 = appendCoverageVertex(mesh, right, y, coverage, strokeWidth, flags, a0, a1, a2, a3, b0, b1, b2, b3);
        mesh.quad(i0, i1, i2, i3);
    }

    private int appendCoverageVertex(MeshBuilder mesh, double x, double y, int coverage, float strokeWidth, int flags,
                                     float a0, float a1, float a2, float a3,
                                     float b0, float b1, float b2, float b3) {
        if (paint == null) throw new IllegalStateException("Mesh paint is not configured");
        mesh.vec2(x, y).local2(x, y).color(255, 255, 255, 255)
                .vec4(bounds.x(), bounds.y(), bounds.width(), bounds.height());
        if (gradientDomain != null) {
            return mesh.vec4(0f, 0f, 0f, 0f)
                    .vec4(gradientDomain.x(), gradientDomain.y(), gradientDomain.z(), gradientDomain.w())
                    .vec4(a0, a1, a2, a3).vec4(b0, b1, b2, b3)
                    .vec4(2 + gradientDomain.kind(), coverage, strokeWidth, PRIMITIVE_MODE * 16 + flags).next();
        }
        mesh.vec4(c0rg, c0ba, c1rg, c1ba);
        boolean linear = paint.kind() == UiPaintKind.LINEAR_GRADIENT;
        if (linear) mesh.vec4(dx, dy, bias, inverseRange);
        else mesh.vec4(c2rg, c2ba, c3rg, c3ba);
        return mesh.vec4(a0, a1, a2, a3).vec4(b0, b1, b2, b3)
                .vec4(linear ? LINEAR : CORNERS, coverage, strokeWidth, PRIMITIVE_MODE * 16 + flags).next();
    }

    /** Full analytic coverage ABI: four geometry vectors remain intact, gradient domain is batch-owned. */
    public static void submitPrimitiveQuad(UiDrawContext context, UiRect bounds, UiPaint paint,
                                           int[] colors, float[] geometry, int count, float smoothing,
                                           float strokeWidth, float packedFlags, double outset) {
        requireColorPaint(paint);
        double x = bounds.x(), y = bounds.y(), w = bounds.width(), h = bounds.height();
        if (w <= 0.0 || h <= 0.0) return;
        UiGradient gradient = paint.gradient();
        DrawBatch batch;
        resolvePrimitiveColors(bounds, paint, colors);
        if (gradient != null) {
            var domain = gradient.domain().resolve(bounds);
            batch = context.batches().getOrCreateGradient(gradient.stops(), domain);
        } else {
            batch = context.batches().getOrCreateGeometry(UiBatchDescriptors.PRIMITIVE,
                    x - outset, y - outset, x + w + outset, y + h + outset);
        }
        if (batch == null) return;
        appendPrimitiveQuad(batch.mesh, context.effectiveOpacity(), bounds, colors, geometry, count,
                smoothing, strokeWidth, packedFlags, outset);
    }

    public static void appendPrimitiveQuad(MeshBuilder mesh, double opacity, UiRect bounds,
                                           int[] colors, float[] geometry, int count, float smoothing,
                                           float strokeWidth, float packedFlags, double outset) {
        double x = bounds.x(), y = bounds.y(), w = bounds.width(), h = bounds.height();
        appendPrimitiveQuad(mesh, opacity, bounds, colors, geometry, count, smoothing, strokeWidth, packedFlags,
                x - outset, y - outset, x + w + outset, y + h + outset);
    }

    public static void appendPrimitiveQuad(MeshBuilder mesh, double opacity, UiRect bounds,
                                           int[] colors, float[] geometry, int count, float smoothing,
                                           float strokeWidth, float packedFlags,
                                           double left, double top, double right, double bottom) {
        mesh.alpha = opacity;
        mesh.ensureQuadCapacity();
        int a = appendPrimitiveVertex(mesh, left, top, colors[0], bounds, geometry,
                count, smoothing, strokeWidth, packedFlags);
        int b = appendPrimitiveVertex(mesh, left, bottom, colors[3], bounds, geometry,
                count, smoothing, strokeWidth, packedFlags);
        int c = appendPrimitiveVertex(mesh, right, bottom, colors[2], bounds, geometry,
                count, smoothing, strokeWidth, packedFlags);
        int d = appendPrimitiveVertex(mesh, right, top, colors[1], bounds, geometry,
                count, smoothing, strokeWidth, packedFlags);
        mesh.quad(a, b, c, d);
    }

    static int appendPrimitiveVertex(MeshBuilder mesh, double x, double y, int argb, UiRect bounds,
                                     float[] payload, int count, float smoothing, float strokeWidth, float packedFlags) {
        return mesh.vec2(x, y).local2(x, y).colorArgb(argb)
                .vec4(bounds.x(), bounds.y(), bounds.width(), bounds.height())
                .vec4(payload[0], payload[1], payload[2], payload[3])
                .vec4(payload[4], payload[5], payload[6], payload[7])
                .vec4(payload[8], payload[9], payload[10], payload[11])
                .vec4(payload[12], payload[13], payload[14], payload[15])
                .vec4(count, smoothing, strokeWidth, packedFlags).next();
    }

    // Every pair is an exactly representable numeric float (0..65535), not bit-cast NaN data.
    private static float rg(int argb) { return (argb >>> 8) & 0xffff; }
    private static float ba(int argb) { return ((argb & 255) << 8) | (argb >>> 24); }
}
