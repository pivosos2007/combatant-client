/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import combatant.client.render.engine.renderer.ui.DrawBatch;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.ui.material.UiHoneycombMaterialSpec;
import combatant.client.render.engine.uniform.MeshBuilder;

public final class UiHoneycombEncoder {
    private final UiDrawContext context;


    public UiHoneycombEncoder(UiDrawContext context) {
        this.context = context;
    }

    private record Corners(int topLeft, int topRight, int bottomRight, int bottomLeft) {
        static Corners uniform(int argb) { return new Corners(argb, argb, argb, argb); }
    }

    private double drawOpacity() {
        return context.effectiveOpacity();
    }

    public void honeycombArea(double x, double y, double w, double h,
                              float cellRadius, float lineWidth, float opacity,
                              float mouseX, float mouseY, float lightRadius,
                              float originX, float originY, int accentArgb,
                              UiHoneycombMaterialSpec material) {
        drawHoneycomb(x, y, w, h, cellRadius, lineWidth, opacity, mouseX, mouseY,
                lightRadius, originX, originY, Corners.uniform(accentArgb), Corners.uniform(accentArgb), material,
                0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f);
    }

    public void honeycombAreaCutout(double x, double y, double w, double h,
                                   float cellRadius, float lineWidth, float opacity,
                                   float mouseX, float mouseY, float lightRadius,
                                   float originX, float originY, int accentArgb,
                                   UiHoneycombMaterialSpec material,
                                   float cutoutX, float cutoutY, float cutoutW, float cutoutH, float chamfer) {
        drawHoneycomb(x, y, w, h, cellRadius, lineWidth, opacity, mouseX, mouseY,
                lightRadius, originX, originY, Corners.uniform(accentArgb), Corners.uniform(accentArgb), material,
                cutoutX, cutoutY, cutoutW, cutoutH, chamfer, 2f, 0f, 0f, 0f, 0f);
    }

    public void honeycombRoundedRect(double x, double y, double w, double h, float cornerRadius,
                                     float cellRadius, float lineWidth, float opacity,
                                     int accentArgb, UiHoneycombMaterialSpec material) {
        honeycombRoundedRect(x, y, w, h, cornerRadius, cellRadius, lineWidth, opacity,
                accentArgb, accentArgb, accentArgb, accentArgb, material);
    }

    /** Uses one paint color per corner in the quad's top-left, top-right, bottom-right, bottom-left order. */
    public void honeycombRoundedRect(double x, double y, double w, double h, float cornerRadius,
                                     float cellRadius, float lineWidth, float opacity,
                                     int topLeftArgb, int topRightArgb, int bottomRightArgb, int bottomLeftArgb,
                                     UiHoneycombMaterialSpec material) {
        Corners corners = new Corners(topLeftArgb, topRightArgb, bottomRightArgb, bottomLeftArgb);
        drawHoneycomb(x, y, w, h, cellRadius, lineWidth, opacity, -100000f, -100000f,
                0f, (float)x, (float)y, corners, corners, material,
                (float)x, (float)y, (float)w, (float)h, cornerRadius, 1f, 0f, 0f, 0f, 2f);
    }

    public void honeycombPulse(double viewportWidth, double viewportHeight,
                               float cellRadius, float lineWidth, float opacity,
                               float sourceX, float sourceY, float age, float boundRadius,
                               float originX, float originY, int accentArgb, int coldArgb,
                               UiHoneycombMaterialSpec material,
                               float cutoutX, float cutoutY, float cutoutW, float cutoutH, float chamfer) {
        double x = Math.max(0.0, sourceX - boundRadius);
        double y = Math.max(0.0, sourceY - boundRadius);
        double right = Math.min(viewportWidth, sourceX + boundRadius);
        double bottom = Math.min(viewportHeight, sourceY + boundRadius);
        if (right <= x || bottom <= y) return;
        float maskMode = cutoutW > 0f && cutoutH > 0f ? 2f : 0f;
        drawHoneycomb(x, y, right - x, bottom - y,
                cellRadius, lineWidth, opacity, sourceX, sourceY, boundRadius,
                originX, originY, Corners.uniform(accentArgb), Corners.uniform(coldArgb), material,
                cutoutX, cutoutY, cutoutW, cutoutH, chamfer, maskMode,
                sourceX, sourceY, age, 1f);
    }

