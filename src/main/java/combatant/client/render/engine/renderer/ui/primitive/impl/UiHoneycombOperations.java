/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive.impl;

import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiDrawOperation;
import combatant.client.render.engine.ui.material.UiHoneycombMaterialSpec;

public final class UiHoneycombOperations {
    private UiHoneycombOperations() {}

    public record HoneycombArea(double x, double y, double w, double h,
                              float cellRadius, float lineWidth, float effectOpacity,
                              float mouseX, float mouseY, float lightRadius,
                              float originX, float originY, int accentArgb,
                              UiHoneycombMaterialSpec material) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.honeycomb().honeycombArea(x, y, w, h, cellRadius, lineWidth, effectOpacity, mouseX, mouseY, lightRadius, originX, originY, accentArgb, material);
        }
    }

    public record HoneycombAreaCutout(double x, double y, double w, double h,
                                   float cellRadius, float lineWidth, float effectOpacity,
                                   float mouseX, float mouseY, float lightRadius,
                                   float originX, float originY, int accentArgb,
                                   UiHoneycombMaterialSpec material,
                                   float cutoutX, float cutoutY, float cutoutW, float cutoutH, float chamfer) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.honeycomb().honeycombAreaCutout(x, y, w, h, cellRadius, lineWidth, effectOpacity, mouseX, mouseY, lightRadius, originX, originY, accentArgb, material, cutoutX, cutoutY, cutoutW, cutoutH, chamfer);
        }
    }

    public record HoneycombRoundedRect(double x, double y, double w, double h, float cornerRadius,
                                     float cellRadius, float lineWidth, float effectOpacity,
                                     int accentArgb, UiHoneycombMaterialSpec material) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.honeycomb().honeycombRoundedRect(x, y, w, h, cornerRadius, cellRadius, lineWidth, effectOpacity, accentArgb, material);
        }
    }

    public record HoneycombPulse(double viewportWidth, double viewportHeight,
                               float cellRadius, float lineWidth, float effectOpacity,
                               float sourceX, float sourceY, float age, float boundRadius,
                               float originX, float originY, int accentArgb, int coldArgb,
                               UiHoneycombMaterialSpec material,
                               float cutoutX, float cutoutY, float cutoutW, float cutoutH, float chamfer) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.honeycomb().honeycombPulse(viewportWidth, viewportHeight, cellRadius, lineWidth, effectOpacity, sourceX, sourceY, age, boundRadius, originX, originY, accentArgb, coldArgb, material, cutoutX, cutoutY, cutoutW, cutoutH, chamfer);
        }
    }

    public record HoneycombAmbient(double viewportWidth, double viewportHeight,
                                 float cellRadius, float lineWidth, float effectOpacity,
                                 float sourceX, float sourceY, float boundRadius, float phase,
                                 float originX, float originY, int accentArgb, int coldArgb,
                                 UiHoneycombMaterialSpec material,
                                 float cutoutX, float cutoutY, float cutoutW, float cutoutH, float chamfer) implements UiDrawOperation {
        @Override public void encode(UiDrawContext context) {
            context.honeycomb().honeycombAmbient(viewportWidth, viewportHeight, cellRadius, lineWidth, effectOpacity, sourceX, sourceY, boundRadius, phase, originX, originY, accentArgb, coldArgb, material, cutoutX, cutoutY, cutoutW, cutoutH, chamfer);
        }
    }
}
