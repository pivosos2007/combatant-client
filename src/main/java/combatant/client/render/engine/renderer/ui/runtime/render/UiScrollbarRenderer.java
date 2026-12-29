/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.renderer.ui.runtime.core.UiEnvironment;
import combatant.client.render.engine.renderer.ui.runtime.core.UiMotionSlot;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.input.UiScrollbarMetrics;
import combatant.client.render.engine.renderer.ui.runtime.style.UiColor;
import combatant.client.runtime.animation.easing.Easing;

// TODO: Render shared scrollbar geometry with configurable style, hover and drag state rather than fixed screen-specific appearance.
final class UiScrollbarRenderer {
    void render(UiNode node, UiRenderContext context) {
        UiScrollbarMetrics metrics = UiScrollbarMetrics.resolve(node);
        if (metrics == null) return;
        long now = System.nanoTime();
        long timeoutMs = Math.max(0L, Math.round(node.props().number("scrollbarVisibilityMs", 1100.0f)));
        boolean recent = node.state().hasScrollInteraction()
                && now - node.state().lastScrollInteractionNanos() <= timeoutMs * 1_000_000L;
        float visibleTarget = (node.props().bool("scrollbarPersistent", false) || recent || node.state().scrollbarHovered() || node.state().scrollbarDragging()) ? 1.0f : 0.0f;
        boolean reduced = node.environment(UiEnvironment.REDUCED_MOTION);
        float visible = node.state().motion(UiMotionSlot.SCROLLBAR_VISIBLE, visibleTarget,
                reduced ? 0L : 220L, Easing.OUT_CUBIC, now);
        if (visible <= 0.001f) return;
        long interactionDuration = reduced ? 0L : 160L;
        float hover = node.state().motion(UiMotionSlot.SCROLLBAR_HOVER,
                node.state().scrollbarHovered() ? 1.0f : 0.0f, interactionDuration, Easing.OUT_CUBIC, now);
        float drag = node.state().motion(UiMotionSlot.SCROLLBAR_DRAG,
                node.state().scrollbarDragging() ? 1.0f : 0.0f, interactionDuration, Easing.OUT_CUBIC, now);
        float alpha = node.props().number("scrollbarBaseAlpha", 0.28f)
                + node.props().number("scrollbarHoverAlpha", 0.24f) * hover
                + node.props().number("scrollbarDragAlpha", 0.28f) * drag;
        alpha = Math.max(0.0f, Math.min(1.0f, alpha * visible * context.alpha()));
        int base = UiReactiveVisual.rawColor(node.props().get("scrollbarColor"), 0xFFFFFFFF);
        int color = UiColor.withAlpha(base, alpha);
        float radius = context.renderLength(Math.max(0.0f, node.props().number("scrollbarRadius", 1.0f)));
        if (node.props().get("scrollbarTrackStart") != null) {
            gradient(node, context, metrics, "scrollbarTrack", metrics.y(), metrics.height(), radius, visible);
        }
        if (node.props().get("scrollbarThumbStart") != null) {
            gradient(node, context, metrics, "scrollbarThumb", metrics.thumbY(), metrics.thumbHeight(), radius, visible);
            return;
        }
        context.commands().submit(UiBoxComponent.roundedRect(
                context.renderX(metrics.x()),
                context.renderY(metrics.thumbY()),
                context.renderLength(metrics.width()),
                context.renderLength(metrics.thumbHeight()),
                radius,
                color
        ));
    }

    private void gradient(UiNode node, UiRenderContext context, UiScrollbarMetrics metrics, String prefix,
                          float y, float height, float radius, float visibility) {
        float alpha = visibility * context.alpha();
        int start = UiReactiveVisual.rawColor(node.props().get(prefix + "Start"), 0);
        int end = UiReactiveVisual.rawColor(node.props().get(prefix + "End"), start);
        context.commands().submit(UiBoxComponent.roundedRectGradient(
                context.renderX(metrics.x()), context.renderY(y), context.renderLength(metrics.width()),
                context.renderLength(height), radius, UiRenderColors.applyAlpha(start, alpha),
                UiRenderColors.applyAlpha(end, alpha), 0f));
    }
}
