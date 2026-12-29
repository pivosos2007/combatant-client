/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.renderer.ui.draw.UiBlurSpec;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiGlassEncoder;
import combatant.client.render.engine.renderer.ui.primitive.UiBlurComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiGlassComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiGlowComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiDrawOperation;
import combatant.client.render.engine.renderer.ui.primitive.UiPaintComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiRectComponent;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiPropBits;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.style.UiColor;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.UiStrokeAlignment;
import combatant.client.render.engine.renderer.ui.effect.UiEffectStack;
import combatant.client.render.engine.ui.effect.UiSurfaceRole;
import combatant.client.render.engine.ui.material.LiquidGlassPreset;
import combatant.client.render.engine.ui.material.UiGradient;
import combatant.client.render.engine.ui.material.UiGradientDescriptor;
import combatant.client.render.engine.ui.material.UiGradientStops;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.util.logging.DebugLog;

// TODO: Support reusable control surface styles, material modifiers and interaction-driven visuals through current rendering primitives.
final class UiBoxRenderer {
    void render(UiNode node, UiStyle style, UiBounds logicalBounds, UiRenderContext context,
                UiAssetRegistry registry, UiAssetTextureAccess assetAccess) {
        UiProps props = node.props();
        long features = props.features();
        boolean styleBackground = style.backgroundColor() != null;
        boolean styleStroke = style.strokeColor() != null && style.strokeWidth() > 0.0f;
        boolean styleShadow = style.shadowColor() != null && style.shadowBlur() > 0.0f;
        boolean styleBlur = style.blur();
        boolean styleGlass = style.liquidGlass();
        boolean hasProps = (features & (UiPropBits.MATERIAL_RIPPLE | UiPropBits.BLUR_MASK
                | UiPropBits.BACKGROUND_PAINT | UiPropBits.BORDER_PAINT)) != 0L;
        if (!styleBackground && !styleStroke && !styleShadow && !styleBlur && !styleGlass && !hasProps) return;

        UiBounds bounds = context.renderBounds(logicalBounds);
        if (bounds.width() <= 0.0f || bounds.height() <= 0.0f) return;

        float lifecycleAlpha = context.alpha();
        if (lifecycleAlpha <= 0.001f) return;

        if ((features & UiPropBits.MATERIAL_RIPPLE) != 0L && props.bool("materialRippleSurface", false)) {
            try (var role = role(context, UiSurfaceRole.DECORATION)) {
                UiNode owner = UiReactiveVisual.stateSource(node);
                if (owner != null) {
                    long start = owner.state().rippleStartNanos();
                    if (owner.state().rippleActive()) {
                        long now = System.nanoTime();
                        float elapsedMs = Math.max(0f, (now - start) / 1_000_000f);
                        long release = owner.state().rippleReleaseNanos();
                        boolean released = owner.state().rippleReleased();
                        // Material Web: 450ms grow, at least 225ms before fade.
                        float growth = Math.min(1f, elapsedMs / 450f);
                        float eased = 1f - (float) Math.pow(1f - growth, 2.5);
                        float releaseAge = released
                                ? Math.max(0f, (now - Math.max(release, start + 225_000_000L)) / 1_000_000f)
                                : 0f;
                        float visible = released ? Math.max(0f, 1f - releaseAge / 180f) : 1f;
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
                                    context.renderLength(props.number("rippleCornerRadius", style.radius())),
                                    Math.max(.8f, context.renderLength(.8f)), rippleRadius,
                                    bounds.x() + px, bounds.y() + py,
                                    UiColor.multiplyAlpha(tint, .13f * visible * lifecycleAlpha)));
                        }
                    }
                }
            }
            return;
        }

        float radius = (features & UiPropBits.RENDER_RADIUS) != 0L
                ? context.renderLength(props.number("renderRadius", style.radius()))
                : context.renderLength(style.radius());
        float blurAlpha = (features & UiPropBits.RENDER_BLUR) != 0L
                ? props.number("renderBlurAlpha", style.blurAlpha()) * lifecycleAlpha
                : style.blurAlpha() * lifecycleAlpha;

        if (styleShadow) {
            try (var role = role(context, UiSurfaceRole.DECORATION)) {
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

        boolean blurMaskPresent = (features & UiPropBits.BLUR_MASK) != 0L;
        if (styleBlur || styleGlass || blurMaskPresent) {
            try (var role = role(context, UiSurfaceRole.BACKDROP)) {
                // Glass prepares a different optical source; an ordinary blur mask cannot be applied to it.
                Object blurMask = blurMaskPresent ? props.get("blurMask") : null;
                Object backdropBlur = blurMaskPresent ? props.get("backdropBlur") : null;
                if (!styleGlass && backdropBlur != null) {
                    try {
                        UiDrawOperation operation = nativeBackdropBlurOperation(backdropBlur, blurMask,
                                bounds, radius, context.transform().scale(), lifecycleAlpha);
                        if (operation != null) context.commands().submit(operation);
                    } catch (IllegalArgumentException rejected) {
                        DebugLog.warnOnce("ui.blur.spec.unsupported", "[UI] " + rejected.getMessage());
                    }
                } else if (styleBlur && !styleGlass) {
                    if (blurMask == null) {
                        context.commands().submit(UiBlurComponent.blurRect(
                                bounds.x(), bounds.y(), bounds.width(), bounds.height(), radius,
                                style.blurQuality(), style.blurBrightness(), blurAlpha, 0xFFFFFF));
                    } else {
                        UiDrawOperation masked = null;
                        try {
                            masked = nativeBackdropBlurOperation(blurMask, bounds, radius,
                                    context.transform().scale(), style.blurQuality(), style.blurBrightness(), blurAlpha);
                        } catch (IllegalArgumentException rejected) {
                            DebugLog.warnOnce("ui.blur.mask.unsupported", "[UI] " + rejected.getMessage());
                        }
                        if (masked != null) context.commands().submit(masked);
                    }
                }

                if (styleGlass && (blurMask != null || backdropBlur != null)) {
                    DebugLog.warnOnce("ui.blur.mask.glass", "[UI] Ordinary backdrop blur is not supported by liquid glass");
                } else if (styleGlass) {
                    UiBackdropRuntime.drawLiquidGlass(context.commands(), node,
                            UiRect.of(bounds.x(), bounds.y(), bounds.width(), bounds.height()),
                            props, () ->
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
        }

        boolean backgroundPaintPresent = (features & UiPropBits.BACKGROUND_PAINT) != 0L;
        if (styleBackground || backgroundPaintPresent) {
            try (var role = role(context, UiSurfaceRole.BACKGROUND)) {
                Object backgroundPaint = backgroundPaintPresent ? props.get("backgroundPaint") : null;
                Object backgroundMaterial = backgroundPaintPresent ? props.get("backgroundMaterial") : null;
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
        }

        boolean borderPaintPresent = (features & UiPropBits.BORDER_PAINT) != 0L;
        if (styleStroke || borderPaintPresent) {
            try (var role = role(context, UiSurfaceRole.BORDER)) {
                Object borderPaint = borderPaintPresent ? props.get("borderPaint") : null;
                if (borderPaint != null) {
                    if (!(borderPaint instanceof UiGradientDescriptor.Binding)) {
                        DebugLog.warnOnce("ui.border.paint.unbound", "UI border paint requires a native gradient binding");
                    } else {
                        UiDrawOperation border = nativeBorderOperation(borderPaint, bounds, radius,
                                context.renderLength(style.strokeWidth()), context.transform().scale(), lifecycleAlpha);
                        if (border != null) context.commands().submit(border);
                    }
                } else if (style.strokeColor() != null && style.strokeWidth() > 0.0f) {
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

    /**
     * Resolves the owner-admitted backdrop specification without interpreting legacy blur quality
     * or alpha. The native slot takes precedence over legacy style, including when its radius is
     * zero. Its optional mask uses the unpadded transformed reference box. Called on the
     * document render thread because the mask binding caches its last resolved paint.
     * @param slot the immutable native filter specification
     * @param maskSlot optional owner-admitted gradient binding
     * @param bounds transformed render bounds
     * @param cornerRadius rounded-rectangle corner radius in render coordinates
     * @param scale logical-to-render scale for filter radius and gradient stop lengths
     * @param lifecycleAlpha inherited opacity before applying the filter's coverage
     * @return null for an inactive filter or invalid/empty render bounds
     * @throws IllegalArgumentException if the supplied specification or mask is unsupported
     */
    static UiDrawOperation nativeBackdropBlurOperation(Object slot, Object maskSlot, UiBounds bounds,
                                                       float cornerRadius, float scale, float lifecycleAlpha) {
        if (!(slot instanceof UiBlurSpec spec))
            throw new IllegalArgumentException("Backdrop blur requires a native UiBlurSpec");
        if (bounds == null || !Float.isFinite(bounds.x()) || !Float.isFinite(bounds.y())
                || !Float.isFinite(bounds.width()) || !Float.isFinite(bounds.height())
                || !Float.isFinite(bounds.right()) || !Float.isFinite(bounds.bottom())
                || !(bounds.right() > bounds.x()) || !(bounds.bottom() > bounds.y())
                || !Float.isFinite(scale) || !(scale > 0f) || !Float.isFinite(cornerRadius)
                || !Float.isFinite(lifecycleAlpha) || !(lifecycleAlpha > .001f)
                || spec.radiusPx() == 0f || spec.opacity() == 0f) return null;
        UiRect rect = UiRect.of(bounds.x(), bounds.y(), bounds.width(), bounds.height());
        UiPaint mask = null;
        if (maskSlot != null) {
            if (!(maskSlot instanceof UiGradientDescriptor.Binding binding))
                throw new IllegalArgumentException("Backdrop blur mask requires a native gradient binding");
            mask = lowerBackdropMask(binding.resolve(rect, scale, 1f), rect);
        }
        // The native command takes viewport-space lengths; its encoder applies pixel density.
        float renderRadius = (float) Math.min(Float.MAX_VALUE, (double) spec.radiusPx() * scale);
        return UiBlurComponent.backdropBlurRect(rect, Math.max(0f, cornerRadius),
                UiBackdropRequest.SceneSource.CURRENT_TARGET, spec.withRadius(renderRadius),
                Math.min(1f, lifecycleAlpha), mask);
    }

    /**
     * Records the existing current-target blur with an independent paint-alpha mask. The
     * unpadded box determines the gradient domain; lifecycle opacity is applied by the blur
     * operation, not by the mask binding. Invalid/unsupported authored masks never fall back
     * to an unmasked blur. Returns null when no pixels can be affected.
     */
    static UiDrawOperation nativeBackdropBlurOperation(Object slot, UiBounds bounds, float radius,
                                                       float scale, float quality, float brightness, float alpha) {
        if (!(slot instanceof UiGradientDescriptor.Binding binding))
            throw new IllegalArgumentException("Backdrop blur mask requires a native gradient binding");
        if (bounds == null || !Float.isFinite(bounds.x()) || !Float.isFinite(bounds.y())
                || !Float.isFinite(bounds.width()) || !Float.isFinite(bounds.height())
                || !Float.isFinite(bounds.right()) || !Float.isFinite(bounds.bottom())
                || !(bounds.right() > bounds.x()) || !(bounds.bottom() > bounds.y())
                || !Float.isFinite(scale) || !(scale > 0f) || !Float.isFinite(radius)
                || !Float.isFinite(quality) || !Float.isFinite(brightness)
                || !Float.isFinite(alpha) || !(alpha > .001f)) return null;
        UiRect rect = UiRect.of(bounds.x(), bounds.y(), bounds.width(), bounds.height());
        UiPaint resolved = binding.resolve(rect, scale, 1f);
        UiPaint mask = lowerBackdropMask(resolved, rect);
        if (!mask.hasVisibleAlpha()) return null;
        return UiBlurComponent.blurMaskedRect(rect, Math.max(0f, radius),
                UiBackdropRequest.SceneSource.CURRENT_TARGET,
                UiGlassEncoder.legacyBlurQuality(quality), UiGlassEncoder.legacyKawaseOffset(quality),
                brightness, alpha, mask);
    }

    /**
     * The current blur vertex ABI carries four 8-bit corner opacities, bilinearly interpolated
     * in the reference box. A two-stop, unshifted, full-domain linear ramp is affine and can be
     * represented in that ABI (subject to corner quantization). Other gradients require a
     * different lowering; never approximate hard stops, repeat, conic or radial fields.
     */
    private static UiPaint lowerBackdropMask(UiPaint paint, UiRect bounds) {
        if (paint.gradient() == null) return paint;
        UiGradient gradient = paint.gradient();
        UiGradientStops stops = gradient.stops();
        if (!(gradient.domain() instanceof UiGradient.Linear linear) || linear.offsetPx() != 0f
                || stops.spread() != UiGradientStops.Spread.PAD || stops.count() != 2
                || stops.position(0) != 0f || stops.position(1) != 1f)
            throw new IllegalArgumentException("Backdrop blur mask supports solid or two-stop full-domain linear alpha only");
        var domain = linear.resolve(bounds);
        int from = stops.color(0) >>> 24, to = stops.color(1) >>> 24;
        return UiPaint.corners(maskAlpha(from, to, domain.coordinate(0, 0)),
                maskAlpha(from, to, domain.coordinate(bounds.width(), 0)),
                maskAlpha(from, to, domain.coordinate(bounds.width(), bounds.height())),
                maskAlpha(from, to, domain.coordinate(0, bounds.height())));
    }

    private static int maskAlpha(int from, int to, double coordinate) {
        return (int) Math.round(from + (to - from) * Math.clamp(coordinate, 0.0, 1.0)) << 24;
    }

    /** Resolves a native border against the outer box, not the inner edge or raster support.
     * A supplied border slot replaces the legacy color; invisible or invalid geometry emits no draw.
     * Thickness and radius are already in render units. The border is an inside analytic outline.
     */
    static UiDrawOperation nativeBorderOperation(Object slot, UiBounds bounds, float radius,
                                                 float thickness, float scale, float alpha) {
        if (!(slot instanceof UiGradientDescriptor.Binding binding) || bounds == null
                || !Float.isFinite(radius) || !Float.isFinite(thickness) || !(thickness > 0f)
                || !Float.isFinite(scale) || !(scale > 0f) || !Float.isFinite(alpha) || !(alpha > 0f)
                || !Float.isFinite(bounds.x()) || !Float.isFinite(bounds.y())
                || !Float.isFinite(bounds.width()) || !Float.isFinite(bounds.height())
                || !Float.isFinite(bounds.right()) || !Float.isFinite(bounds.bottom())
                || !(bounds.right() > bounds.x()) || !(bounds.bottom() > bounds.y())) return null;
        var geometry = UiShape.roundedRect(bounds.x(), bounds.y(), bounds.width(), bounds.height(), Math.max(0f, radius));
        var paint = binding.resolve(geometry.bounds(), scale, alpha);
        if (!paint.hasVisibleAlpha()) return null;
        return UiPaintComponent.outline(geometry, thickness, UiStrokeAlignment.INSIDE, paint);
    }

    private static UiEffectStack.Scope role(UiRenderContext context, UiSurfaceRole role) {
        var stack = context.commands().effects();
        return stack.active() ? stack.role(role) : null;
    }
}
