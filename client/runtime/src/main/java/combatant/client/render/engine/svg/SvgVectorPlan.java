/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.svg;

import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.renderer.ui.OrderedUiBatcher;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.draw.impl.UiMeshPaint;
import combatant.client.render.engine.renderer.ui.draw.impl.UiPolygonMeshPayload;
import combatant.client.render.engine.ui.geometry.UiFillRule;
import combatant.client.render.engine.ui.geometry.UiPointSequence;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.impl.UiMultiContour;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.helpers.ClipFunction;

import java.awt.Shape;
import java.awt.geom.PathIterator;
import java.util.ArrayList;
import java.util.List;

/**
 * Bounded, origin-relative vector preparation for admitted SVG color and gradient layers. The shared UI
 * tessellator and fragment coverage evaluate the fills; this plan owns no GPU resource.
 * It is render-thread confined, and reusable at different positions with the same size.
 * A rejected topology or unsafe AA fringe rejects the entire document before any draw.
 */
final class SvgVectorPlan {
    static final int MAX_LAYERS = 16;
    private static final int MAX_POINTS_PER_LAYER = 128;
    static final int MAX_POINTS_TOTAL = 256;
    // The shared mesh fringe is 0.85 logical px, with a maximum offset miter of four.
    private static final double CLIP_PADDING = 4.0;

    /** Mesh coverage and independent origin-relative paint reference. */
    record Layer(UiPolygonMeshPayload mesh, UiPaint paint, UiRect reference, int points) {}

    private final List<Layer> layers;
    private final boolean needsClip;
    private final boolean tablePaint;
    private final UiMeshPaint paint = new UiMeshPaint();

    private SvgVectorPlan(List<Layer> layers, boolean needsClip) {
        this.layers = List.copyOf(layers);
        this.needsClip = needsClip;
        this.tablePaint = layers.stream().anyMatch(layer -> layer.paint().gradient() != null);
    }

    int layerCount() { return layers.size(); }
    Layer layer(int index) { return layers.get(index); }
    int pointCount() {
        int points = 0;
        for (Layer layer : layers) points += layer.points();
        return points;
    }
    boolean needsClip() { return needsClip; }
    boolean tablePaint() { return tablePaint; }

    /**
     * Flattens the already transformed geometry at a logical-pixel tolerance, preserving
     * contour orientation and implicit fill closure. Rejects excessively complex or
     * degenerate outlines rather than silently dropping a contour or its antialiasing.
     *
     * @return prepared layer, or null when the shared mesh path cannot preserve coverage
     */
    static Layer prepare(Shape shape, int argb, double flatness) {
        return prepare(shape, UiPaint.solid(argb), null, flatness);
    }

