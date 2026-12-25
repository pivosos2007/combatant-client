/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiRectEncoder;
import combatant.client.render.engine.ui.geometry.UiShape;
import java.awt.Color;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

public record UiRectComponent(double x, double y, double width, double height,
                              int topLeft, int topRight, int bottomRight, int bottomLeft,
                              double opacity, RenderWarp transform, @Nullable UiShape clip) implements UiRenderComponent {
    public UiRectComponent {
        Objects.requireNonNull(transform, "transform");
        opacity = Double.isFinite(opacity) ? Math.clamp(opacity, 0.0, 1.0) : 0.0;
    }

    public static UiRectComponent fill(double x, double y, double w, double h, int color) {
        return fill(x, y, w, h, color, color, color, color);
    }

    public static UiRectComponent fill(double x, double y, double w, double h, @Nullable Color color) {
        return fill(x, y, w, h, color != null ? color.getRGB() : 0);
    }

    public static UiRectComponent fill(double x, double y, double w, double h,
                                       int topLeft, int topRight, int bottomRight, int bottomLeft) {
        return new UiRectComponent(x, y, w, h, topLeft, topRight, bottomRight, bottomLeft,
                1.0, RenderWarp.IDENTITY, null);
    }

    public UiRectComponent opacity(double value) {
        return new UiRectComponent(x, y, width, height, topLeft, topRight, bottomRight, bottomLeft,
                value, transform, clip);
    }

    public UiRectComponent transform(RenderWarp value) {
        return new UiRectComponent(x, y, width, height, topLeft, topRight, bottomRight, bottomLeft,
                opacity, value, clip);
    }

    public UiRectComponent clip(UiShape value) {
        return new UiRectComponent(x, y, width, height, topLeft, topRight, bottomRight, bottomLeft,
                opacity, transform, value);
    }

    @Override
    public void encode(UiDrawContext context) {
        UiRectEncoder.encode(context, this);
    }
}
