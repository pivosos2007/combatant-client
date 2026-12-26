/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.ui.geometry.UiCornerKind;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import org.jetbrains.annotations.Nullable;

/**
 * Single clip selection shared by direct and capture-aware UI lowering.
 * {@code NONE} means no shape clip, {@code EMPTY} means no pixel can be covered,
 * {@code SCISSOR} is a pixel-aligned rectangle represented without analytic state and
 * {@code EXACT_ANALYTIC} keeps the analytic table or rectangle-uniform path.
 */
public final class UiClipDecision {
    public enum Mode { NONE, EMPTY, SCISSOR, EXACT_ANALYTIC }

    public record Decision(Mode mode, @Nullable GlobalScissorState.Snapshot scissor,
                           UiClipSnapshot clip) {
        public Decision {
            if (mode == null) throw new IllegalArgumentException("Clip decision mode");
            clip = clip != null ? clip : UiClipSnapshot.NONE;
        }

        public boolean empty() { return mode == Mode.EMPTY; }
        public boolean none() { return mode == Mode.NONE; }
        public boolean scissorOnly() { return mode == Mode.SCISSOR; }
        public boolean exactAnalytic() { return mode == Mode.EXACT_ANALYTIC; }

        /** Per-command hardware bounds only for a newly selected exact scissor. */
        public @Nullable GlobalScissorState.Snapshot commandScissor() {
            return mode == Mode.SCISSOR ? scissor : null;
        }
    }

    private static final Decision EMPTY = new Decision(Mode.EMPTY, null, UiClipSnapshot.NONE);
    private static final Decision NONE = new Decision(Mode.NONE, null, UiClipSnapshot.NONE);
    private static final double ALIGN_EPSILON = 1.0e-4;

    private UiClipDecision() {}

    public static Decision choose(UiClipSnapshot clip, UiScissorSnapshot recordedScissor,
                                  @Nullable GlobalScissorState.Snapshot appliedScissor,
                                  @Nullable ViewportContext viewport) {
        UiClipSnapshot normalized = clip != null ? clip : UiClipSnapshot.NONE;
        boolean scissorMatches = UiPassCompiler.matchesScissor(recordedScissor, appliedScissor);
        if (appliedScissor != null && (appliedScissor.width() <= 0 || appliedScissor.height() <= 0)) {
            return EMPTY;
        }
        if (!normalized.active()) {
            return appliedScissor == null ? NONE
                    : new Decision(Mode.NONE, appliedScissor, UiClipSnapshot.NONE);
        }
        UiRect bounds = normalized.logicalBounds();
        if (!finitePositiveRect(bounds) || !finiteBounds(bounds)) return EMPTY;

        UiRect singleRect = singleExactRect(normalized);
        if (singleRect != null && scissorMatches && viewport != null && validViewport(viewport)) {
            AxisMapping mapping = map(bounds, viewport);
            if (mapping != null && mapping.pixelAligned()) {
                GlobalScissorState.Snapshot exact = mapping.exactScissor(appliedScissor);
                if (exact.width() <= 0 || exact.height() <= 0) return EMPTY;
                return new Decision(Mode.SCISSOR, exact, UiClipSnapshot.NONE);
            }
        }
        if (viewport != null && validViewport(viewport) && conservativeEmpty(bounds, appliedScissor, viewport)) {
            return EMPTY;
        }
        return new Decision(Mode.EXACT_ANALYTIC, appliedScissor, normalized);
    }

    public static Decision chooseCurrent(UiClipSnapshot clip, UiScissorSnapshot recordedScissor,
                                         @Nullable ViewportContext viewport) {
        return choose(clip, recordedScissor, GlobalScissorState.snapshot(), viewport);
    }

