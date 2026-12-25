/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.ui.primitive.impl.UiHoneycombOperations;
import combatant.client.render.engine.ui.material.UiHoneycombMaterialSpec;

public final class UiHoneycombComponent {
    private UiHoneycombComponent() {}

    public static UiDrawOperation honeycombArea(double x, double y, double w, double h,
                              float cellRadius, float lineWidth, float opacity,
                              float mouseX, float mouseY, float lightRadius,
                              float originX, float originY, int accentArgb,
                              UiHoneycombMaterialSpec material) {
        return new UiHoneycombOperations.HoneycombArea(x, y, w, h, cellRadius, lineWidth, opacity, mouseX, mouseY, lightRadius, originX, originY, accentArgb, material);
    }

    public static UiDrawOperation honeycombAreaCutout(double x, double y, double w, double h,
                                   float cellRadius, float lineWidth, float opacity,
                                   float mouseX, float mouseY, float lightRadius,
                                   float originX, float originY, int accentArgb,
                                   UiHoneycombMaterialSpec material,
                                   float cutoutX, float cutoutY, float cutoutW, float cutoutH, float chamfer) {
        return new UiHoneycombOperations.HoneycombAreaCutout(x, y, w, h, cellRadius, lineWidth, opacity, mouseX, mouseY, lightRadius, originX, originY, accentArgb, material, cutoutX, cutoutY, cutoutW, cutoutH, chamfer);
    }

    public static UiDrawOperation honeycombRoundedRect(double x, double y, double w, double h, float cornerRadius,
                                     float cellRadius, float lineWidth, float opacity,
                                     int accentArgb, UiHoneycombMaterialSpec material) {
        return new UiHoneycombOperations.HoneycombRoundedRect(x, y, w, h, cornerRadius, cellRadius, lineWidth, opacity, accentArgb, material);
    }

    public static UiDrawOperation honeycombPulse(double viewportWidth, double viewportHeight,
                               float cellRadius, float lineWidth, float opacity,
                               float sourceX, float sourceY, float age, float boundRadius,
                               float originX, float originY, int accentArgb, int coldArgb,
                               UiHoneycombMaterialSpec material,
                               float cutoutX, float cutoutY, float cutoutW, float cutoutH, float chamfer) {
        return new UiHoneycombOperations.HoneycombPulse(viewportWidth, viewportHeight, cellRadius, lineWidth, opacity, sourceX, sourceY, age, boundRadius, originX, originY, accentArgb, coldArgb, material, cutoutX, cutoutY, cutoutW, cutoutH, chamfer);
    }

    public static UiDrawOperation honeycombAmbient(double viewportWidth, double viewportHeight,
                                 float cellRadius, float lineWidth, float opacity,
                                 float sourceX, float sourceY, float boundRadius, float phase,
                                 float originX, float originY, int accentArgb, int coldArgb,
                                 UiHoneycombMaterialSpec material,
                                 float cutoutX, float cutoutY, float cutoutW, float cutoutH, float chamfer) {
        return new UiHoneycombOperations.HoneycombAmbient(viewportWidth, viewportHeight, cellRadius, lineWidth, opacity, sourceX, sourceY, boundRadius, phase, originX, originY, accentArgb, coldArgb, material, cutoutX, cutoutY, cutoutW, cutoutH, chamfer);
    }

}
