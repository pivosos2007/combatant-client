/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import combatant.client.runtime.animation.easing.EasingCurve;
import combatant.client.render.engine.renderer.ui.runtime.animation.UiEasing;

import java.util.Map;
// TODO: Support retained component-local state and binding subscriptions. Centralize hover, focus, selection, editing and animation ownership without storing domain configuration values as independent writable copies.
public final class UiState {
    private final UiNode layoutOwner;

    public UiState() { this(null); }

    UiState(UiNode layoutOwner) { this.layoutOwner = layoutOwner; }

    private UiMotionScope.Binding[] typedMotionSignals;
    private Map<String, UiMotionScope.Binding> motionSignals;
    private UiMotionScope motionScope;
    private boolean motionRetired;
    private boolean layoutMotionActive;
    private final UiMaterialInteractionState materialInteraction = new UiMaterialInteractionState();
    public UiMaterialInteractionState materialInteraction() { return materialInteraction; }

    // Per-control pointer ripple. The input pipeline owns its origin and lifetime.
    private long rippleStartNanos;
    private long rippleReleaseNanos;
    private float rippleLocalX;
    private float rippleLocalY;
    private boolean rippleActive;
    private boolean rippleReleased;

    public void beginRipple(float localX, float localY, long nowNanos) {
        rippleLocalX = localX;
        rippleLocalY = localY;
        rippleStartNanos = nowNanos;
        rippleReleaseNanos = 0L;
        rippleActive = true;
        rippleReleased = false;
    }

    public void endRipple(long nowNanos) {
        if (rippleActive && !rippleReleased) {
            rippleReleaseNanos = nowNanos;
            rippleReleased = true;
        }
    }

    public long rippleStartNanos() { return rippleStartNanos; }
    public long rippleReleaseNanos() { return rippleReleaseNanos; }
    public boolean rippleActive() { return rippleActive; }
    public boolean rippleReleased() { return rippleReleased; }
    public float rippleLocalX() { return rippleLocalX; }
    public float rippleLocalY() { return rippleLocalY; }

    private boolean hovered;
    private boolean active;
    private boolean focused;
    private boolean focusVisible;
    private boolean disabled;
    private boolean visible = true;
    private float scrollX;
    private float scrollY;
    private float targetScrollX;
    private float targetScrollY;
    private Object directScrollOwner;
    private boolean directScrollPending;
    private long lastScrollInteractionNanos;
    private long lastScrollTickNanos;
    private boolean scrollInteractionSeen;
    private boolean scrollTickSeen;
    private boolean scrollbarHovered;
    private boolean scrollbarDragging;
    private float scrollbarDragGrab;

    private float marqueeOffset;
    private boolean marqueeForward = true;
    private long marqueeHoldUntilNanos;
    private long marqueeLastNanos;
    private String marqueeText = "";
    private float contentWidth;
    private float contentHeight;
    private UiVirtualViewport virtualViewport;

    public boolean hovered() {
        return hovered;
    }

    public boolean active() {
        return active;
    }

    public boolean focused() {
        return focused;
    }

    public boolean focusVisible() { return focused && focusVisible; }

    public void setFocusVisible(boolean value) { focusVisible = value; }

    public boolean disabled() {
        return disabled;
    }

    public boolean visible() {
        return visible;
    }

    public float scrollX() {
        return scrollX;
    }

    public float scrollY() {
        return scrollY;
    }

    public float contentWidth() {
        return virtualViewport != null && virtualViewport.generation() != 0 && virtualViewport.horizontal()
                ? (float) virtualViewport.contentExtent() : contentWidth;
    }

    public float contentHeight() {
        return virtualViewport != null && virtualViewport.generation() != 0 && !virtualViewport.horizontal()
                ? (float) virtualViewport.contentExtent() : contentHeight;
    }

    /**
     * Lazily attaches a virtual collection to this retained node. The index represents
     * the entire content extent on its axis once a snapshot is published; ordinary
     * layout continues to supply the cross-axis extent. Owner thread only.
     * Clear the existing index before changing axes or replacing the collection identity.
     */
    public UiVirtualViewport virtualViewport(boolean horizontal) {
        if (virtualViewport == null) virtualViewport = new UiVirtualViewport(this, horizontal);
        else if (virtualViewport.horizontal() != horizontal) throw new IllegalStateException("Virtual viewport axis changed");
        return virtualViewport;
    }

