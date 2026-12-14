/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.primitive.UiBlurComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiGlassComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiGlowComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiRectComponent;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.style.UiColor;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.renderer.ui.effect.UiEffectStack;
import combatant.client.render.engine.ui.effect.UiSurfaceRole;
import combatant.client.render.engine.ui.material.LiquidGlassPreset;
import combatant.client.render.engine.ui.material.UiGradientDescriptor;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.util.logging.DebugLog;

// TODO: Support reusable control surface styles, material modifiers and interaction-driven visuals through current rendering primitives.
final class UiBoxRenderer {
    void render(UiNode node, UiStyle style, UiBounds logicalBounds, UiRenderContext context,
                UiAssetRegistry registry, UiAssetTextureAccess assetAccess) {
        UiBounds bounds = context.renderBounds(logicalBounds);
        if (bounds.width() <= 0.0f || bounds.height() <= 0.0f) return;

        float lifecycleAlpha = context.alpha();
        if (lifecycleAlpha <= 0.001f) return;

        try (var role = role(context, UiSurfaceRole.DECORATION)) {
            if (node.props().bool("materialRippleSurface", false)) {
                UiNode owner = UiReactiveVisual.stateSource(node);
                if (owner != null) {
                    long start = owner.state().rippleStartNanos();
                    if (start > 0L) {
                        long now = System.nanoTime();
                        float elapsedMs = Math.max(0f, (now - start) / 1_000_000f);
                        long release = owner.state().rippleReleaseNanos();
                        // Material Web: 450ms grow, at least 225ms before fade.
                        float growth = Math.min(1f, elapsedMs / 450f);
                        float eased = 1f - (float) Math.pow(1f - growth, 2.5);
                        float releaseAge = release > 0L
                                ? Math.max(0f, (now - Math.max(release, start + 225_000_000L)) / 1_000_000f)
                                : 0f;
                        float visible = release > 0L ? Math.max(0f, 1f - releaseAge / 180f) : 1f;
                        if (visible > 0.001f) {
                            float px = Math.max(0f, Math.min(bounds.width(),
                                    context.renderLength(owner.state().rippleLocalX())));
                            float py = Math.max(0f, Math.min(bounds.height(),
                                    context.renderLength(owner.state().rippleLocalY())));
                            float edgeX = Math.max(px, bounds.width() - px);
                            float edgeY = Math.max(py, bounds.height() - py);
                            float maxRadius = (float) Math.hypot(edgeX, edgeY) + context.renderLength(8f);
                            float rippleRadius = maxRadius * (.2f + .8f * eased);
                            int tint = UiReactiveVisual.color(node, "rippleColor", 0xFFFFFFFF);
                            context.commands().submit(UiGlowComponent.rippleMasked(bounds.x(), bounds.y(), bounds.width(), bounds.height(),
                                    context.renderLength(node.props().number("rippleCornerRadius", style.radius())),
                                    Math.max(.8f, context.renderLength(.8f)), rippleRadius,
                                    bounds.x() + px, bounds.y() + py,
                                    UiColor.multiplyAlpha(tint, .13f * visible * lifecycleAlpha)));
                        }
                    }
                }
                return;
            }
        }

        float radius = context.renderLength(node.props().number("renderRadius", style.radius()));
        float blurAlpha = node.props().number("renderBlurAlpha", style.blurAlpha()) * lifecycleAlpha;

        try (var role = role(context, UiSurfaceRole.DECORATION)) {
            if (style.shadowColor() != null && style.shadowBlur() > 0.0f) {
                // Opt-in retained shadow tint/opacity for component elevation.
                // Default callers without shadowColorReactive render exactly as before.
                int shadow = UiReactiveVisual.color(node, "shadowColor", style.shadowColor());
                if ((shadow >>> 24) != 0) {
                    context.commands().submit(UiGlowComponent.roundedRectSoftShadow(
                            bounds.x(),
                            bounds.y(),
                            bounds.width(),
                            bounds.height(),
                            radius,
                            context.renderLength(style.shadowBlur()),
                            style.shadowInnerAlpha(),
                            UiColor.multiplyAlpha(shadow, lifecycleAlpha)
                    ));
                }
            }
        }

        try (var role = role(context, UiSurfaceRole.BACKDROP)) {
            // Glass already prepares its own source/blur; do not issue a second blur pass.
            if (style.blur() && !style.liquidGlass()) {
                context.commands().submit(UiBlurComponent.blurRect(
                        bounds.x(),
                        bounds.y(),
                        bounds.width(),
                        bounds.height(),
                        radius,
                        style.blurQuality(),
                        style.blurBrightness(),
                        blurAlpha,
                        0xFFFFFF
                ));
            }

            if (style.liquidGlass()) {
                UiBackdropRuntime.drawLiquidGlass(context.commands(), node,
                        UiRect.of(bounds.x(), bounds.y(), bounds.width(), bounds.height()),
                        node.props(), () ->
                        context.commands().submit(UiGlassComponent.liquidGlassRect(
                                bounds.x(),
                                bounds.y(),
                                bounds.width(),
                                bounds.height(),
                                radius,
                                0xFFFFFFFF,
                                lifecycleAlpha,
                                blurAlpha,
                                LiquidGlassPreset.BALANCED
                        )));
            }
        }

        try (var role = role(context, UiSurfaceRole.BACKGROUND)) {
            Object backgroundPaint = node.props().get("backgroundPaint");
            Object backgroundMaterial = node.props().get("backgroundMaterial");
            if (backgroundPaint != null || backgroundMaterial != null) {
                renderNativeBackground(context, bounds, radius, style.backgroundColor(),
                        backgroundPaint, backgroundMaterial, registry, assetAccess);
            } else if (style.backgroundColor() != null) {
                int background = UiColor.multiplyAlpha(style.backgroundColor(), lifecycleAlpha);
                if (radius > 0.0f) {
                    context.commands().submit(UiBoxComponent.roundedRect(
                            bounds.x(),
                            bounds.y(),
                            bounds.width(),
                            bounds.height(),
                            radius,
                            background
                    ));
                } else {
                    context.commands().submit(UiRectComponent.fill(
                            bounds.x(),
                            bounds.y(),
                            bounds.width(),
                            bounds.height(),
                            background
                    ));
                }
            }
        }

        try (var role = role(context, UiSurfaceRole.BORDER)) {
            if (style.strokeColor() != null && style.strokeWidth() > 0.0f) {
                context.commands().submit(UiBoxComponent.roundedRectStroke(
                        bounds.x(),
                        bounds.y(),
                        bounds.width(),
                        bounds.height(),
                        radius,
                        context.renderLength(style.strokeWidth()),
                        UiColor.multiplyAlpha(style.strokeColor(), lifecycleAlpha)
                ));
            }
        }

    }
    private static void renderNativeBackground(UiRenderContext context, UiBounds bounds, float radius,
                                               Integer color, Object paintSlot, Object materialSlot,
                                               UiAssetRegistry registry, UiAssetTextureAccess access) {
        if (materialSlot != null && !(materialSlot instanceof UiRetainedMaterial<?>)) {
            DebugLog.warnOnce("ui.background.material.unbound", "[UI] Background requires an owner-admitted material binding");
            return;
        }
        if (paintSlot != null && !(paintSlot instanceof UiGradientDescriptor.Binding)) {
            DebugLog.warnOnce("ui.background.paint.unbound", "[UI] Background paint requires a native gradient binding");
            return;
        }
        if (!Float.isFinite(radius) || !Float.isFinite(bounds.x()) || !Float.isFinite(bounds.y())
                || !Float.isFinite(bounds.width()) || !Float.isFinite(bounds.height())) return;
        var geometry = UiShape.roundedRect(bounds.x(), bounds.y(), bounds.width(), bounds.height(), Math.max(0f, radius));
        var paint = nativeBackgroundPaint(paintSlot, color, geometry.bounds(), context.transform().scale(), context.alpha());
        if (paint == null) return;
        if (materialSlot instanceof UiRetainedMaterial<?> material) {
            material.draw(context.commands(), geometry, paint, registry, access);
        } else {
            context.commands().submit(UiBoxComponent.box(geometry, paint));
        }
    }

    /** The native paint replaces the color slot; missing or transparent paint never activates a material. */
    static UiPaint nativeBackgroundPaint(Object slot, Integer color, UiRect bounds, float scale, float alpha) {
        UiPaint paint;
        if (slot instanceof UiGradientDescriptor.Binding binding) {
            paint = binding.resolve(bounds, scale, alpha);
        } else if (slot == null && color != null) {
            paint = UiPaint.solid(UiColor.multiplyAlpha(color, alpha));
        } else {
            return null;
        }
        return paint.hasVisibleAlpha() ? paint : null;
    }

    private static UiEffectStack.Scope role(UiRenderContext context, UiSurfaceRole role) {
        var stack = context.commands().effects();
        return stack.active() ? stack.role(role) : null;
    }
}
