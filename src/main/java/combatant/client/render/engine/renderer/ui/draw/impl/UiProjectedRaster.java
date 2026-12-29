/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw.impl;

import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.ui.geometry.UiRect;

public final class UiProjectedRaster {
    private static final ThreadLocal<RasterScratch> SCRATCH = ThreadLocal.withInitial(RasterScratch::new);

    private UiProjectedRaster() {}

    private static final class RasterScratch {
        private final double[] screen = new double[2];
        private final double[] local = new double[2];
    }

    public static UiRect padded(UiRect bounds, float softness) {
        ViewportContext viewport = ViewportContext.current();
        double pixel = viewport == null ? 1.0 : Math.max(
                viewport.width() / Math.max(1.0, viewport.framebufferWidth()),
                viewport.height() / Math.max(1.0, viewport.framebufferHeight()));
        return padded(bounds, RenderWarpStack.current(), Math.max(0.001, pixel) * 1.5, softness);
    }

    public static UiRect padded(UiRect bounds, RenderWarp warp, double screenPadding, float softness) {
        if (bounds.empty()) return bounds;
        double x = bounds.x(), y = bounds.y(), w = bounds.width(), h = bounds.height();
        double localPadding = Math.max(0.0, softness);
        double left = x - localPadding, top = y - localPadding;
        double right = x + w + localPadding, bottom = y + h + localPadding;
        if (!warp.active()) {
            return UiRect.of(left - screenPadding, top - screenPadding,
                    right - left + 2 * screenPadding, bottom - top + 2 * screenPadding);
        }
        RasterScratch scratch = SCRATCH.get();
        double[] screen = scratch.screen;
        double[] local = scratch.local;
        for (int i = 0; i < 4; i++) {
            warp.map(x + ((i & 1) != 0 ? w + localPadding : -localPadding),
                    y + ((i & 2) != 0 ? h + localPadding : -localPadding), screen);
            for (int corner = 0; corner < 4; corner++) {
                double sx = screen[0] + ((corner & 1) != 0 ? screenPadding : -screenPadding);
                double sy = screen[1] + ((corner & 2) != 0 ? screenPadding : -screenPadding);
                if (!warp.inverse(sx, sy, local) || warp.interpolationInvW(local[0], local[1]) <= 0.0) continue;
                left = Math.min(left, local[0]);
                top = Math.min(top, local[1]);
                right = Math.max(right, local[0]);
                bottom = Math.max(bottom, local[1]);
            }
        }
        for (int i = 0; i < 4; i++) {
            double invW = warp.interpolationInvW((i & 1) != 0 ? right : left, (i & 2) != 0 ? bottom : top);
            if (!Double.isFinite(invW) || invW <= 0.0 || invW > 1000.0) return bounds;
        }
        return UiRect.of(left, top, right - left, bottom - top);
    }

    public static UiRect projected(UiRect bounds) {
        return projected(bounds, RenderWarpStack.current());
    }

    public static UiRect projected(UiRect bounds, RenderWarp warp) {
        if (!warp.active()) return bounds;
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        double[] point = SCRATCH.get().screen;
        for (int i = 0; i < 4; i++) {
            warp.map(bounds.x() + ((i & 1) != 0 ? bounds.width() : 0),
                    bounds.y() + ((i & 2) != 0 ? bounds.height() : 0), point);
            minX = Math.min(minX, point[0]);
            minY = Math.min(minY, point[1]);
            maxX = Math.max(maxX, point[0]);
            maxY = Math.max(maxY, point[1]);
        }
        return UiRect.of(minX, minY, maxX - minX, maxY - minY);
    }

    public static UiRect union(UiRect a, UiRect b) {
        if (a == null) return b;
        float x = Math.min(a.x(), b.x()), y = Math.min(a.y(), b.y());
        return new UiRect(x, y, Math.max(a.x() + a.width(), b.x() + b.width()) - x,
                Math.max(a.y() + a.height(), b.y() + b.height()) - y);
    }
}
