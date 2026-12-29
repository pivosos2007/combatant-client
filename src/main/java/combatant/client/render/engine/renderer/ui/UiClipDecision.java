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

import java.util.Objects;

/**
 * Single clip selection shared by direct and capture-aware UI lowering.
 * {@code NONE} means no shape clip, {@code EMPTY} means no pixel can be covered,
 * {@code SCISSOR} is a pixel-aligned rectangle represented without analytic state and
 * {@code EXACT_ANALYTIC} keeps the analytic table or rectangle-uniform path.
 */
public final class UiClipDecision {
    public enum Mode { NONE, EMPTY, SCISSOR, EXACT_ANALYTIC }

    /** Read-only decision surface shared by immutable records and reusable probes. */
    public interface View {
        Mode mode();
        @Nullable GlobalScissorState.Snapshot scissor();
        UiClipSnapshot clip();
        boolean hasScissor();
        int scissorX();
        int scissorY();
        int scissorWidth();
        int scissorHeight();

        default boolean empty() { return mode() == Mode.EMPTY; }
        default boolean none() { return mode() == Mode.NONE; }
        default boolean scissorOnly() { return mode() == Mode.SCISSOR; }
        default boolean exactAnalytic() { return mode() == Mode.EXACT_ANALYTIC; }

        /** Per-command hardware bounds only for a newly selected exact scissor. */
        default @Nullable GlobalScissorState.Snapshot commandScissor() {
            return mode() == Mode.SCISSOR && hasScissor() ? scissor() : null;
        }
    }

    public record Decision(Mode mode, @Nullable GlobalScissorState.Snapshot scissor,
                           UiClipSnapshot clip) implements View {
        public Decision {
            if (mode == null) throw new IllegalArgumentException("Clip decision mode");
            clip = clip != null ? clip : UiClipSnapshot.NONE;
        }

        @Override public boolean hasScissor() { return scissor != null; }
        @Override public int scissorX() { return scissor != null ? scissor.x() : 0; }
        @Override public int scissorY() { return scissor != null ? scissor.y() : 0; }
        @Override public int scissorWidth() { return scissor != null ? scissor.width() : 0; }
        @Override public int scissorHeight() { return scissor != null ? scissor.height() : 0; }
    }

    /**
     * Reusable decision target for per-draw lowering. A probe overwrites every field on each
     * selection, so stale scissor or clip state never survives a subsequent decision.
     */
    public static final class Probe implements View {
        private Mode mode = Mode.NONE;
        private boolean hasScissor;
        private int scissorX, scissorY, scissorWidth, scissorHeight;
        private UiClipSnapshot clip = UiClipSnapshot.NONE;

        public Probe() {
        }

        @Override public Mode mode() { return mode; }
        @Override public @Nullable GlobalScissorState.Snapshot scissor() {
            return hasScissor
                    ? new GlobalScissorState.Snapshot(scissorX, scissorY, scissorWidth, scissorHeight)
                    : null;
        }
        @Override public UiClipSnapshot clip() { return clip; }
        @Override public boolean hasScissor() { return hasScissor; }
        @Override public int scissorX() { return scissorX; }
        @Override public int scissorY() { return scissorY; }
        @Override public int scissorWidth() { return scissorWidth; }
        @Override public int scissorHeight() { return scissorHeight; }

        public Decision toDecision() {
            return new Decision(mode, scissor(), clip);
        }

        private void set(Mode mode, boolean hasScissor,
                         int scissorX, int scissorY, int scissorWidth, int scissorHeight,
                         UiClipSnapshot clip) {
            this.mode = mode;
            this.hasScissor = hasScissor;
            this.scissorX = scissorX;
            this.scissorY = scissorY;
            this.scissorWidth = scissorWidth;
            this.scissorHeight = scissorHeight;
            this.clip = clip;
        }
    }

    private static final Decision EMPTY = new Decision(Mode.EMPTY, null, UiClipSnapshot.NONE);
    private static final Decision NONE = new Decision(Mode.NONE, null, UiClipSnapshot.NONE);
    private static final double ALIGN_EPSILON = 1.0e-4;
    private static final ThreadLocal<Probe> EMPTY_INTERSECTION_PROBE = ThreadLocal.withInitial(Probe::new);
    private static volatile Thread emptyProbeOwner;
    private static Probe emptyProbePrimary;

    private static Probe emptyProbe() {
        Thread current = Thread.currentThread();
        if (emptyProbeOwner == current) return emptyProbePrimary;
        synchronized (UiClipDecision.class) {
            if (emptyProbeOwner == null) {
                emptyProbePrimary = new Probe();
                emptyProbeOwner = current;
                return emptyProbePrimary;
            }
        }
        return EMPTY_INTERSECTION_PROBE.get();
    }