    /**
     * Recording-time conservative cull. Uses the recorded scissor as the parent because deferred
     * replay applies that rectangle later; invalid geometry is never treated as empty here.
     */
    public static boolean emptyIntersection(UiClipSnapshot clip, UiScissorSnapshot recordedScissor,
                                            @Nullable ViewportContext viewport) {
        UiClipSnapshot normalized = clip != null ? clip : UiClipSnapshot.NONE;
        GlobalScissorState.Snapshot parent = toSnapshot(recordedScissor);
        if (parent != null && (parent.width() <= 0 || parent.height() <= 0)) return true;
        if (!normalized.active()) return false;
        UiRect bounds = normalized.logicalBounds();
        if (!finiteBounds(bounds) || bounds.width() <= 0f || bounds.height() <= 0f) return true;
        UiRect singleRect = singleExactRect(normalized);
        if (singleRect != null && viewport != null && validViewport(viewport)) {
            AxisMapping mapping = map(bounds, viewport);
            if (mapping != null && mapping.pixelAligned()) {
                var exact = mapping.exactScissor(parent);
                return exact.width() <= 0 || exact.height() <= 0;
            }
        }
        return viewport != null && validViewport(viewport)
                && conservativeEmpty(bounds, parent, viewport);
    }

    public static boolean emptyIntersection(UiClipSnapshot clip, UiScissorSnapshot recordedScissor) {
        return emptyIntersection(clip, recordedScissor, ViewportContext.currentOrNull());
    }

    public static @Nullable UiRect singleExactRect(UiClipSnapshot clip) {
        if (clip == null || !clip.usesAnalyticPipeline() || clip.primitives().size() != 1) return null;
        UiShape shape = clip.primitives().getFirst();
        if (!(shape instanceof UiBoxShape box) || box.isSquircle() || !box.hasOnlyStraightEdges()
                || !box.hasUniformCornerKind(UiCornerKind.SQUARE)) return null;
        return box.bounds();
    }

    /**
     * Conservative CPU cull for an axis-aligned geometry rectangle in the active UI coordinate
     * space. Returns true only when the rectangle is provably outside the viewport or the
     * effective rectangular scissor; analytic clip shapes and invalid bounds stay conservative.
     */
    public static boolean outsideViewportOrScissor(float left,
                                                   float top,
                                                   float right,
                                                   float bottom,
                                                   @Nullable Decision decision,
                                                   @Nullable ViewportContext viewport) {
        if (decision == null || decision.empty() || viewport == null || !validViewport(viewport)) return false;
        if (!Float.isFinite(left) || !Float.isFinite(top) || !Float.isFinite(right) || !Float.isFinite(bottom)
                || !(right > left) || !(bottom > top)) return false;
        float width = right - left;
        float height = bottom - top;
        if (!Float.isFinite(width) || !Float.isFinite(height)) return false;
        return conservativeEmpty(left, top, width, height, decision.scissor(), viewport)
                || conservativeEmpty(left, top, width, height, null, viewport);
    }

    public static @Nullable GlobalScissorState.Snapshot toSnapshot(@Nullable UiScissorSnapshot scissor) {
        if (scissor == null || !scissor.active()) return null;
        return new GlobalScissorState.Snapshot(scissor.x(), scissor.y(), scissor.width(), scissor.height());
    }

    public static @Nullable GlobalScissorState.Snapshot intersect(@Nullable GlobalScissorState.Snapshot a,
                                                                   @Nullable GlobalScissorState.Snapshot b) {
        if (a == null) return b;
        if (b == null) return a;
        int left = Math.max(a.x(), b.x());
        int bottom = Math.max(a.y(), b.y());
        int right = (int) Math.min((long) a.x() + a.width(), (long) b.x() + b.width());
        int top = (int) Math.min((long) a.y() + a.height(), (long) b.y() + b.height());
        return new GlobalScissorState.Snapshot(left, bottom,
                Math.max(0, right - left), Math.max(0, top - bottom));
    }

    private static boolean finiteBounds(UiRect bounds) {
        return bounds != null && Float.isFinite(bounds.x()) && Float.isFinite(bounds.y())
                && Float.isFinite(bounds.width()) && Float.isFinite(bounds.height());
    }

    private static boolean finitePositiveRect(UiRect bounds) {
        return bounds != null && bounds.width() > 0f && bounds.height() > 0f;
    }

    private static boolean validViewport(ViewportContext viewport) {
        return viewport.framebufferWidth() > 0 && viewport.framebufferHeight() > 0
                && Float.isFinite(viewport.width()) && Float.isFinite(viewport.height())
                && viewport.width() > 0f && viewport.height() > 0f;
    }

