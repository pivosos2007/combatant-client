/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.material.UiShadowSpec;

import java.util.Objects;

/** Analytic shadow of a box, circle or squircle; separate from additive glow. */
public final class UiShadowComponent {
    private UiShadowComponent() {}

    public static UiDrawOperation roundedRect(double x, double y, double width, double height,
                                               float cornerRadius, UiShadowSpec spec, int argb) {
        return new Shadow(x, y, width, height, cornerRadius, false, spec, argb);
    }

    public static UiDrawOperation circle(double centerX, double centerY, double radius,
                                          UiShadowSpec spec, int argb) {
        return roundedRect(centerX - radius, centerY - radius, radius * 2.0, radius * 2.0,
                (float) radius, spec, argb);
    }

    public static UiDrawOperation squircle(double x, double y, double width, double height,
                                            float exponent, UiShadowSpec spec, int argb) {
        return new Shadow(x, y, width, height, exponent, true, spec, argb);
    }

    private record Shadow(double x, double y, double width, double height, float profile,
                          boolean squircle, UiShadowSpec spec, int argb) implements UiDrawOperation {
        private Shadow {
            Objects.requireNonNull(spec, "spec");
        }

        @Override public void encode(UiDrawContext context) {
            if (!(width > 0.0) || !(height > 0.0) || !Float.isFinite(profile)
                    || !Float.isFinite((float) x) || !Float.isFinite((float) y)
                    || !Float.isFinite((float) width) || !Float.isFinite((float) height)) return;
            float shape = squircle ? -UiBoxShape.squircle(x, y, width, height, profile).squircleExponent()
                    : (float) Math.min(Math.max(0f, profile), Math.min(width, height) * 0.5);
            context.glow().shadow(x, y, width, height, shape, spec, argb);
        }
    }
}
