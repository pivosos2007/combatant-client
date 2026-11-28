/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiLineEncoder;
import combatant.client.render.engine.ui.geometry.UiShape;
import java.awt.Color;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

public record UiLineComponent(double x1, double y1, double x2, double y2, int color,
                              double opacity, RenderWarp transform, @Nullable UiShape clip)
        implements UiRenderComponent {
    public UiLineComponent {
        Objects.requireNonNull(transform, "transform");
        opacity = Double.isFinite(opacity) ? Math.clamp(opacity, 0.0, 1.0) : 0.0;
    }
    public static UiLineComponent between(double x1, double y1, double x2, double y2, int color) {
        return new UiLineComponent(x1, y1, x2, y2, color, 1.0, RenderWarp.IDENTITY, null);
    }

    public static UiLineComponent between(double x1, double y1, double x2, double y2, @Nullable Color color) {
        return between(x1, y1, x2, y2, color == null ? 0 : color.getRGB());
    }

    public static UiLineComponent between(double x1, double y1, double x2, double y2, RenderColor color) {
        return between(x1, y1, x2, y2, color.argb());
    }

    public UiLineComponent opacity(double value) {
        return new UiLineComponent(x1, y1, x2, y2, color, value, transform, clip);
    }

    public UiLineComponent transform(RenderWarp value) {
        return new UiLineComponent(x1, y1, x2, y2, color, opacity, value, clip);
    }

    public UiLineComponent clip(UiShape value) {
        return new UiLineComponent(x1, y1, x2, y2, color, opacity, transform, value);
    }

    @Override
    public void encode(UiDrawContext context) {
        UiLineEncoder.encode(context, this);
    }
}