    /**
     * Prepares one shape with the shared immutable paint. The optional paint reference is
     * independent of mesh coverage and is translated together with the vertex positions.
     * Rejects unsupported/invalid paint before the plan emits any layers.
     */
    static Layer prepare(Shape shape, UiPaint sourcePaint, UiRect reference, double flatness) {
        if (!(flatness > 0) || !Double.isFinite(flatness)) return null;
        var iterator = shape.getPathIterator(null, flatness);
        UiFillRule rule = iterator.getWindingRule() == PathIterator.WIND_EVEN_ODD
                ? UiFillRule.EVEN_ODD : UiFillRule.NON_ZERO;
        var contours = new ArrayList<UiPointSequence>();
        double[] points = new double[(MAX_POINTS_PER_LAYER + 1) * 2];
        double[] xy = new double[6];
        int count = 0, total = 0;
        boolean started = false;
        while (!iterator.isDone()) {
            int segment = iterator.currentSegment(xy);
            if (segment == PathIterator.SEG_MOVETO || segment == PathIterator.SEG_CLOSE) {
                if (started && count != 0) {
                    var contour = contour(points, count);
                    if (contour == null) return null;
                    contours.add(contour);
                    total += contour.size();
                }
                count = 0;
                started = segment == PathIterator.SEG_MOVETO;
            }
            if (segment == PathIterator.SEG_MOVETO || segment == PathIterator.SEG_LINETO) {
                if (!started || !Float.isFinite((float) xy[0]) || !Float.isFinite((float) xy[1])) return null;
                if (count == 0 || xy[0] != points[(count - 1) * 2] || xy[1] != points[(count - 1) * 2 + 1]) {
                    if (total + count >= MAX_POINTS_PER_LAYER + 1) return null;
                    points[count * 2] = xy[0];
                    points[count * 2 + 1] = xy[1];
                    count++;
                }
            } else if (segment != PathIterator.SEG_CLOSE) return null;
            iterator.next();
        }
        if (started && count != 0) {
            var contour = contour(points, count);
            if (contour == null) return null;
            contours.add(contour);
            total += contour.size();
        }
        if (contours.isEmpty() || total > MAX_POINTS_PER_LAYER) return null;
        try {
            var mesh = new UiPolygonMeshPayload();
            mesh.prepare(new UiMultiContour(contours, rule));
            if (!mesh.hasBoundaryFringe()) return null;
            UiRect paintBounds = reference == null ? mesh.bounds() : reference;
            UiMeshPaint.requireColorPaint(sourcePaint);
            if (sourcePaint.gradient() != null) sourcePaint.gradient().domain().resolve(paintBounds);
            return new Layer(mesh, sourcePaint, paintBounds, total);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static UiPointSequence contour(double[] points, int count) {
        if (count > 1 && points[0] == points[(count - 1) * 2]
                && points[1] == points[(count - 1) * 2 + 1]) count--;
        return count >= 3 ? new UiPointSequence(points, count) : null;
    }

    /** Check the budget before preparing another layer, including rejected layers. */
    static boolean withinBudget(List<Layer> layers) {
        if (layers.size() > MAX_LAYERS) return false;
        int points = 0;
        for (Layer layer : layers) {
            if (layer == null || (points += layer.points()) > MAX_POINTS_TOTAL) return false;
        }
        return true;
    }

    /** Accept only complete plans within the CPU geometry budget. */
    static SvgVectorPlan finish(List<Layer> layers, double width, double height) {
        if (!withinBudget(layers)) return null;
        boolean clip = false;
        for (Layer layer : layers) {
            UiRect b = layer.mesh().bounds();
            clip |= b.x() < CLIP_PADDING || b.y() < CLIP_PADDING
                    || (double) b.x() + b.width() > width - CLIP_PADDING
                    || (double) b.y() + b.height() > height - CLIP_PADDING;
        }
        return new SvgVectorPlan(layers, clip);
    }

    /**
     * Emits layers in SVG painter order, through ordinary paint batches. A viewport clip is
     * needed only when coverage or the AA fringe can extend outside the requested rectangle.
     *
     * @return false if the viewport clip cannot be installed; no layer has been emitted
     */
    boolean draw(UiDrawContext context, double x, double y, double width, double height) {
        if (layers.isEmpty()) return true;
        if (tablePaint && RenderState.rendering3D) return false;
        if (needsClip && !ClipFunction.pushRect(x, y, width, height)) return false;
        boolean auto = false;
        try {
            auto = context.beginAutoBatch();
            for (Layer layer : layers) {
                UiRect b = layer.reference();
                paint.set(UiRect.of(b.x() + x, b.y() + y, b.width(), b.height()), layer.paint());
                var stops = paint.gradientStops();
                var batch = stops == null
                        ? context.batches().getOrCreate(UiBatchDescriptors.PRIMITIVE, null, null)
                        : context.batches().getOrCreateGradient(stops);
                if (batch == null) continue;
                context.record(UiCommandKind.PATH);
                layer.mesh().appendTranslated(batch.mesh, paint, context.effectiveOpacity(), x, y);
            }
            return true;
        } finally {
            try {
                context.endAutoBatch(auto);
            } finally {
                if (needsClip) ClipFunction.pop();
            }
        }
    }

    /** Emits layers into the caller-managed auto batch and viewport clip. */
    boolean appendLayers(UiDrawContext context, double opacity, double x, double y) {
        for (Layer layer : layers) {
            UiRect b = layer.reference();
            paint.set(UiRect.of(b.x() + x, b.y() + y, b.width(), b.height()), layer.paint());
            var stops = paint.gradientStops();
            var batch = stops == null
                    ? context.batches().getOrCreate(UiBatchDescriptors.PRIMITIVE, null, null)
                    : context.batches().getOrCreateGradient(stops);
            if (batch == null) continue;
            context.record(UiCommandKind.PATH);
            layer.mesh().appendTranslated(batch.mesh, paint, opacity, x, y);
        }
        return true;
    }

    /**
     * Records into the detached isolated source batcher. Group/document opacity is applied by
     * the enclosing composite spec, so every layer keeps unit vertex opacity and only its own
     * fill, stroke and stop alpha. Local viewport clipping is restored even on failure.
     */
    boolean drawDetached(OrderedUiBatcher batcher, double x, double y, double width, double height) {
        if (batcher == null) return false;
        if (layers.isEmpty()) return true;
        if (tablePaint && RenderState.rendering3D) return false;
        if (needsClip && !ClipFunction.pushDetachedRect(x, y, width, height)) return false;
        try {
            for (Layer layer : layers) {
                UiRect b = layer.reference();
                paint.set(UiRect.of(b.x() + x, b.y() + y, b.width(), b.height()), layer.paint());
                var stops = paint.gradientStops();
                var batch = stops == null
                        ? batcher.getOrCreate(UiBatchDescriptors.PRIMITIVE, null, null)
                        : batcher.getOrCreateGradient(stops);
                if (batch == null) return false;
                layer.mesh().appendTranslated(batch.mesh, paint, 1.0, x, y);
            }
            return true;
        } finally {
            if (needsClip) ClipFunction.popDetached();
        }
    }
}
