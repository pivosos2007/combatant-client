/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.helpers;

import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.renderer.ui.UiBlurResources;
import combatant.client.render.engine.renderer.ui.UiRenderDispatcher;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiClipStack;
import combatant.client.render.engine.renderer.ui.context.UiFlushReason;
import combatant.client.render.engine.renderer.ui.draw.impl.UiProjectedRaster;
import combatant.client.render.engine.ui.geometry.UiPolygonMeshCoverage;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.UiShapeProjection;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.geometry.impl.UiEllipse;
import combatant.client.render.engine.ui.geometry.impl.UiPolyline;
import combatant.client.util.logging.DebugLog;

/** Renderer-owned shape clipping stack, independent from {@link ScissorFunction}. */
public enum ClipFunction {
    ;
    private static final UiClipStack STACK = new UiClipStack();
    private static boolean warnedShapeUnsupported;

    /** Shape-aware rectangular clip. This no longer aliases {@link ScissorFunction}. */
    public static boolean pushRect(double x, double y, double width, double height) {
        return push(UiShape.rect(x, y, width, height));
    }

    public static boolean pushRoundedRect(double x, double y, double width, double height, double radius) {
        return push(UiShape.roundedRect(x, y, width, height, radius));
    }

    public static boolean pushRoundedRect(double x, double y, double width, double height,
                                          double topLeft, double topRight, double bottomRight, double bottomLeft) {
        return push(UiShape.roundedRect(x, y, width, height, topLeft, topRight, bottomRight, bottomLeft));
    }

    /** Require the actual closed boundary; never substitute a bounding rectangle. */
    public static boolean pushAnalyticRequired(UiShape shape) {
        return push(shape, false);
    }

    public static boolean pushRoundedRectAnalyticRequired(double x, double y, double width, double height,
                                                          double radius) {
        return pushAnalyticRequired(UiShape.roundedRect(x, y, width, height, radius));
    }

    public static boolean pushRoundedRectAnalyticRequired(double x, double y, double width, double height,
                                                          double topLeft, double topRight,
                                                          double bottomRight, double bottomLeft) {
        return pushAnalyticRequired(UiShape.roundedRect(
                x, y, width, height, topLeft, topRight, bottomRight, bottomLeft));
    }

    public static boolean pushChamferedRect(double x, double y, double width, double height, double chamfer) {
        return push(UiShape.chamferedRect(x, y, width, height, chamfer, chamfer, chamfer, chamfer));
    }

    public static boolean pushCircle(double cx, double cy, double radius) {
        return push(UiShape.circle(cx, cy, radius));
    }

    public static boolean push(UiShape shape) {
        return push(shape, true);
    }

    /** Local clip for a detached isolated source recording; does not flush or touch the root queue. */
    public static boolean pushDetachedRect(double x, double y, double width, double height) {
        return pushDetached(UiShape.rect(x, y, width, height));
    }

    private static boolean pushDetached(UiShape shape) {
        UiClipSnapshot snapshot = STACK.push(projectedShape(shape, true), true, () -> {});
        if (snapshot != null) return true;
        warnUnsupported(shape);
        return false;
    }

    /** Pops one detached-recording local clip without flushing the root queue. */
    public static void popDetached() {
        if (STACK.canPop()) STACK.pop();
    }

    private static boolean push(UiShape shape, boolean allowBoundsFallback) {
        UiClipSnapshot snapshot = STACK.push(projectedShape(shape, allowBoundsFallback), allowBoundsFallback, () -> {
            UiRenderDispatcher.flushBatch(UiFlushReason.SCISSOR);
            if (!combatant.client.render.engine.core.CombatantRenderSystem.ui().isRecordingIsolated()) {
                UiBlurResources.prepareBeforeShapeClipIfRequested();
            }
        });
        if (snapshot != null) return true;
        warnUnsupported(shape);
        return false;
    }

    static UiShape projectedShape(UiShape shape, boolean allowBoundsFallback) {
        var warp = RenderWarpStack.current();
        if (!warp.active() || shape == null) return shape;
        UiRect b = shape.bounds();
        if (b == null || !(b.width() > 0) || !(b.height() > 0)) return null;

        double[] point = new double[2];
        warp.map(b.x(), b.y(), point);
        double dx = point[0] - b.x(), dy = point[1] - b.y();
        for (int corner = 1; corner < 4; corner++) {
            double x = (double) b.x() + ((corner & 1) == 0 ? 0 : b.width());
            double y = (double) b.y() + ((corner & 2) == 0 ? 0 : b.height());
            warp.map(x, y, point);
            if (Math.abs(point[0] - x - dx) > 1e-4 || Math.abs(point[1] - y - dy) > 1e-4) {
                return allowBoundsFallback ? projectedBounds(b) : null;
            }
        }
        // Match the clip stack's closed representations before translating the boundary.
        if (shape instanceof UiEllipse) {
            shape = UiBoxShape.squircle(b.x(), b.y(), b.width(), b.height(), 2.0);
        } else if (shape instanceof UiPolygonMeshCoverage polygon && !(shape instanceof UiPolyline)
                && UiPolygonMeshCoverage.supports(polygon)) {
            shape = new UiPolyline(polygon.coordinates(), true);
        }
        try {
            return UiShapeProjection.closed(shape, (float) dx, (float) dy, 1.0f);
        } catch (IllegalArgumentException unsupported) {
            return allowBoundsFallback ? projectedBounds(b) : null;
        }
    }

    private static UiShape projectedBounds(UiRect bounds) {
        UiRect projected = UiProjectedRaster.projected(bounds);
        return UiShape.rect(projected.x(), projected.y(), projected.width(), projected.height());
    }

    private static void warnUnsupported(UiShape shape) {
        if (warnedShapeUnsupported) return;
        warnedShapeUnsupported = true;
        DebugLog.warn("ClipFunction: unsupported clip geometry. kind=%s bounds=%s depth=%d",
                shape != null ? shape.getClass().getSimpleName() : null,
                shape != null ? shape.bounds() : null, STACK.depth());
    }

    public static Scope scope(UiShape shape) {
        boolean pushed = push(shape);
        return new Scope(pushed);
    }

    public static Scope rectScope(double x, double y, double width, double height) {
        boolean pushed = pushRect(x, y, width, height);
        return new Scope(pushed);
    }

    public static void pop() {
        if (!STACK.canPop()) return;
        // Flush while the closing scope is still current so deferred submit metadata captures it.
        UiRenderDispatcher.flushBatch(UiFlushReason.SCISSOR);
        STACK.pop();
    }

    /** Restores the extraction clip for synchronous deferred UI recording and submission. */
    public static void withCapturedSnapshot(UiClipSnapshot snapshot, Runnable action) {
        STACK.withCaptured(snapshot, action);
    }

    public static void resetForNewFrame() {
        STACK.clear();
    }

    public static int depth() {
        return STACK.depth();
    }

    public static boolean isShapeClipActive() {
        return currentSnapshot().active();
    }

    public static UiClipSnapshot currentSnapshot() {
        return STACK.current();
    }

    public static final class Scope implements AutoCloseable {
        private boolean active;

        private Scope(boolean active) {
            this.active = active;
        }

        public boolean active() {
            return active;
        }

        @Override
        public void close() {
            if (!active) return;
            active = false;
            ClipFunction.pop();
        }
    }
}