    public UiVirtualViewport existingVirtualViewport() { return virtualViewport; }

    /** Releases retained keys and measurements without resetting unrelated scroll state. */
    public void clearVirtualViewport() {
        if (virtualViewport == null) return;
        interruptDirectScroll();
        virtualViewport.release();
        virtualViewport = null;
        virtualGeometryChanged();
    }

    void virtualGeometryChanged() {
        if (layoutOwner != null) layoutOwner.invalidateLayout();
    }

    public float motion(String name, float target, long durationMs, UiEasing easing, long nowNanos) {
        if (name == null || name.isBlank()) return target;
        var curve = (easing == null ? UiEasing.EASE_OUT_CUBIC : easing).curve();
        return sampleMotion(UiMotionSlot.forName(name), name, target, durationMs, curve, nowNanos);
    }

    /** Native paint-only target; the supplied easing is shared with non-UI consumers. */
    public float motion(UiMotionSlot slot, float target, long durationMs, EasingCurve curve, long nowNanos) {
        return sampleMotion(java.util.Objects.requireNonNull(slot), null, target, durationMs,
                java.util.Objects.requireNonNull(curve), nowNanos);
    }

    /**
     * Named retained value read by a native layout strategy. While the sampled value is
     * in flight the document root requests another incremental layout on the next frame;
     * settled values hold their target without keeping layout dirty.
     */
    public float layoutMotion(String name, float target, long durationMs, EasingCurve curve, long nowNanos) {
        float value = sampleMotion(null, name, target, durationMs,
                java.util.Objects.requireNonNull(curve), nowNanos);
        if (Math.abs(value - target) > 1e-4f) markLayoutMotionActive();
        return value;
    }

    /** Layout strategy declares that a retained signal or motion still drives geometry. */
    public void markLayoutMotionActive() {
        UiNode root = layoutOwner;
        while (root != null && root.parent() != null) root = root.parent();
        (root == null ? this : root.state()).layoutMotionActive = true;
    }

    /** Consumed once before the frame's layout decision. */
    public boolean takeLayoutMotionActive() {
        boolean active = layoutMotionActive;
        layoutMotionActive = false;
        return active;
    }

    private float sampleMotion(UiMotionSlot slot, String name, float target, long durationMs,
                               EasingCurve curve, long nowNanos) {
        float safeTarget = Float.isFinite(target) ? target : 0f;
        if (motionRetired) return safeTarget;
        UiMotionScope scope = motionScope;
        if (scope == null) {
            UiNode root = layoutOwner;
            while (root != null && root.parent() != null) root = root.parent();
            UiState rootState = root == null ? this : root.state();
            if (rootState.motionRetired) return safeTarget;
            motionScope = scope = rootState.ensureMotionScope(nowNanos);
        }
        if (scope.isClosed()) return safeTarget;
        long duration = UiMotionScope.durationNanos(durationMs);
        UiMotionScope.Binding binding;
        if (slot != null) {
            if (typedMotionSignals == null) typedMotionSignals = new UiMotionScope.Binding[UiMotionSlot.COUNT];
            binding = typedMotionSignals[slot.ordinal()];
        } else {
            if (motionSignals == null) motionSignals = new Object2ObjectOpenHashMap<>();
            binding = motionSignals.get(name);
        }
        if (binding == null) {
            scope.observe(nowNanos);
            binding = new UiMotionScope.Binding(safeTarget, duration, curve);
            if (slot != null) typedMotionSignals[slot.ordinal()] = binding;
            else motionSignals.put(name, binding);
            return safeTarget;
        }
        if (binding.settled(safeTarget, duration, curve)) return safeTarget;
        return scope.sample(binding, safeTarget, duration, curve, nowNanos);
    }

