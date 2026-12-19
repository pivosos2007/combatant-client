/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.renderer.ui.draw.UiBlurSpec;
import combatant.client.render.engine.renderer.ui.primitive.impl.UiBlurOperations;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiSquircleProfile;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiPaintKind;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Draw-operation factories for backdrop filtering. These declarations own no capture or texture;
 * the ordered UI renderer resolves the source and scratch resources during execution.
 * Both geometry and typed filter radii use logical render coordinates; the encoder resolves physical sampling.
 * For new code use {@link UiBlurSpec}; the numeric legacy overloads preserve existing visuals.
 */
public final class UiBlurComponent {
    private UiBlurComponent() {}

    /**
     * Creates a rounded current-target blur using the historical quality scalar. The scalar
     * selects both a pyramid profile and tap offset; it is not a radius. Alpha controls only
     * compositing, and brightness multiplies the filtered RGB. The tint argument is ignored.
     * @see #backdropBlurRect(UiRect, float, UiBackdropRequest.SceneSource, UiBlurSpec, float, UiPaint)
     */
    public static UiDrawOperation blurRect(double x, double y, double w, double h,
                         float radius, float quality, float brightness, float alpha, int ignoredTintRgb) {
        return new UiBlurOperations.BlurRect(x, y, w, h, radius, quality, brightness, alpha, ignoredTintRgb);
    }

    /**
     * Composites a region of prepared blur using the paint's alpha only.
     * The mask is resolved against the unpadded shape bounds. The source must be
     * {@code CAPTURED_SCENE} or {@code CURRENT_TARGET}. This low-level operation accepts
     * a resolved kernel, not an authoring radius; {@code offsetPx} is a tap offset in
     * source-level pixels for Kawase, or sigma in framebuffer pixels for FINE.
     * The shape parameter is independent of the kernel (nonnegative values are corner radii).
     * Neither RGB nor paint opacity changes the blur kernel.
     */
    public static UiDrawOperation blurMaskedRect(UiRect bounds, float radius,
                                                 UiBackdropRequest.SceneSource source,
                                                 UiBlurQuality quality, float offsetPx,
                                                 float brightness, float alpha, UiPaint mask) {
        return new UiBlurOperations.MaskedBlurRect(bounds, radius, source, quality, offsetPx, brightness, alpha, mask);
    }

    /**
     * Creates a current-target backdrop filter with no additional coverage mask.
     * @param bounds unpadded bounds in logical render coordinates
     * @param cornerRadius rounded-rectangle radius in the same coordinates
     * @param spec logical filter specification
     * @return the operation, or null when the filter cannot affect pixels
     * @throws IllegalArgumentException if the geometry is invalid
     */
    public static @Nullable UiDrawOperation backdropBlurRect(UiRect bounds, float cornerRadius, UiBlurSpec spec) {
        return backdropBlurRect(bounds, cornerRadius, UiBackdropRequest.SceneSource.CURRENT_TARGET,
                spec, 1f, null);
    }

