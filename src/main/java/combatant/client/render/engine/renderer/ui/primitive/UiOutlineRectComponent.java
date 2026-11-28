/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiLineEncoder;
import combatant.client.render.engine.ui.geometry.UiShape;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

public record UiOutlineRectComponent(double x, double y, double width, double height, int color,
                                     double opacity, RenderWarp transform, @Nullable UiShape clip)
        implements UiRenderComponent {
    public UiOutlineRectComponent {
        Objects.requireNonNull(transform, "transform");
        opacity = Double.isFinite(opacity) ? Math.clamp(opacity, 0.0, 1.0) : 0.0;
    }
    public static UiOutlineRectComponent of(double x, double y, double width, double height, int color) {
        return new UiOutlineRectComponent(x, y, width, height, color, 1.0, RenderWarp.IDENTITY, null);
    }

    public UiOutlineRectComponent opacity(double value) {
        return new UiOutlineRectComponent(x, y, width, height, color, value, transform, clip);
    }

    public UiOutlineRectComponent transform(RenderWarp value) {
        return new UiOutlineRectComponent(x, y, width, height, color, opacity, value, clip);
    }

    public UiOutlineRectComponent clip(UiShape value) {
        return new UiOutlineRectComponent(x, y, width, height, color, opacity, transform, value);
    }

    @Override
    public void encode(UiDrawContext context) {
        UiLineEncoder.encode(context, this);
    }
}
