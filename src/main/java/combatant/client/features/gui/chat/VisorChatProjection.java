/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import combatant.client.features.gui.hud.draggable.impl.BetterChat;
import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.helpers.ClipFunction;
import combatant.client.render.helpers.ScissorFunction;

record VisorChatProjection(RenderWarp warp, UiRect logicalBounds, UiRect projectedBounds) {
    static VisorChatProjection identity() {
        UiRect empty = new UiRect(0, 0, 0, 0);
        return new VisorChatProjection(RenderWarp.IDENTITY, empty, empty);
    }

    static VisorChatProjection create(BetterChat settings, float open, float x, float y,
                                      float width, float height, float screenWidth, float screenHeight) {
        float amount = settings.perspectiveEnabled() ? 1f - open * 0.38f : 0f;
        return create(x, y, width, height, screenWidth, screenHeight,
                settings.visorYaw() * amount, settings.visorPitch() * amount,
                settings.visorRoll() * amount, settings.perspectiveStrength(),
                settings.perspectiveEnabled() ? settings.visorScale() : 1f);
    }

    static VisorChatProjection create(float x, float y, float width, float height,
                                      float screenWidth, float screenHeight, float yaw, float pitch,
                                      float roll, float strength, float scale) {
        UiRect logical = new UiRect(x, y, width, height);
        if (width <= 0f || height <= 0f) return identity();
        RenderWarp initial = RenderWarp.perspective(x, y, width, height, yaw, pitch, roll, 2.4f, strength, scale);
        double[] points = corners(initial, x, y, width, height);
        UiRect b = bounds(points);
        float availableW = Math.max(1f, screenWidth - 12f);
        float availableH = Math.max(1f, screenHeight - 12f);
        float fit = Math.min(1f, Math.min(availableW / Math.max(1f, b.width()), availableH / Math.max(1f, b.height())));
        float dx = Math.max(6f, Math.min(x, screenWidth - 6f - b.width() * fit));
        float dy = Math.max(6f, Math.min(y, screenHeight - 6f - b.height() * fit));
        for (int i = 0; i < 8; i += 2) {
            points[i] = dx + (points[i] - b.x()) * fit;
            points[i + 1] = dy + (points[i + 1] - b.y()) * fit;
        }
        RenderWarp result = RenderWarp.corners(x, y, width, height,
                (float) (points[0] - x), (float) (points[1] - y),
                (float) (points[2] - x - width), (float) (points[3] - y),
                (float) (points[4] - x - width), (float) (points[5] - y - height),
                (float) (points[6] - x), (float) (points[7] - y - height));
        if (!initial.active() && fit == 1f && dx == b.x() && dy == b.y()) result = RenderWarp.IDENTITY;
        return new VisorChatProjection(result, logical, bounds(points));
    }

    static double[] corners(RenderWarp warp, float x, float y, float w, float h) {
        double[] xy = new double[2];
        double[] p = new double[8];
        for (int i = 0; i < 4; i++) {
            warp.map(x + (i == 1 || i == 2 ? w : 0), y + (i >= 2 ? h : 0), xy);
            p[2 * i] = xy[0];
            p[2 * i + 1] = xy[1];
        }
        return p;
    }

    static UiRect bounds(double[] p) {
        double minX = p[0], maxX = p[0], minY = p[1], maxY = p[1];
        for (int i = 2; i < p.length; i += 2) {
            minX = Math.min(minX, p[i]); maxX = Math.max(maxX, p[i]);
            minY = Math.min(minY, p[i + 1]); maxY = Math.max(maxY, p[i + 1]);
        }
        return new UiRect((float) minX, (float) minY, (float) (maxX - minX), (float) (maxY - minY));
    }

    static Clip clip(float x, float y, float w, float h) {
        RenderWarp warp = RenderWarpStack.current();
        double[] p = corners(warp, x, y, w, h);
        UiRect b = bounds(p);
        boolean scissor = false;
        boolean shape;
        try (var ignored = RenderWarpStack.push(RenderWarp.IDENTITY)) {
            // The bounds are already projected; projecting them again under the active warp
            // would shift the scissor right and cut off the leading characters of clipped text.
            scissor = ScissorFunction.pushRaw(b.x() - 1f, b.y() - 1f, b.width() + 2f, b.height() + 2f);
            UiShape geometry = warp.active() ? UiShape.polyline(p, 4, true) : UiShape.rect(x, y, w, h);
            shape = ClipFunction.pushAnalyticRequired(geometry);
            if (!shape) shape = ClipFunction.push(geometry);
        } catch (RuntimeException | Error e) {
            if (scissor) ScissorFunction.pop();
            throw e;
        }
        return new Clip(scissor, shape);
    }

    record Clip(boolean scissor, boolean shape) implements AutoCloseable {
        @Override public void close() {
            try (var ignored = RenderWarpStack.push(RenderWarp.IDENTITY)) {
                if (shape) ClipFunction.pop();
            } finally {
                if (scissor) ScissorFunction.pop();
            }
        }
    }
}
