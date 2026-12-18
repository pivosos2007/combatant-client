/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive.impl;

import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.renderer.ui.draw.UiBlurKernel;
import combatant.client.render.engine.renderer.ui.primitive.UiBlurComponent.BlurComposite;
import combatant.client.render.engine.renderer.ui.primitive.UiDrawOperation;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.effect.UiContentBlur;
import org.jetbrains.annotations.Nullable;
import combatant.client.render.engine.ui.geometry.UiSquircleProfile;
import combatant.client.render.engine.ui.material.UiPaint;
import java.util.List;
import java.util.function.Consumer;

public final class UiBlurOperations {
    private UiBlurOperations() {}

    public record BlurRect(double x, double y, double w, double h,
                         float radius, float quality, float brightness, float alpha, int ignoredTintRgb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.blur().blurRect(x, y, w, h, radius, quality, brightness, alpha, ignoredTintRgb);
        }
    }

    public record MaskedBlurRect(UiRect bounds, float radius, UiBackdropRequest.SceneSource source,
                                 UiBlurQuality quality, float offsetPx, float brightness, float alpha,
                                 UiPaint mask) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.blur().blurMaskedRect(bounds, radius, source, quality, offsetPx, brightness, alpha, mask);
        }
    }

    /**
     * Typed backdrop command before physical kernel selection. Geometry, mask and radius use
     * the same logical render space. Encoding occurs under the recording viewport, before the
     * batch freezes the resolved profile and physical sampling parameter for deferred replay.
     * No capture or texture ownership is transferred by this record.
     *
     * @param bounds unpadded render bounds
     * @param radius geometry corner radius in logical render units
     * @param source admitted backdrop source
     * @param renderRadius filter sigma in transformed logical units
     * @param brightness display-RGB multiplier
     * @param alpha combined filter and owner coverage
     * @param mask optional inline alpha paint, relative to bounds
     * @param spatial optional immutable spatial filter in logical render space
     */
    public record LogicalBackdropBlurRect(UiRect bounds, float radius, UiBackdropRequest.SceneSource source,
                                          float renderRadius, float brightness, float alpha,
                                          UiPaint mask, @Nullable UiContentBlur spatial) implements UiDrawOperation {
        public LogicalBackdropBlurRect(UiRect bounds, float radius, UiBackdropRequest.SceneSource source,
                                      float renderRadius, float brightness, float alpha, UiPaint mask) {
            this(bounds, radius, source, renderRadius, brightness, alpha, mask, null);
        }

        @Override public void encode(UiDrawContext context) {
            if (spatial != null) {
                if (spatial.active()) context.blur().blurSpatialMaskedRect(bounds, radius, source,
                        spatial, brightness, alpha, mask);
                return;
            }
            ViewportContext viewport = ViewportContext.current();
            var kernel = UiBlurKernel.resolve(renderRadius, viewport.width(), viewport.height(),
                    viewport.framebufferWidth(), viewport.framebufferHeight());
            if (kernel.enabled()) context.blur().blurMaskedRect(bounds, radius, source,
                    kernel.quality(), kernel.offsetPx(), brightness, alpha, mask);
        }
    }

    public record BlurRects(List<UiRect> regions, float quality, float brightness, float alpha) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.blur().blurRects(regions, quality, brightness, alpha);
        }
    }

    public record BackdropBlurRectCorners(double x, double y, double w, double h,
                                        float radiusTL, float radiusTR, float radiusBR, float radiusBL,
                                        float quality, float brightness, float alpha) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.blur().backdropBlurRectCorners(x, y, w, h, radiusTL, radiusTR, radiusBR, radiusBL, quality, brightness, alpha);
        }
    }

    public record BlurSquircle(double x, double y, double w, double h,
                             UiSquircleProfile profile,
                             float quality, float brightness, float alpha, int ignoredTintRgb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.blur().blurSquircle(x, y, w, h, profile, quality, brightness, alpha, ignoredTintRgb);
        }
    }

    public record BlurSquircle2(double x, double y, double w, double h,
                             float exponent,
                             float quality, float brightness, float alpha, int ignoredTintRgb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.blur().blurSquircle(x, y, w, h, exponent, quality, brightness, alpha, ignoredTintRgb);
        }
    }

    public record BlurChamferedRect(double x, double y, double w, double h,
                                  double chamfer, float quality, float brightness, float alpha, int ignoredTintRgb) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.blur().blurChamferedRect(x, y, w, h, chamfer, quality, brightness, alpha, ignoredTintRgb);
        }
    }

    public record BlurCompositeCommand(Consumer<BlurComposite> consumer) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.blur().blurComposite(consumer);
        }
    }
}
