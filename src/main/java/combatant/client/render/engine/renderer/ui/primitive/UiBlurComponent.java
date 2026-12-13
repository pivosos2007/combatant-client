/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.renderer.ui.primitive.impl.UiBlurOperations;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiSquircleProfile;
import combatant.client.render.engine.ui.material.UiPaint;
import java.util.List;
import java.util.function.Consumer;

public final class UiBlurComponent {
    private UiBlurComponent() {}

    public static UiDrawOperation blurRect(double x, double y, double w, double h,
                         float radius, float quality, float brightness, float alpha, int ignoredTintRgb) {
        return new UiBlurOperations.BlurRect(x, y, w, h, radius, quality, brightness, alpha, ignoredTintRgb);
    }

    /**
     * Composites a region of prepared blur using the paint's alpha only.
     * The mask is resolved against the unpadded shape bounds. The source must be
     * CAPTURED_SCENE or CURRENT_TARGET; neither RGB nor paint opacity changes the blur kernel.
     */
    public static UiDrawOperation blurMaskedRect(UiRect bounds, float radius,
                                                 UiBackdropRequest.SceneSource source,
                                                 UiBlurQuality quality, float offsetPx,
                                                 float brightness, float alpha, UiPaint mask) {
        return new UiBlurOperations.MaskedBlurRect(bounds, radius, source, quality, offsetPx, brightness, alpha, mask);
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
