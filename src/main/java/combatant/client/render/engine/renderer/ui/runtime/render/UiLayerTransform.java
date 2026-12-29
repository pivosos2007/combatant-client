/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiPropBits;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.style.UiLayerClip;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.ui.geometry.UiShape;

/**
 * Resolves and composes per-node retained transforms and analytic layer contours.
 *
 * <p>Transforms are paint-only: layout bounds and flow remain in logical units. A node transform
 * maps a logical point {@code p} to {@code origin + (p - origin) * scale + translate}, then the
 * enclosing context transform maps that result to render space. Uniform scale preserves the
 * existing {@link UiRenderTransform} representation, so every renderer that consumes render
 * bounds or lengths inherits the composition without a second transform path.</p>
 *
 * <p>Optional reactive props reuse {@link UiReactiveVisual} signals: {@code translateXTo} and
 * {@code translateYTo} add {@code target * signal}; {@code scaleTo} interpolates from the resolved
 * style scale to the target by the same signal. The signal name is read from
 * {@code translateXSignal}, {@code translateYSignal} or {@code scaleSignal} and defaults to
 * {@code selected}. Existing reduced-motion handling therefore snaps these transforms.</p>
 */
public final class UiLayerTransform {
    private UiLayerTransform() { }

    /**
     * Local node transform before composition with the enclosing context.
     *
     * @param originX resolved horizontal origin in logical coordinates
     * @param originY resolved vertical origin in logical coordinates
     * @param translateX paint-only horizontal translation in logical units
     * @param translateY paint-only vertical translation in logical units
     * @param scale positive uniform scale
     */
    public record NodeTransform(float originX, float originY, float translateX, float translateY, float scale) {
        public static final NodeTransform IDENTITY = new NodeTransform(0.0f, 0.0f, 0.0f, 0.0f, 1.0f);

        public NodeTransform {
            if (!Float.isFinite(originX) || !Float.isFinite(originY)
                    || !Float.isFinite(translateX) || !Float.isFinite(translateY)
                    || !Float.isFinite(scale) || !(scale > 0.0f)) {
                throw new IllegalArgumentException("Invalid retained node transform");
            }
        }

        /** Returns whether this local transform is numerically the identity. */
        public boolean identity() {
            return Math.abs(translateX) <= 0.0001f && Math.abs(translateY) <= 0.0001f
                    && Math.abs(scale - 1.0f) <= 0.0001f;
        }

        /** Maps a horizontal logical coordinate into the parent's logical space. */
        public float applyX(float x) {
            return originX + (x - originX) * scale + translateX;
        }

        /** Maps a vertical logical coordinate into the parent's logical space. */
        public float applyY(float y) {
            return originY + (y - originY) * scale + translateY;
        }

        /** Maps a horizontal coordinate from the parent's logical space back into this node's space. */
        public float inverseX(float x) {
            return originX + (x - originX - translateX) / scale;
        }

        /** Maps a vertical coordinate from the parent's logical space back into this node's space. */
        public float inverseY(float y) {
            return originY + (y - originY - translateY) / scale;
        }
    }

    /**
     * Resolves the node's local transform at the supplied monotonic time.
     *
     * @param node retained node with live style, props and interaction state
     * @param bounds nonnegative logical layout bounds used for origin resolution
     * @param nowNanos monotonic time supplied to reactive signal sampling
     * @return validated local transform
     */
    public static NodeTransform resolve(UiNode node, UiBounds bounds, long nowNanos) {
        UiStyle style = node.style();
        UiProps props = node.props();
        long features = props.features();
        float tx = style.translateX();
        float ty = style.translateY();
        float scale = style.scale();
        if ((features & UiPropBits.PAINT_TRANSLATE) != 0) {
            if (props.get("paintTranslateX") != null) tx += props.number("paintTranslateX", 0.0f);
            if (props.get("paintTranslateY") != null) ty += props.number("paintTranslateY", 0.0f);
        }
        if ((features & UiPropBits.PAINT_SCALE) != 0 && props.get("paintScale") != null) {
            scale *= props.number("paintScale", 1.0f);
        }
        if ((features & UiPropBits.TRANSLATE_TO) != 0) {
            if (props.get("translateXTo") != null) {
                tx += props.number("translateXTo", 0.0f) * signal(node, "translateXSignal", nowNanos);
            }
            if (props.get("translateYTo") != null) {
                ty += props.number("translateYTo", 0.0f) * signal(node, "translateYSignal", nowNanos);
            }
        }
        if ((features & UiPropBits.SCALE_TO) != 0 && props.get("scaleTo") != null) {
            float target = props.number("scaleTo", scale);
            if (Float.isFinite(target) && target > 0.0f) {
                scale += (target - scale) * signal(node, "scaleSignal", nowNanos);
            }
        }
        if (tx == 0.0f && ty == 0.0f && scale == 1.0f) return NodeTransform.IDENTITY;
        if (!Float.isFinite(tx)) tx = 0.0f;
        if (!Float.isFinite(ty)) ty = 0.0f;
        if (!Float.isFinite(scale) || !(scale > 0.0f)) scale = 1.0f;
        float originX = bounds.x() + style.transformOriginX().resolve(bounds.width());
        float originY = bounds.y() + style.transformOriginY().resolve(bounds.height());
        return new NodeTransform(finite(originX), finite(originY), tx, ty, scale);
    }

