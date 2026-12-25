/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.mainmenu;

import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiQuadStreamComponent;
import java.util.ArrayList;
import java.util.List;

final class MainMenuShowroomScene {
    private static final int COLUMNS = 28, ROWS = 24;
    private static final float HEX_RADIUS = .19f;
    private static final float SQRT_3 = 1.7320508f;
    private final float x, y, w, h, stepX, stepY;
    private final float left, top;
    private final int[] studioColors = new int[(COLUMNS + 1) * (ROWS + 1)];
    private final int[] studioFrame = new int[studioColors.length];
    private final int[] spillFrame = new int[studioColors.length];
    private final float[] spill = new float[studioColors.length];
    private final List<Edge> floor = new ArrayList<>();
    private final float unit;

    MainMenuShowroomScene(MainMenuShowroomLayout layout, float viewportWidth, float viewportHeight) {
        x = layout.heroX(); y = layout.heroY(); w = layout.heroWidth(); h = layout.heroHeight();
        unit = layout.unit();
        left = Math.max(0, x - w * .20f);
        top = Math.max(0, y - h * .23f);
        stepX = (Math.min(viewportWidth, x + w * 1.20f) - left) / COLUMNS;
        stepY = (Math.min(viewportHeight, y + h * 1.28f) - top) / ROWS;
        for (int j = 0; j <= ROWS; j++) {
            for (int i = 0; i <= COLUMNS; i++) {
                int index = index(i, j);
                float u = (left + stepX * i - x) / w;
                float v = (top + stepY * j - y) / h;
                studioColors[index] = studioColor(u, v);
                spill[index] = spillWeight(u, v);
            }
        }
        buildFloor();
    }

    void render(UiDrawContext commands, float opacity, int accent, float emission) {
        for (int i = 0; i < studioColors.length; i++) {
            studioFrame[i] = scaleAlpha(studioColors[i], opacity);
            spillFrame[i] = argb(0xB52336, opacity * emission * spill[i] * .42f);
        }
        commands.submit(UiQuadStreamComponent.quadBatch(batch -> {
            field(batch, studioFrame);
            int floorColor = mix(0x63717F, accent, .19f);
            for (Edge edge : floor) edge.draw(batch, floorColor, opacity, emission);
            field(batch, spillFrame);
        }));
    }

    private void field(UiQuadStreamComponent.QuadBatch batch, int[] colors) {
        for (int j = 0; j < ROWS; j++) {
            for (int i = 0; i < COLUMNS; i++) {
                int a = colors[index(i, j)], b = colors[index(i + 1, j)];
                int c = colors[index(i + 1, j + 1)], d = colors[index(i, j + 1)];
                if (((a | b | c | d) >>> 24) == 0) continue;
                batch.quad(left + i * stepX, top + j * stepY, stepX, stepY, a, b, c, d);
            }
        }
    }

    private static int index(int i, int j) { return j * (COLUMNS + 1) + i; }

    static int studioColor(float u, float v) {
        float backdrop = pool(u, v, .50f, .52f, .70f, .75f);
        float ground = pool(u, v, .53f, .92f, .67f, .36f);
        float envelope = 1f - (1f - backdrop) * (1f - ground * .88f);
        float key = pool(u, v, .32f, .26f, .53f, .48f);
        float floorLight = pool(u, v, .53f, .91f, .51f, .27f);
        float contact = pool(u, v, .53f, .85f, .34f, .13f);
        int color = mix(0x0A0D13, 0x343E4D, key * .94f);
        color = mix(color, 0x303944, floorLight * .76f);
        color = mix(color, 0x080A0E, contact * .83f);
        return argb(color, envelope * .95f);
    }

    static float spillWeight(float u, float v) {
        return .74f * pool(u, v, .73f, .32f, .36f, .34f)
                + .35f * pool(u, v, .69f, .88f, .32f, .19f);
    }

    static float pool(float u, float v, float cx, float cy, float rx, float ry) {
        float dx = (u - cx) / rx, dy = (v - cy) / ry;
        float t = Math.max(0f, 1f - dx * dx - dy * dy);
        return t * t * (3f - 2f * t);
    }

    private void buildFloor() {
        // Three directed edges per cell cover a hex tiling without double-blending shared edges.
        for (int row = 0; row <= 12; row++) {
            float depth = .28f + row * HEX_RADIUS * 1.5f;
            for (int col = -8; col <= 8; col++) {
                float lateral = SQRT_3 * HEX_RADIUS * (col + (row & 1) * .5f);
                for (int side = 0; side < 3; side++) {
                    double a = Math.PI * (side / 3.0 - .5), b = a + Math.PI / 3;
                    Point p = project(lateral + HEX_RADIUS * (float)Math.cos(a), depth + HEX_RADIUS * (float)Math.sin(a));
                    Point q = project(lateral + HEX_RADIUS * (float)Math.cos(b), depth + HEX_RADIUS * (float)Math.sin(b));
                    if (p.alpha + q.alpha > .004f) floor.add(new Edge(p, q));
                }
            }
        }
    }

    private Point project(float lateral, float depth) {
        float perspective = 1f / (1f + .68f * depth);
        float u = .53f + .48f * lateral * perspective;
        float v = 1.12f - .55f * depth * perspective;
        float near = Math.max(0f, Math.min(1f, (depth - .10f) / .55f));
        float fade = pool(u, v, .53f, .94f, .58f, .24f) * near * near * (3f - 2f * near);
        float contact = pool(u, v, .53f, .85f, .34f, .13f);
        float red = pool(u, v, .69f, .88f, .32f, .19f);
        return new Point(x + w * u, y + h * v, Math.max(.55f, 1.5f * unit * perspective),
                fade * (1f - .76f * contact) * .30f, red);
    }

    private record Point(float x, float y, float width, float alpha, float red) {}

    private record Edge(Point a, Point b) {
        void draw(UiQuadStreamComponent.QuadBatch batch, int rgb, float opacity, float emission) {
            float dx = b.x - a.x, dy = b.y - a.y;
            float length = (float)Math.hypot(dx, dy);
            if (length < .001f) return;
            float nx = -dy / length, ny = dx / length;
            int ca = argb(mix(rgb, 0xC63848, a.red * emission * .8f), a.alpha * opacity);
            int cb = argb(mix(rgb, 0xC63848, b.red * emission * .8f), b.alpha * opacity);
            int za = ca & 0xFFFFFF, zb = cb & 0xFFFFFF;
            // Two linear coverage ramps meet at the centerline; no hard rasterized line edges.
            batch.quad(a.x + nx * a.width, a.y + ny * a.width, za, b.x + nx * b.width, b.y + ny * b.width, zb,
                    b.x, b.y, cb, a.x, a.y, ca);
            batch.quad(a.x, a.y, ca, b.x, b.y, cb,
                    b.x - nx * b.width, b.y - ny * b.width, zb, a.x - nx * a.width, a.y - ny * a.width, za);
        }
    }

    private static int scaleAlpha(int argb, float opacity) { return argb(argb, (argb >>> 24) / 255f * opacity); }
    private static int argb(int rgb, float alpha) {
        return (Math.round(Math.max(0f, Math.min(1f, alpha)) * 255f) << 24) | (rgb & 0xFFFFFF);
    }
    private static int mix(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int r = Math.round(((a >> 16) & 255) * (1f - t) + ((b >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * (1f - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1f - t) + (b & 255) * t);
        return (r << 16) | (g << 8) | bl;
    }
}