    UiMotionScope ensureMotionScope(long nowNanos) {
        if (motionScope == null) motionScope = new UiMotionScope(this, nowNanos);
        else if (!motionScope.owns(this)) throw new IllegalStateException("Motion root identity changed");
        return motionScope;
    }

    /** Opens the common animation boundary for one synchronous native document paint. */
    public void beginMotionFrame(long nowNanos) {
        if (motionRetired) return;
        if (layoutOwner != null && layoutOwner.parent() != null)
            throw new IllegalStateException("Motion frame requires a document root");
        ensureMotionScope(nowNanos).beginFrame(nowNanos);
    }

    /** Ends the paint boundary; safe when the root was retired during paint. */
    public void endMotionFrame() {
        if (motionScope != null && motionScope.owns(this)) motionScope.endFrame();
    }

    /** Reconciliation commit only. Revokes native-node motion even without a component identity. */
    public void retireMotion() {
        if (motionRetired) return;
        motionRetired = true;
        var scope = motionScope;
        motionScope = null;
        try {
            if (scope != null) {
                if (scope.owns(this)) scope.close();
                else {
                    if (typedMotionSignals != null) {
                        for (var binding : typedMotionSignals) {
                            if (binding != null) scope.release(binding);
                        }
                    }
                    if (motionSignals != null) {
                        for (var binding : motionSignals.values()) scope.release(binding);
                    }
                }
            }
        } finally {
            if (motionSignals != null) motionSignals.clear();
            motionSignals = null;
            typedMotionSignals = null;
        }
    }

    public float targetScrollX() { return targetScrollX; }
    public float targetScrollY() { return targetScrollY; }
    public long lastScrollInteractionNanos() { return lastScrollInteractionNanos; }
    public long lastScrollTickNanos() { return lastScrollTickNanos; }
    public boolean hasScrollInteraction() { return scrollInteractionSeen; }
    public boolean hasScrollTick() { return scrollTickSeen; }

    /** True when scroll ticks, offsets, targets or direct ownership can have observable work. */
    public boolean hasAnyScrollState() {
        return scrollTickSeen || directScrollPending || directScrollOwner != null
                || scrollX != 0f || scrollY != 0f || targetScrollX != 0f || targetScrollY != 0f;
    }
    public boolean scrollbarHovered() { return scrollbarHovered; }
    public boolean scrollbarDragging() { return scrollbarDragging; }
    public float scrollbarDragGrab() { return scrollbarDragGrab; }

    public float marqueeOffset() { return marqueeOffset; }
    public boolean marqueeForward() { return marqueeForward; }
    public long marqueeHoldUntilNanos() { return marqueeHoldUntilNanos; }
    public long marqueeLastNanos() { return marqueeLastNanos; }
    public String marqueeText() { return marqueeText; }