    /**
     * Creates an opaque-backdrop filter operation at the selected ordered capture boundary.
     * The authored radius controls sampling; brightness and the combined opacity affect only
     * the final composite. The mask is independent of the kernel and uses only paint alpha.
     * No GPU work or resource acquisition occurs until the operation is encoded and executed.
     *
     * @param bounds unpadded shape bounds in render coordinates
     * @param cornerRadius rounded-rectangle corner radius in render coordinates
     * @param source current accumulated target or separately captured scene
     * @param spec radius in the same logical coordinate space as bounds, brightness and coverage
     * @param inheritedOpacity normalized owner/lifecycle opacity; multiplied once by spec opacity
     * @param mask optional inline solid, unshifted linear or corner paint in the same bounds; RGB ignored
     * @return the draw operation, or null for a disabled/invisible filter or empty geometry
     * @throws IllegalArgumentException if the source, opacity, mask or geometry is not admissible
     */
    public static @Nullable UiDrawOperation backdropBlurRect(UiRect bounds, float cornerRadius,
                                                             UiBackdropRequest.SceneSource source,
                                                             UiBlurSpec spec, float inheritedOpacity,
                                                             @Nullable UiPaint mask) {
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(spec, "spec");
        if (source != UiBackdropRequest.SceneSource.CURRENT_TARGET
                && source != UiBackdropRequest.SceneSource.CAPTURED_SCENE)
            throw new IllegalArgumentException("Backdrop blur requires current target or captured scene");
        if (!Float.isFinite(inheritedOpacity) || inheritedOpacity < 0f || inheritedOpacity > 1f
                || !Float.isFinite(cornerRadius) || cornerRadius < 0f
                || !Float.isFinite(bounds.x()) || !Float.isFinite(bounds.y())
                || !Float.isFinite(bounds.width()) || !Float.isFinite(bounds.height())
                || !Float.isFinite(bounds.x() + bounds.width()) || !Float.isFinite(bounds.y() + bounds.height()))
            throw new IllegalArgumentException("Invalid backdrop geometry or inherited opacity");
        if (mask != null) {
            switch (mask.kind()) {
                case SOLID, CORNER_GRADIENT -> { }
                case LINEAR_GRADIENT -> {
                    if (!Float.isFinite(mask.angleDeg()) || !Float.isFinite(mask.offsetPx())
                            || mask.offsetPx() != 0f)
                        throw new IllegalArgumentException(
                                "Backdrop blur linear mask requires finite unshifted full-domain parameters");
                }
                default -> throw new IllegalArgumentException("Backdrop blur requires an inline alpha mask");
            }
        }
        float alpha = spec.opacity() * inheritedOpacity;
        if (bounds.empty() || !(bounds.x() + bounds.width() > bounds.x())
                || !(bounds.y() + bounds.height() > bounds.y()) || !(alpha > .001f) || spec.radiusPx() == 0f
                || (mask != null && !mask.hasVisibleAlpha())) return null;
        var spatial = spec.spatialFilter();
        if (spatial != null && !spatial.active()) return null;
        return new UiBlurOperations.LogicalBackdropBlurRect(bounds, cornerRadius, source,
                spec.radiusPx(), spec.brightness(), alpha, mask, spatial);
    }

    public static UiDrawOperation blurRects(List<UiRect> regions, float quality, float brightness, float alpha) {
        return new UiBlurOperations.BlurRects(List.copyOf(regions), quality, brightness, alpha);
    }

    public static UiDrawOperation backdropBlurRect(double x, double y, double w, double h,
                                 float radius, float quality, float brightness, float alpha) {
        return backdropBlurRectCorners(x, y, w, h, radius, radius, radius, radius,
                quality, brightness, alpha);
    }

    public static UiDrawOperation backdropBlurRectCorners(double x, double y, double w, double h,
                                        float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                        float quality, float brightness, float alpha) {
        return new UiBlurOperations.BackdropBlurRectCorners(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL, quality, brightness, alpha);
    }

    public static UiDrawOperation blurSquircle(double x, double y, double w, double h,
                             UiSquircleProfile profile,
                             float quality, float brightness, float alpha, int ignoredTintRgb) {
        return new UiBlurOperations.BlurSquircle(x, y, w, h, profile, quality, brightness, alpha, ignoredTintRgb);
    }

    public static UiDrawOperation blurSquircle(double x, double y, double w, double h,
                             float exponent,
                             float quality, float brightness, float alpha, int ignoredTintRgb) {
        return new UiBlurOperations.BlurSquircle2(x, y, w, h, exponent, quality, brightness, alpha, ignoredTintRgb);
    }

    public static UiDrawOperation blurChamferedRect(double x, double y, double w, double h,
                                  double chamfer, float quality, float brightness, float alpha, int ignoredTintRgb) {
        return new UiBlurOperations.BlurChamferedRect(x, y, w, h, chamfer, quality, brightness, alpha, ignoredTintRgb);
    }

    public static UiDrawOperation blurComposite(Consumer<BlurComposite> consumer) {
        return new UiBlurOperations.BlurCompositeCommand(consumer);
    }

    public interface BlurComposite {
        void rect(double x, double y, double w, double h,
                         float quality, float brightness, float alpha, int ignoredTintRgb);

        void roundedRect(double x, double y, double w, double h,
                                float radius, float quality, float brightness, float alpha, int ignoredTintRgb);

        void roundedRectCorners(double x, double y, double w, double h,
                                       float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                       float quality, float brightness, float alpha, int ignoredTintRgb);
    }
}
