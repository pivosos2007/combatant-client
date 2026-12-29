/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.layout;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiEnvironment;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiState;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;

/** Retained scroll geometry, wheel routing and animation, in logical UI units. */
public final class UiScrollRuntime {
    private UiScrollRuntime() {
    }

    public static boolean scrollsX(UiNode node) {
        return (node.scrollAxes() & 1) != 0;
    }

    public static boolean scrollsY(UiNode node) {
        return (node.scrollAxes() & 2) != 0;
    }

    public static float viewportWidth(UiNode node) {
        return nonnegative(node.bounds().width() - node.style().paddingX());
    }

    public static float viewportHeight(UiNode node) {
        return nonnegative(node.bounds().height() - node.style().paddingY());
    }

    public static float maxScrollX(UiNode node) {
        return scrollsX(node) ? nonnegative(node.state().contentWidth() - viewportWidth(node)) : 0.0f;
    }

    public static float maxScrollY(UiNode node) {
        return scrollsY(node) ? nonnegative(node.state().contentHeight() - viewportHeight(node)) : 0.0f;
    }

    /**
     * Routes each wheel axis independently. Only the unused event units reach an
     * ancestor, whose wheel step may differ from that of the inner viewport.
     * Returns the first viewport that changed its target, or null.
     */
    public static UiNode routeWheel(UiNode root, UiNode start, double amountX, double amountY, long nowNanos) {
        double remainingX = Double.isFinite(amountX) ? amountX : 0.0;
        double remainingY = Double.isFinite(amountY) ? amountY : 0.0;
        UiNode first = null;
        for (UiNode node = start; node != null && (remainingX != 0.0 || remainingY != 0.0); node = node.parent()) {
            if ((!scrollsX(node) && !scrollsY(node)) || !node.isInputEligible(root)) continue;
            float step = nonnegative(node.props().number("wheelStep", 1.0f));
            if (step == 0.0f) continue;
            UiState state = node.state();
            if (remainingX != 0.0 && scrollsX(node) || remainingY != 0.0 && scrollsY(node)) {
                state.interruptDirectScroll();
            }
            float maxX = maxScrollX(node), maxY = maxScrollY(node);
            float oldX = clamp(state.targetScrollX(), maxX), oldY = clamp(state.targetScrollY(), maxY);
            double wantedX = oldX + remainingX * step, wantedY = oldY + remainingY * step;
            float nextX = clamp(wantedX, maxX), nextY = clamp(wantedY, maxY);
            remainingX = remainder(remainingX, wantedX, oldX, maxX, step);
            remainingY = remainder(remainingY, wantedY, oldY, maxY, step);
            if (nextX != oldX || nextY != oldY) {
                state.setTargetScroll(nextX, nextY);
                state.markScrollInteraction(nowNanos);
                if (first == null) first = node;
            }
        }
        return first;
    }

    private static double remainder(double amount, double wanted, float old, float max, float step) {
        if (amount > 0.0 && wanted > max) return Math.max(0.0, amount - ((double) max - old) / step);
        if (amount < 0.0 && wanted < 0.0) return Math.min(0.0, amount + (double) old / step);
        return 0.0;
    }

    public static boolean tick(UiNode root, long nowNanos) {
        if (root == null) return false;
        boolean changed = tickOne(root, nowNanos);
        if (!root.scrollChildRelevant()) return changed;
        var children = root.children();
        for (int i = 0, size = children.size(); i < size; i++) {
            UiNode child = children.get(i);
            if (child.scrollRelevant()) changed |= tick(child, nowNanos);
        }
        return changed;
    }

    private static boolean tickOne(UiNode node, long nowNanos) {
        int axes = node.scrollAxes();
        UiState state = node.state();
        if (axes == 0 && !state.hasAnyScrollState()) return false;
        boolean scrollX = (axes & 1) != 0;
        boolean scrollY = (axes & 2) != 0;
        boolean direct = state.consumeDirectScrollTarget();
        if (!scrollX && !scrollY) {
            state.interruptDirectScroll();
            boolean changed = state.scrollX() != 0.0f || state.scrollY() != 0.0f;
            if (changed || state.targetScrollX() != 0.0f || state.targetScrollY() != 0.0f) {
                state.setScroll(0.0f, 0.0f);
            }
            if (state.hasScrollTick()) state.clearScrollTick();
            return changed;
        }
        if (!direct && Float.compare(state.scrollX(), 0.0f) == 0 && Float.compare(state.scrollY(), 0.0f) == 0
                && Float.compare(state.targetScrollX(), 0.0f) == 0
                && Float.compare(state.targetScrollY(), 0.0f) == 0) {
            state.setLastScrollTickNanos(nowNanos);
            return false;
        }
        var style = node.style();
        var bounds = node.bounds();
        float maxX = scrollX ? nonnegative(state.contentWidth() - nonnegative(bounds.width() - style.paddingX())) : 0.0f;
        float maxY = scrollY ? nonnegative(state.contentHeight() - nonnegative(bounds.height() - style.paddingY())) : 0.0f;
        float targetX = clamp(state.targetScrollX(), maxX);
        float targetY = clamp(state.targetScrollY(), maxY);
        // Geometry correction is not a new input writer. The direct owner rebases against
        // this authoritative target before applying its next pointer or integration delta.
        if (Float.compare(targetX, state.targetScrollX()) != 0 || Float.compare(targetY, state.targetScrollY()) != 0) {
            direct |= state.clampScrollTarget(targetX, targetY);
        }

        long last = state.lastScrollTickNanos();
        boolean hadLast = state.hasScrollTick();
        state.setLastScrollTickNanos(nowNanos);
        float currentX = clamp(state.scrollX(), maxX);
        float currentY = clamp(state.scrollY(), maxY);
        if (!direct && Float.compare(currentX, targetX) == 0 && Float.compare(currentY, targetY) == 0
                && Float.compare(currentX, state.scrollX()) == 0 && Float.compare(currentY, state.scrollY()) == 0) {
            return false;
        }
        boolean reducedMotion = node.environment(UiEnvironment.REDUCED_MOTION);
        boolean smooth = !direct && !reducedMotion && node.props().bool("smoothScroll", true);
        float nextX;
        float nextY;
        if (!smooth) {
            nextX = targetX;
            nextY = targetY;
        } else {
            float dtMs = !hadLast ? 0.0f : Math.max(0.0f, Math.min(100.0f, (nowNanos - last) / 1_000_000.0f));
            float sourceRate = nonnegative(node.props().number("scrollSmoothingRate", 0.02f));
            float factor = Math.min(1.0f, dtMs * sourceRate);
            nextX = ScalarInterpolation.lerpClampedNativePrecision(currentX, targetX, factor);
            nextY = ScalarInterpolation.lerpClampedNativePrecision(currentY, targetY, factor);
            float snap = nonnegative(node.props().number("scrollSnapEpsilon", 0.05f));
            if (Math.abs(targetX - nextX) < snap) nextX = targetX;
            if (Math.abs(targetY - nextY) < snap) nextY = targetY;
        }

        if (Float.compare(nextX, state.scrollX()) == 0 && Float.compare(nextY, state.scrollY()) == 0) return false;
        state.setCurrentScroll(nextX, nextY);
        return true;
    }

    private static float nonnegative(float value) {
        return Float.isFinite(value) ? Math.max(0.0f, value) : 0.0f;
    }

    private static float clamp(double value, float max) {
        return Double.isNaN(value) ? 0.0f : (float) Math.max(0.0, Math.min(max, value));
    }
}