    private UiClipDecision() {}

    public static Decision choose(UiClipSnapshot clip, UiScissorSnapshot recordedScissor,
                                  @Nullable GlobalScissorState.Snapshot appliedScissor,
                                  @Nullable ViewportContext viewport) {
        Probe probe = new Probe();
        choose(probe, clip, recordedScissor, appliedScissor, viewport);
        return probe.toDecision();
    }

    public static Probe choose(Probe out, UiClipSnapshot clip, UiScissorSnapshot recordedScissor,
                               @Nullable GlobalScissorState.Snapshot appliedScissor,
                               @Nullable ViewportContext viewport) {
        Objects.requireNonNull(out, "out");
        boolean hasApplied = appliedScissor != null;
        return chooseState(out, clip, recordedScissor, hasApplied,
                hasApplied ? appliedScissor.x() : 0,
                hasApplied ? appliedScissor.y() : 0,
                hasApplied ? appliedScissor.width() : 0,
                hasApplied ? appliedScissor.height() : 0,
                viewport);
    }

    /** Reads the currently applied global scissor without allocating its snapshot record. */
    public static Probe chooseCurrent(Probe out, UiClipSnapshot clip, UiScissorSnapshot recordedScissor,
                                      @Nullable ViewportContext viewport) {
        Objects.requireNonNull(out, "out");
        boolean hasApplied = GlobalScissorState.snapshotPresent();
        return chooseState(out, clip, recordedScissor, hasApplied,
                hasApplied ? GlobalScissorState.snapshotX() : 0,
                hasApplied ? GlobalScissorState.snapshotY() : 0,
                hasApplied ? GlobalScissorState.snapshotWidth() : 0,
                hasApplied ? GlobalScissorState.snapshotHeight() : 0,
                viewport);
    }

    public static Decision chooseCurrent(UiClipSnapshot clip, UiScissorSnapshot recordedScissor,
                                         @Nullable ViewportContext viewport) {
        Probe probe = new Probe();
        chooseCurrent(probe, clip, recordedScissor, viewport);
        return probe.toDecision();
    }

    private static Probe chooseState(Probe out, UiClipSnapshot clip, UiScissorSnapshot recordedScissor,
                                     boolean hasApplied, int appliedX, int appliedY,
                                     int appliedWidth, int appliedHeight,
                                     @Nullable ViewportContext viewport) {
        UiClipSnapshot normalized = clip != null ? clip : UiClipSnapshot.NONE;
        boolean scissorMatches = matchesScissor(recordedScissor, hasApplied,
                appliedX, appliedY, appliedWidth, appliedHeight);
        if (hasApplied && (appliedWidth <= 0 || appliedHeight <= 0)) {
            return empty(out);
        }
        if (!normalized.active()) {
            if (!hasApplied) return none(out);
            out.set(Mode.NONE, true, appliedX, appliedY, appliedWidth, appliedHeight, UiClipSnapshot.NONE);
            return out;
        }
        UiRect bounds = normalized.logicalBounds();
        if (!finitePositiveRect(bounds) || !finiteBounds(bounds)) return empty(out);

        UiRect singleRect = singleExactRect(normalized);
        if (singleRect != null && scissorMatches && viewport != null && validViewport(viewport)) {
            int width = viewport.framebufferWidth();
            int height = viewport.framebufferHeight();
            double dx = Math.max(1.0, viewport.width()) / width;
            double dy = Math.max(1.0, viewport.height()) / height;
            if (dx > 0.0 && dy > 0.0) {
                double left = bounds.x() / dx;
                double right = (bounds.x() + bounds.width()) / dx;
                double top = bounds.y() / dy;
                double bottom = (bounds.y() + bounds.height()) / dy;
                if (Double.isFinite(left) && Double.isFinite(right)
                        && Double.isFinite(top) && Double.isFinite(bottom)
                        && pixelAligned(left, right, top, bottom, width, height)) {
                    int exactX = clampRound(left, width);
                    int exactY = height - clampRound(bottom, height);
                    int exactWidth = Math.max(0, clampRound(right, width) - exactX);
                    int exactHeight = Math.max(0, clampRound(bottom, height) - clampRound(top, height));
                    if (hasApplied) {
                        int leftEdge = Math.max(appliedX, exactX);
                        int bottomEdge = Math.max(appliedY, exactY);
                        int rightEdge = (int) Math.min((long) appliedX + appliedWidth, (long) exactX + exactWidth);
                        int topEdge = (int) Math.min((long) appliedY + appliedHeight, (long) exactY + exactHeight);
                        exactX = leftEdge;
                        exactY = bottomEdge;
                        exactWidth = Math.max(0, rightEdge - leftEdge);
                        exactHeight = Math.max(0, topEdge - bottomEdge);
                    }
                    if (exactWidth <= 0 || exactHeight <= 0) return empty(out);
                    out.set(Mode.SCISSOR, true, exactX, exactY, exactWidth, exactHeight, UiClipSnapshot.NONE);
                    return out;
                }
            }
        }
        if (viewport != null && validViewport(viewport)
                && conservativeEmpty(bounds.x(), bounds.y(), bounds.width(), bounds.height(),
                hasApplied, appliedX, appliedY, appliedWidth, appliedHeight, viewport)) {
            return empty(out);
        }
        out.set(Mode.EXACT_ANALYTIC, hasApplied,
                hasApplied ? appliedX : 0, hasApplied ? appliedY : 0,
                hasApplied ? appliedWidth : 0, hasApplied ? appliedHeight : 0,
                normalized);
        return out;
    }

