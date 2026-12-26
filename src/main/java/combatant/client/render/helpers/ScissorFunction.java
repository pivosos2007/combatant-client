/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.helpers;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.renderer.ui.UiRenderDispatcher;
import combatant.client.render.engine.renderer.ui.context.UiFlushReason;
import combatant.client.render.engine.renderer.ui.draw.impl.UiProjectedRaster;
import combatant.client.render.engine.ui.geometry.UiRect;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import combatant.client.mixininterface.IGpuDevice;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Unified GPU scissor utility for both scaled (HUD/UI) and unscaled (screen) spaces.
 * <p>
 * Coordinates are always top-left based before conversion to Blaze3D framebuffer space.
 */
public enum ScissorFunction {
    ;

    private static final Minecraft mc = Minecraft.getInstance();
    private static Deque<ScissorState> STACK = new ArrayDeque<>();
    private static ScissorState appliedScissor;
    private static UiScissorSnapshot inheritedScissor = UiScissorSnapshot.NONE;
    private static long nextSnapshotId = 1L;

    /**
     * Push scissor using top-left coordinates in the caller's current framebuffer/UI space.
     */
    public static boolean pushRaw(
            float x,
            float y,
            float width,
            float height
    ) {
        if (mc == null || mc.getWindow() == null) return false;

        ScissorRect raw = projectedFramebufferRect(x, y, width, height, ViewportContext.getUiScale(),
                mc.getWindow().getWidth(), mc.getWindow().getHeight());
        if (raw.isEmpty()) return false;
        ScissorRect clipped = intersectParent(raw);

        if (clipped.isEmpty()) {
            return false;
        }

        UiRenderDispatcher.flushBatch(UiFlushReason.SCISSOR);
        STACK.push(new ScissorState(clipped, new UiScissorSnapshot(
                allocateSnapshotId(), clipped.x, clipped.y, clipped.w, clipped.h
        )));
        applyTop();
        return true;
    }

    /**
     * Push scissor in scaled UI space.
     *
     * @param scale UI scale factor (same you use for rendering)
     */
    public static boolean pushScaled(
            float x,
            float y,
            float width,
            float height,
            float scale
    ) {
        if (scale <= 0f) return false;
        return pushRaw(
                x * scale,
                y * scale,
                width * scale,
                height * scale
        );
    }

    public static boolean pushRawRect(
            float x1,
            float y1,
            float x2,
            float y2
    ) {
        return pushRaw(
                x1,
                y1,
                x2 - x1,
                y2 - y1
        );
    }

    public static boolean pushScaledRect(
            float x1,
            float y1,
            float x2,
            float y2,
            float scale
    ) {
        return pushScaled(
                x1,
                y1,
                x2 - x1,
                y2 - y1,
                scale
        );
    }

    public static int[] currentFramebufferScissor() {
        return currentSnapshot().framebufferRect();
    }

    public static UiScissorSnapshot currentSnapshot() {
        ScissorState state = appliedScissor;
        if (state != null) return state.snapshot;
        // Deferred replay can own the framebuffer scissor without a local UI scope.
        var inherited = GlobalScissorState.logicalSnapshot();
        if (inherited == null) {
            inheritedScissor = UiScissorSnapshot.NONE;
        } else if (!inheritedScissor.active() || inheritedScissor.x() != inherited.x()
                || inheritedScissor.y() != inherited.y() || inheritedScissor.width() != inherited.width()
                || inheritedScissor.height() != inherited.height()) {
            inheritedScissor = new UiScissorSnapshot(allocateSnapshotId(), inherited.x(), inherited.y(),
                    inherited.width(), inherited.height());
        }
        return inheritedScissor;
    }

    /**
     * Temporarily removes only the GPU scissor while preserving the logical clip stack.
     *
     * <p>Fullscreen/offscreen post-process passes (for example the Kawase chain used by
     * liquid glass) render into targets whose dimensions differ from the main framebuffer.
     * Reusing the caller's framebuffer-space scissor on those targets clips the passes with
     * unscaled coordinates and can clear the entire blur chain to transparent black. The
     * logical stack is left untouched so normal UI clipping resumes afterwards.</p>
     *
     * @return {@code true} when an applied GPU scissor was suspended and must be restored.
     */
    public static boolean suspendAppliedGpuScissor() {
        // The owner may be a deferred command rather than a local scissor scope.
        // Mask the entire RHI stack for this offscreen target, then resume it intact.
        return GlobalScissorState.suspend();
    }

    /** Restores the top logical scissor after {@link #suspendAppliedGpuScissor()}. */
    public static void restoreAppliedGpuScissor(boolean suspended) {
        if (suspended) GlobalScissorState.resume();
    }

    /** A replay callback borrows the RHI scissor installed by its scheduler, not extraction scopes.
     * Local pushes may narrow that base; neither local scopes nor GPU masks can leak on exit.
     */
    public static void withReplayScope(Runnable action) {
        java.util.Objects.requireNonNull(action, "action");
        Deque<ScissorState> previousStack = STACK;
        ScissorState previousApplied = appliedScissor;
        UiScissorSnapshot previousInherited = inheritedScissor;
        STACK = new ArrayDeque<>();
        appliedScissor = null;
        inheritedScissor = UiScissorSnapshot.NONE;
        try {
            GlobalScissorState.withRestoredState(action);
        } finally {
            STACK = previousStack;
            appliedScissor = previousApplied;
            inheritedScissor = previousInherited;
        }
    }