    /**
     * Composes a node's local transform into its enclosing render context.
     *
     * @param node retained node
     * @param bounds logical layout bounds (already clamped nonnegative by the caller)
     * @param context enclosing render context
     * @param nowNanos monotonic time for reactive signals
     * @return the same context when the local transform is identity, otherwise a transformed copy
     */
    public static UiRenderContext apply(UiNode node, UiBounds bounds, UiRenderContext context) {
        UiStyle style = node.style();
        if (style.translateX() == 0.0f && style.translateY() == 0.0f && style.scale() == 1.0f
                && (node.props().features() & (UiPropBits.PAINT_TRANSLATE | UiPropBits.PAINT_SCALE
                | UiPropBits.TRANSLATE_TO | UiPropBits.SCALE_TO)) == 0L) {
            return context;
        }
        return apply(node, bounds, context, System.nanoTime());
    }

    public static UiRenderContext apply(UiNode node, UiBounds bounds, UiRenderContext context, long nowNanos) {
        UiStyle style = node.style();
        if (style.translateX() == 0.0f && style.translateY() == 0.0f && style.scale() == 1.0f
                && (node.props().features() & (UiPropBits.PAINT_TRANSLATE | UiPropBits.PAINT_SCALE
                | UiPropBits.TRANSLATE_TO | UiPropBits.SCALE_TO)) == 0L) {
            return context;
        }
        NodeTransform local = resolve(node, bounds, nowNanos);
        if (local.identity()) return context;
        UiRenderTransform parent = context.transform();
        float nextScale = parent.scale() * local.scale();
        float nextTx = parent.translateX() + parent.scale() * (local.originX() * (1.0f - local.scale()) + local.translateX());
        float nextTy = parent.translateY() + parent.scale() * (local.originY() * (1.0f - local.scale()) + local.translateY());
        if (!Float.isFinite(nextScale) || !(nextScale > 0.0f) || !Float.isFinite(nextTx) || !Float.isFinite(nextTy)) {
            return context;
        }
        return context.withTransform(UiRenderTransform.scaleAt(nextTx, nextTy, nextScale));
    }

    /**
     * Builds the render-space analytic contour for a layer clip.
     *
     * @param clip authored layer clip mode
     * @param bounds logical layer bounds
     * @param radius logical corner radius used by {@link UiLayerClip#ROUNDED}
     * @param context render context containing the full accumulated transform
     * @return the transformed contour, or null for {@link UiLayerClip#NONE} or empty geometry
     */
    public static UiShape layerClipShape(UiLayerClip clip, UiBounds bounds, float radius, UiRenderContext context) {
        if (clip == null || clip == UiLayerClip.NONE || bounds == null || context == null) return null;
        UiBounds transformed = context.renderBounds(bounds);
        if (!(transformed.width() > 0.0f) || !(transformed.height() > 0.0f)
                || !Float.isFinite(transformed.x()) || !Float.isFinite(transformed.y())
                || !Float.isFinite(transformed.width()) || !Float.isFinite(transformed.height())) return null;
        if (clip == UiLayerClip.BOUNDS) {
            return UiShape.rect(transformed.x(), transformed.y(), transformed.width(), transformed.height());
        }
        float scaledRadius = context.renderLength(Float.isFinite(radius) ? Math.max(0.0f, radius) : 0.0f);
        float maxRadius = Math.min(transformed.width(), transformed.height()) * 0.5f;
        float resolved = Math.max(0.0f, Math.min(maxRadius, scaledRadius));
        return UiShape.roundedRect(transformed.x(), transformed.y(), transformed.width(), transformed.height(), resolved);
    }

    /**
     * Tests a point against a rounded rectangular contour in the same coordinate space.
     *
     * @param bounds contour bounds
     * @param radius corner radius; clamped to half the shorter side
     * @param x point x
     * @param y point y
     * @return true when the point is inside the rounded rectangle
     */
    public static boolean roundedContains(UiBounds bounds, float radius, float x, float y) {
        if (bounds == null || !(bounds.width() >= 0.0f) || !(bounds.height() >= 0.0f)) return false;
        if (x < bounds.x() || x > bounds.x() + bounds.width()
                || y < bounds.y() || y > bounds.y() + bounds.height()) return false;
        float r = Float.isFinite(radius) ? Math.max(0.0f, radius) : 0.0f;
        r = Math.min(r, Math.min(bounds.width(), bounds.height()) * 0.5f);
        if (r <= 0.0f) return true;
        float left = bounds.x() + r;
        float right = bounds.x() + bounds.width() - r;
        float top = bounds.y() + r;
        float bottom = bounds.y() + bounds.height() - r;
        float cx = x < left ? left : Math.min(x, right);
        float cy = y < top ? top : Math.min(y, bottom);
        float dx = x - cx, dy = y - cy;
        return dx * dx + dy * dy <= r * r + 1.0e-4f;
    }

    private static float signal(UiNode node, String prop, long nowNanos) {
        return UiReactiveVisual.signal(node, node.props().string(prop, "selected"), nowNanos);
    }

    private static float finite(float value) {
        return Float.isFinite(value) ? value : 0.0f;
    }
}
