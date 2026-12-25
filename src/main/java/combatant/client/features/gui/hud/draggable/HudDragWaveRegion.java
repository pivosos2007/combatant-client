/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable;

import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import combatant.client.render.engine.ui.geometry.UiRect;
import org.jetbrains.annotations.Nullable;

/**
 * Projects the dragged-widget wave ring into a conservative target-local scissor.
 * Unknown, non-finite or full-target cases return null to keep the fullscreen pass.
 */
public final class HudDragWaveRegion {
    private static final float WOBBLE_EXTENT = 1.02f;
    private static final double PADDING_PIXELS = 2.0;

    private HudDragWaveRegion() { }

    public static @Nullable NativeDrawScissor resolve(@Nullable UiRect bounds,
                                                       float virtualWidth, float virtualHeight,
                                                       int targetWidth, int targetHeight,
                                                       float phase, float footprint, float thickness) {
        if (bounds == null || targetWidth <= 0 || targetHeight <= 0
                || !(virtualWidth > 0f) || !(virtualHeight > 0f)
                || !Float.isFinite(virtualWidth) || !Float.isFinite(virtualHeight)) {
            return null;
        }
        if (!Float.isFinite(bounds.x()) || !Float.isFinite(bounds.y())
                || !Float.isFinite(bounds.width()) || !Float.isFinite(bounds.height())
                || !(bounds.width() > 0f) || !(bounds.height() > 0f)
                || !Float.isFinite(phase) || phase < 0f || phase > 1f
                || !Float.isFinite(footprint) || footprint < 0f
                || !Float.isFinite(thickness) || thickness < 0f) {
            return null;
        }
        double centerX = ((double) bounds.x() + (double) bounds.width() * 0.5) / virtualWidth * targetWidth;
        double centerY = ((double) bounds.y() + (double) bounds.height() * 0.5) / virtualHeight * targetHeight;
        double radius = (double) phase * (footprint + 0.1);
        double outerUnits = radius * WOBBLE_EXTENT + thickness;
        double extent = outerUnits * targetHeight;
        double left = Math.max(0.0, Math.min(targetWidth, Math.floor(centerX - extent - PADDING_PIXELS)));
        double top = Math.max(0.0, Math.min(targetHeight, Math.floor(centerY - extent - PADDING_PIXELS)));
        double right = Math.max(0.0, Math.min(targetWidth, Math.ceil(centerX + extent + PADDING_PIXELS)));
        double bottom = Math.max(0.0, Math.min(targetHeight, Math.ceil(centerY + extent + PADDING_PIXELS)));
        if (!Double.isFinite(left) || !Double.isFinite(top)
                || !Double.isFinite(right) || !Double.isFinite(bottom)) {
            return null;
        }
        if (!(right > left) || !(bottom > top)) {
            return new NativeDrawScissor(0, 0, 0, 0);
        }
        int x = (int) left;
        int y = (int) top;
        int width = (int) (right - left);
        int height = (int) (bottom - top);
        if (x == 0 && y == 0 && width == targetWidth && height == targetHeight) return null;
        return new NativeDrawScissor(x, y, width, height);
    }
}