    public void honeycombAmbient(double viewportWidth, double viewportHeight,
                                 float cellRadius, float lineWidth, float opacity,
                                 float sourceX, float sourceY, float boundRadius, float phase,
                                 float originX, float originY, int accentArgb, int coldArgb,
                                 UiHoneycombMaterialSpec material,
                                 float cutoutX, float cutoutY, float cutoutW, float cutoutH, float chamfer) {
        double x = Math.max(0.0, sourceX - boundRadius);
        double y = Math.max(0.0, sourceY - boundRadius);
        double right = Math.min(viewportWidth, sourceX + boundRadius);
        double bottom = Math.min(viewportHeight, sourceY + boundRadius);
        if (right <= x || bottom <= y) return;
        float maskMode = cutoutW > 0f && cutoutH > 0f ? 2f : 0f;
        drawHoneycomb(x, y, right - x, bottom - y,
                cellRadius, lineWidth, opacity, sourceX, sourceY, boundRadius,
                originX, originY, Corners.uniform(accentArgb), Corners.uniform(coldArgb), material,
                cutoutX, cutoutY, cutoutW, cutoutH, chamfer, maskMode,
                sourceX, sourceY, phase, 2f);
    }

    private void drawHoneycomb(double x, double y, double w, double h,
                               float cellRadius, float lineWidth, float opacity,
                               float mouseX, float mouseY, float lightRadius,
                               float originX, float originY, Corners hot, Corners cold,
                               UiHoneycombMaterialSpec material,
                               float maskX, float maskY, float maskW, float maskH,
                               float maskRadius, float maskMode,
                               float pulseX, float pulseY, float pulseAge, float pulseMode) {
        if (w <= 0.0 || h <= 0.0 || cellRadius <= 0f || opacity <= 0.001f) return;
        UiHoneycombMaterialSpec spec = material != null ? material : UiHoneycombMaterialSpec.HEX_PATH;
        boolean auto = context.beginAutoBatch();
        DrawBatch batch = context.batches().getOrCreate(UiBatchDescriptors.HONEYCOMB, null, null);
        if (batch == null) {
            context.endAutoBatch(auto);
            return;
        }
        MeshBuilder mesh = batch.mesh;
        mesh.alpha = drawOpacity();
        mesh.ensureQuadCapacity();
        float time = (float) ((System.nanoTime() / 1000000000.0) % 4096.0);
        int i1 = honeycombVertex(mesh, x, y, hot.topLeft(), cold.topLeft(), x, y, w, h, cellRadius,
                lineWidth, opacity, time, mouseX, mouseY, lightRadius, originX, originY,
                maskX, maskY, maskW, maskH, maskRadius, maskMode,
                pulseX, pulseY, pulseAge, pulseMode, spec);
        int i2 = honeycombVertex(mesh, x, y + h, hot.bottomLeft(), cold.bottomLeft(), x, y, w, h, cellRadius,
                lineWidth, opacity, time, mouseX, mouseY, lightRadius, originX, originY,
                maskX, maskY, maskW, maskH, maskRadius, maskMode,
                pulseX, pulseY, pulseAge, pulseMode, spec);
        int i3 = honeycombVertex(mesh, x + w, y + h, hot.bottomRight(), cold.bottomRight(), x, y, w, h, cellRadius,
                lineWidth, opacity, time, mouseX, mouseY, lightRadius, originX, originY,
                maskX, maskY, maskW, maskH, maskRadius, maskMode,
                pulseX, pulseY, pulseAge, pulseMode, spec);
        int i4 = honeycombVertex(mesh, x + w, y, hot.topRight(), cold.topRight(), x, y, w, h, cellRadius,
                lineWidth, opacity, time, mouseX, mouseY, lightRadius, originX, originY,
                maskX, maskY, maskW, maskH, maskRadius, maskMode,
                pulseX, pulseY, pulseAge, pulseMode, spec);
        mesh.quad(i1, i2, i3, i4);
        context.endAutoBatch(auto);
    }

    private static int honeycombVertex(MeshBuilder mesh, double px, double py,
                                      int argb, int coldArgb,
                                      double x, double y, double w, double h,
                                      float radius, float lineWidth, float opacity, float time,
                                      float mouseX, float mouseY, float lightRadius,
                                      float originX, float originY,
                                      float maskX, float maskY, float maskW, float maskH,
                                      float maskRadius, float maskMode,
                                      float pulseX, float pulseY, float pulseAge, float pulseMode,
                                      UiHoneycombMaterialSpec spec) {
        int a = (argb >>> 24) & 255;
        int r = (argb >>> 16) & 255;
        int g = (argb >>> 8) & 255;
        int b = argb & 255;
        int cr = (coldArgb >>> 16) & 255;
        int cg = (coldArgb >>> 8) & 255;
        int cb = coldArgb & 255;
        return mesh.vec2(px, py).local2(px, py).color(r, g, b, a)
                .vec4((float)x, (float)y, (float)w, (float)h)
                .vec4(radius, lineWidth, opacity, time)
                .vec4(mouseX, mouseY, lightRadius, spec.subsurface())
                .vec4(pulseX, pulseY, pulseAge, pulseMode)
                .vec4(originX, originY, maskRadius, maskMode)
                .vec4(maskX, maskY, maskW, maskH)
                .vec4(spec.lineOpacity(), spec.emission(), spec.glow(), spec.motionSpeed())
                .vec4(cr / 255f, cg / 255f, cb / 255f, spec.gloss())
                .next();
    }
}