    private static Probe empty(Probe out) {
        out.set(Mode.EMPTY, false, 0, 0, 0, 0, UiClipSnapshot.NONE);
        return out;
    }

    private static Probe none(Probe out) {
        out.set(Mode.NONE, false, 0, 0, 0, 0, UiClipSnapshot.NONE);
        return out;
    }

    private static boolean matchesScissor(@Nullable UiScissorSnapshot recorded,
                                          boolean hasApplied, int appliedX, int appliedY,
                                          int appliedWidth, int appliedHeight) {
        if (recorded == null || !recorded.active()) return !hasApplied;
        return hasApplied && recorded.x() == appliedX && recorded.y() == appliedY
                && recorded.width() == appliedWidth && recorded.height() == appliedHeight;
    }

    /**
     * Recording-time conservative cull. Uses the recorded scissor as the parent because deferred
     * replay applies that rectangle later; invalid geometry is never treated as empty here.
     */
    public static boolean emptyIntersection(UiClipSnapshot clip, UiScissorSnapshot recordedScissor,
                                            @Nullable ViewportContext viewport) {
        if (clip == null || !clip.active()) return false;
        boolean hasParent = recordedScissor != null && recordedScissor.active();
        int parentX = hasParent ? recordedScissor.x() : 0;
        int parentY = hasParent ? recordedScissor.y() : 0;
        int parentWidth = hasParent ? recordedScissor.width() : 0;
        int parentHeight = hasParent ? recordedScissor.height() : 0;
        Probe probe = emptyProbe();
        chooseState(probe, clip, recordedScissor, hasParent,
                parentX, parentY, parentWidth, parentHeight, viewport);
        return probe.empty();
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
                                                   @Nullable View decision,
                                                   @Nullable ViewportContext viewport) {
        if (decision == null || decision.empty() || viewport == null || !validViewport(viewport)) return false;
        if (!Float.isFinite(left) || !Float.isFinite(top) || !Float.isFinite(right) || !Float.isFinite(bottom)
                || !(right > left) || !(bottom > top)) return false;
        float width = right - left;
        float height = bottom - top;
        if (!Float.isFinite(width) || !Float.isFinite(height)) return false;
        return conservativeEmpty(left, top, width, height,
                decision.hasScissor(), decision.scissorX(), decision.scissorY(),
                decision.scissorWidth(), decision.scissorHeight(), viewport)
                || conservativeEmpty(left, top, width, height, false, 0, 0, 0, 0, viewport);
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

    private static boolean conservativeEmpty(float x, float y, float width, float height,
                                             boolean hasParent,
                                             int parentX, int parentY, int parentWidth, int parentHeight,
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
        if (hasParent) {
            x1 = Math.max(x1, parentX);
            y1 = Math.max(y1, parentY);
            x2 = (int) Math.min(x2, (long) parentX + parentWidth);
            y2 = (int) Math.min(y2, (long) parentY + parentHeight);
        }
        return x2 <= x1 || y2 <= y1;
    }

    private static boolean pixelAligned(double left, double right, double top, double bottom,
                                        int width, int height) {
        double clampedLeft = Math.clamp(left, 0.0, width);
        double clampedRight = Math.clamp(right, 0.0, width);
        double clampedTop = Math.clamp(top, 0.0, height);
        double clampedBottom = Math.clamp(bottom, 0.0, height);
        return nearInteger(clampedLeft) && nearInteger(clampedRight)
                && nearInteger(clampedTop) && nearInteger(clampedBottom);
    }

    private static int clampRound(double value, int extent) {
        return (int) Math.round(Math.clamp(value, 0.0, extent));
    }

    private static boolean nearInteger(double value) {
        return Math.abs(value - Math.rint(value)) <= ALIGN_EPSILON;
    }

    public static Decision empty() { return EMPTY; }
}