    /** Discard stale extraction scopes if the previous HUD renderer threw. */
    public static void resetForNewFrame() {
        STACK.clear();
        appliedScissor = null;
        inheritedScissor = UiScissorSnapshot.NONE;
    }

    public static void pop() {
        if (STACK.isEmpty()) return;
        // Preserve the closing scissor in deferred submit metadata.
        UiRenderDispatcher.flushBatch(UiFlushReason.SCISSOR);
        STACK.pop();
        applyTop();
    }

    private static void applyTop() {
        ScissorState next = STACK.peek();
        if (next != null && appliedScissor != null && next.rect.equals(appliedScissor.rect)) {
            // Logical identity still changes even when the effective GPU rectangle does not.
            appliedScissor = next;
            return;
        }
        if (appliedScissor != null) {
            ((IGpuDevice) RenderSystem.getDevice()).combatant$popScissor();
            appliedScissor = null;
        }

        if (next == null) return;
        if (next.rect.isEmpty()) {
            throw new IllegalStateException("Attempted to apply empty scissor: " + next);
        }

        ((IGpuDevice) RenderSystem.getDevice()).combatant$pushScissor(
                next.rect.x, next.rect.y, next.rect.w, next.rect.h
        );
        appliedScissor = next;
    }

    private static long allocateSnapshotId() {
        long id = nextSnapshotId++;
        if (id == 0L) id = nextSnapshotId++;
        return id;
    }

    static ScissorRect projectedFramebufferRect(float x, float y, float width, float height,
                                                float scale, int fbw, int fbh) {
        if (RenderWarpStack.active() && width > 0 && height > 0) {
            UiRect projected = UiProjectedRaster.projected(UiRect.of(x, y, width, height));
            return framebufferRect(projected.x(), projected.y(), projected.width(), projected.height(), scale, fbw, fbh);
        }
        return framebufferRect(x, y, width, height, scale, fbw, fbh);
    }

    /**
     * Converts a top-left logical rectangle into a bounded bottom-left framebuffer rectangle.
     * Shared edges are rounded once, independently of rectangle width or height. Invalid or
     * fully clipped input returns an empty rectangle without changing the scissor stack.
     */
    static ScissorRect framebufferRect(float x, float y, float width, float height,
                                       float scale, int fbw, int fbh) {
        if (fbw <= 0 || fbh <= 0 || !Float.isFinite(x) || !Float.isFinite(y)
                || !Float.isFinite(width) || !Float.isFinite(height) || !Float.isFinite(scale)
                || width <= 0f || height <= 0f || scale <= 0f) {
            return new ScissorRect(0, 0, 0, 0);
        }
        // Scale and clamp endpoints before narrowing; large finite rectangles cannot overflow int.
        int left = roundedEdge((double) x * scale, fbw);
        int right = roundedEdge(((double) x + width) * scale, fbw);
        int bottom = roundedEdge(fbh - ((double) y + height) * scale, fbh);
        int top = roundedEdge(fbh - (double) y * scale, fbh);
        return new ScissorRect(left, bottom, right - left, top - bottom);
    }

    private static int roundedEdge(double edge, int extent) {
        return (int) Math.round(Math.max(0.0, Math.min(extent, edge)));
    }

    /** The candidate is already in framebuffer coordinates. Never widen an inherited replay scissor. */
    static ScissorRect intersectParent(ScissorRect candidate) {
        ScissorState parent = STACK.peek();
        if (parent != null) return intersect(parent.rect, candidate);
        var inherited = GlobalScissorState.logicalSnapshot();
        if (inherited == null) return candidate;
        return intersect(new ScissorRect(inherited.x(), inherited.y(), inherited.width(), inherited.height()), candidate);
    }

    private static ScissorRect intersect(ScissorRect a, ScissorRect b) {
        int x1 = Math.max(a.x, b.x);
        int y1 = Math.max(a.y, b.y);
        long x2 = Math.min((long) a.x + a.w, (long) b.x + b.w);
        long y2 = Math.min((long) a.y + a.h, (long) b.y + b.h);
        return new ScissorRect(x1, y1, (int) Math.max(0L, x2 - x1),
                (int) Math.max(0L, y2 - y1));
    }

    private static IllegalStateException invalid(
            String reason,
            float inputX,
            float inputY,
            float inputW,
            float inputH,
            ScissorRect raw,
            ScissorRect parent
    ) {
        int fbw = mc != null && mc.getWindow() != null ? mc.getWindow().getWidth() : -1;
        int fbh = mc != null && mc.getWindow() != null ? mc.getWindow().getHeight() : -1;
        return new IllegalStateException(
                "Invalid scissor: reason=" + reason
                        + ", input=[x=" + inputX + ", y=" + inputY + ", w=" + inputW + ", h=" + inputH + "]"
                        + ", raw=" + raw
                        + ", parent=" + parent
                        + ", framebuffer=" + fbw + "x" + fbh
                        + ", stackDepth=" + STACK.size()
        );
    }

    record ScissorRect(int x, int y, int w, int h) {
        boolean isEmpty() {
            return w <= 0 || h <= 0;
        }
    }

    private record ScissorState(ScissorRect rect, UiScissorSnapshot snapshot) {
    }
}