    public void setHovered(boolean hovered) {
        this.hovered = hovered;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public void setFocused(boolean focused) {
        this.focused = focused;
        if (!focused) focusVisible = false;
    }

    public void setDisabled(boolean disabled) {
        this.disabled = disabled;
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
    }

    /** Immediate scroll assignment used by layout/runtime correction paths. */
    public void setScroll(float scrollX, float scrollY) {
        directScrollOwner = null;
        directScrollPending = false;
        setCurrentScroll(scrollX, scrollY);
        this.targetScrollX = scrollX;
        this.targetScrollY = scrollY;
    }

    public void setCurrentScroll(float scrollX, float scrollY) {
        if (Float.compare(this.scrollX, scrollX) == 0 && Float.compare(this.scrollY, scrollY) == 0) return;
        this.scrollX = scrollX;
        this.scrollY = scrollY;
        if (layoutOwner != null) layoutOwner.invalidateAssignment();
    }

    public void setTargetScroll(float scrollX, float scrollY) {
        directScrollOwner = null;
        directScrollPending = false;
        this.targetScrollX = scrollX;
        this.targetScrollY = scrollY;
    }

    /** Internal anchor correction on one virtual axis. Unlike an authored scroll command,
     * this preserves the direct lease and any accepted target awaiting the scroll tick. */
    void rebaseVirtualScroll(boolean horizontal, float current, float target) {
        if (horizontal) {
            setCurrentScroll(current, scrollY);
            targetScrollX = target;
        } else {
            setCurrentScroll(scrollX, current);
            targetScrollY = target;
        }
        if (directScrollOwner != null) directScrollPending = true;
    }

    /** Geometry-only target clamp by the normal scroll tick. Returns whether the active
     * direct writer should apply the corrected target without smoothing. */
    public boolean clampScrollTarget(float x, float y) {
        targetScrollX = x;
        targetScrollY = y;
        return directScrollOwner != null;
    }

    /** Owner-thread direct manipulation; the token is not a second source of scroll offsets. */
    public boolean claimDirectScroll(Object token) {
        if (token == null || directScrollOwner != null || scrollbarDragging) return false;
        directScrollOwner = token;
        return true;
    }

    public boolean ownsDirectScroll(Object token) {
        return token != null && directScrollOwner == token;
    }

    /** Publishes an immediate target, not a current offset: the normal scroll tick must still
     * observe and report the change so UiRuntime performs its normal assignment/layout pass. */
    public boolean setDirectScrollTarget(Object token, float x, float y, long nowNanos) {
        if (!ownsDirectScroll(token) || !Float.isFinite(x) || !Float.isFinite(y) || x < 0 || y < 0) return false;
        targetScrollX = x;
        targetScrollY = y;
        directScrollPending = true;
        markScrollInteraction(nowNanos);
        return true;
    }

    public void releaseDirectScroll(Object token) {
        if (ownsDirectScroll(token)) directScrollOwner = null;
    }

    /** External wheel/scrollbar takeover also stops a fling at an exhausted edge. Keep an
     * already accepted direct target pending unless the new writer replaces it. */
    public void interruptDirectScroll() { directScrollOwner = null; }

    public boolean consumeDirectScrollTarget() {
        boolean pending = directScrollPending;
        directScrollPending = false;
        return pending;
    }

    public void markScrollInteraction(long nowNanos) {
        this.lastScrollInteractionNanos = nowNanos;
        this.scrollInteractionSeen = true;
    }

    public void setLastScrollTickNanos(long value) {
        this.lastScrollTickNanos = value;
        this.scrollTickSeen = true;
    }

    public void clearScrollTick() {
        this.lastScrollTickNanos = 0L;
        this.scrollTickSeen = false;
    }

    public void setScrollbarHovered(boolean value) { this.scrollbarHovered = value; }
    public void setScrollbarDragging(boolean value) {
        if (value) interruptDirectScroll();
        this.scrollbarDragging = value;
    }
    public void setScrollbarDragGrab(float value) { this.scrollbarDragGrab = value; }

    public void setMarqueeOffset(float value) { this.marqueeOffset = Math.max(0.0f, value); }
    public void setMarqueeForward(boolean value) { this.marqueeForward = value; }
    public void setMarqueeHoldUntilNanos(long value) { this.marqueeHoldUntilNanos = value; }
    public void setMarqueeLastNanos(long value) { this.marqueeLastNanos = value; }
    public void setMarqueeText(String value) { this.marqueeText = value == null ? "" : value; }

    public void setContentSize(float contentWidth, float contentHeight) {
        this.contentWidth = Math.max(0.0f, contentWidth);
        this.contentHeight = Math.max(0.0f, contentHeight);
    }

    int reconcileFlags() {
        return (hovered ? 1 : 0) | (active ? 2 : 0) | (focused ? 4 : 0)
                | (focusVisible ? 8 : 0) | (disabled ? 16 : 0);
    }

    void restoreReconcileFlags(int flags) {
        hovered = (flags & 1) != 0;
        active = (flags & 2) != 0;
        focused = (flags & 4) != 0;
        focusVisible = (flags & 8) != 0;
        disabled = (flags & 16) != 0;
    }

    public int flags() {
        int flags = 0;
        if (hovered) flags |= 1;
        if (active) flags |= 1 << 1;
        if (focused) flags |= 1 << 2;
        if (disabled) flags |= 1 << 3;
        if (visible) flags |= 1 << 4;
        return flags;
    }
}
