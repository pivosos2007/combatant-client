/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiLayerOrder;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiPropBits;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.render.UiLayerTransform;
import combatant.client.render.engine.renderer.ui.runtime.style.UiLayerClip;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.ui.geometry.UiSquircleProfile;
import java.util.List;
import java.util.Locale;

// TODO: Resolve hit testing consistently with layout, clipping, render transforms, animated geometry and overlay ordering. Support interactive descendants and custom viewports without screen-owned hitbox lists.
public final class UiHitTester {
    private static boolean contains(UiBounds bounds, float x, float y) {
        return x >= bounds.x()
                && x <= bounds.x() + bounds.width()
                && y >= bounds.y()
                && y <= bounds.y() + bounds.height();
    }

    public UiHitResult hitTest(UiNode root, float x, float y) {
        return hitNode(root, x, y, false, System.nanoTime());
    }

    /**
     * Visual hit-testing used only for cursor feedback. A disabled control remains a
     * pointer target for NOT_ALLOWED, but is never returned by hitTest() and cannot
     * receive an action, hover animation or focus. The same z-order is respected.
     */
    public UiHitResult cursorHitTest(UiNode root, float x, float y) {
        return hitNode(root, x, y, true, System.nanoTime());
    }

    /**
     * Walks the retained tree in reverse paint order. The incoming point is expressed in the
     * parent's logical space; each visited node inverse-maps it through its own paint-only
     * transform before testing bounds, layer contour and children. Returned local coordinates
     * are relative to the hit node's logical bounds top-left.
     */
    private UiHitResult hitNode(UiNode node, float x, float y, boolean includeDisabled, long nowNanos) {
        if (node == null || !node.state().visible()) return UiHitResult.MISS;
        UiBounds bounds = node.bounds();
        UiStyle style = node.style();
        UiLayerTransform.NodeTransform transform = UiLayerTransform.resolve(node, bounds, nowNanos);
        float localX = transform.inverseX(x);
        float localY = transform.inverseY(y);
        if (!contains(bounds, localX, localY)) return UiHitResult.MISS;
        if (style.layer() && style.layerClip() == UiLayerClip.ROUNDED
                && !UiLayerTransform.roundedContains(bounds, style.radius(), localX, localY)) {
            return UiHitResult.MISS;
        }
        // A disabled parent disables its entire subtree. Its full control bounds,
        // including the label, are the cursor target. No child can be activated.
        UiProps props = node.props();
        long features = props.features();
        if (node.state().disabled()) {
            boolean pointerEventsNone = (features & UiPropBits.POINTER_EVENTS) != 0L
                    && "none".equalsIgnoreCase(props.string("pointerEvents", "auto"));
            return includeDisabled && !pointerEventsNone
                    && containsVisualShape(node, bounds, localX, localY, props)
                    ? new UiHitResult(node, localX - bounds.x(), localY - bounds.y()) : UiHitResult.MISS;
        }
        List<UiNode> children = UiLayerOrder.paintOrder(node.children());
        for (int i = children.size() - 1; i >= 0; i--) {
            UiHitResult childHit = hitNode(children.get(i), localX, localY, includeDisabled, nowNanos);
            if (childHit.hit()) return childHit;
        }
        if (!containsVisualShape(node, bounds, localX, localY, props)) return UiHitResult.MISS;
        if ((features & UiPropBits.INTERACTIVE) != 0L && !props.bool("interactive", true)) return UiHitResult.MISS;
        if ((features & UiPropBits.POINTER_EVENTS) != 0L
                && "none".equalsIgnoreCase(props.string("pointerEvents", "auto"))) return UiHitResult.MISS;
        return new UiHitResult(node, localX - bounds.x(), localY - bounds.y());
    }

    private static boolean containsVisualShape(UiNode node, UiBounds bounds, float x, float y, UiProps props) {
        if (node.type() != UiNodeType.SHAPE) return true;
        String shape = props.string("shape", "");
        if (!shape.equalsIgnoreCase("squircle") && !shape.equalsIgnoreCase("superellipse")) return true;

        double halfWidth = bounds.width() * 0.5;
        double halfHeight = bounds.height() * 0.5;
        if (halfWidth <= 0.0 || halfHeight <= 0.0) return false;
        double nx = Math.abs((x - (bounds.x() + halfWidth)) / halfWidth);
        double ny = Math.abs((y - (bounds.y() + halfHeight)) / halfHeight);
        String profile = props.string("profile", "standard").toLowerCase(Locale.ROOT);
        float fallbackPower = switch (profile) {
            case "soft" -> UiSquircleProfile.SOFT.exponent();
            case "tight" -> UiSquircleProfile.TIGHT.exponent();
            default -> UiSquircleProfile.STANDARD.exponent();
        };
        double exponent = props.number("power", props.number("exponent", fallbackPower));
        exponent = Math.max(2.0, Math.min(16.0, Double.isFinite(exponent) ? exponent : fallbackPower));
        return Math.pow(nx, exponent) + Math.pow(ny, exponent) <= 1.0 + 1.0e-6;
    }
}