    private static boolean conservativeEmpty(UiRect bounds, @Nullable GlobalScissorState.Snapshot parent,
                                             ViewportContext viewport) {
        return conservativeEmpty(bounds.x(), bounds.y(), bounds.width(), bounds.height(), parent, viewport);
    }

    private static boolean conservativeEmpty(float x, float y, float width, float height,
                                             @Nullable GlobalScissorState.Snapshot parent,
                                             ViewportContext viewport) {
        int screenWidth = viewport.framebufferWidth();
        int screenHeight = viewport.framebufferHeight();
        double dx = Math.max(1.0, viewport.width()) / screenWidth;
        double dy = Math.max(1.0, viewport.height()) / screenHeight;
        double pad = Math.max(dx, dy);
        int left = (int) Math.floor((x - pad) / dx);
        int right = (int) Math.ceil((x + width + pad) / dx);
        int topLogical = (int) Math.floor((y - pad) / dy);
        int bottomLogical = (int) Math.ceil((y + height + pad) / dy);
        int bottom = screenHeight - bottomLogical;
        int top = screenHeight - topLogical;
        int x1 = Math.max(0, left);
        int y1 = Math.max(0, bottom);
        int x2 = Math.min(screenWidth, right);
        int y2 = Math.min(screenHeight, top);
        if (parent != null) {
            x1 = Math.max(x1, parent.x());
            y1 = Math.max(y1, parent.y());
            x2 = (int) Math.min(x2, (long) parent.x() + parent.width());
            y2 = (int) Math.min(y2, (long) parent.y() + parent.height());
        }
        return x2 <= x1 || y2 <= y1;
    }

    private record AxisMapping(int width, int height, double dx, double dy,
                               double left, double right, double top, double bottom) {
        boolean pixelAligned() {
            double clampedLeft = Math.clamp(left, 0.0, width);
            double clampedRight = Math.clamp(right, 0.0, width);
            double clampedTop = Math.clamp(top, 0.0, height);
            double clampedBottom = Math.clamp(bottom, 0.0, height);
            return nearInteger(clampedLeft) && nearInteger(clampedRight)
                    && nearInteger(clampedTop) && nearInteger(clampedBottom);
        }

        GlobalScissorState.Snapshot exactScissor(@Nullable GlobalScissorState.Snapshot parent) {
            int l = clampRound(left, width);
            int r = clampRound(right, width);
            int t = clampRound(top, height);
            int b = clampRound(bottom, height);
            int x = l;
            int y = height - b;
            int w = Math.max(0, r - l);
            int h = Math.max(0, b - t);
            var result = new GlobalScissorState.Snapshot(x, y, w, h);
            if (parent != null) {
                var clipped = intersect(parent, result);
                return clipped != null ? clipped : new GlobalScissorState.Snapshot(0, 0, 0, 0);
            }
            return result;
        }

        private static int clampRound(double value, int extent) {
            return (int) Math.round(Math.clamp(value, 0.0, extent));
        }

        private static boolean nearInteger(double value) {
            return Math.abs(value - Math.rint(value)) <= ALIGN_EPSILON;
        }
    }

    private static @Nullable AxisMapping map(UiRect bounds, ViewportContext viewport) {
        int width = viewport.framebufferWidth();
        int height = viewport.framebufferHeight();
        double dx = Math.max(1.0, viewport.width()) / width;
        double dy = Math.max(1.0, viewport.height()) / height;
        if (!(dx > 0.0) || !(dy > 0.0)) return null;
        double left = bounds.x() / dx;
        double right = (bounds.x() + bounds.width()) / dx;
        double top = bounds.y() / dy;
        double bottom = (bounds.y() + bounds.height()) / dy;
        if (!Double.isFinite(left) || !Double.isFinite(right) || !Double.isFinite(top) || !Double.isFinite(bottom))
            return null;
        return new AxisMapping(width, height, dx, dy, left, right, top, bottom);
    }

    public static Decision empty() { return EMPTY; }
}
