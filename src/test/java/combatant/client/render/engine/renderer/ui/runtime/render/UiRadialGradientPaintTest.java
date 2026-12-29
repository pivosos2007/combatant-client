/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.ui.material.UiGradient;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiPaintKind;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiRadialGradientPaintTest {
    @Test
    void radialPaintBuildsSharedStopsAndAppliesContextAlpha() {
        UiProps props = new UiProps(Map.of(
                "gradientColors", List.of("#FFFF0000", "#FF00FF00", "#FF0000FF"),
                "gradientPositions", List.of(0f, 0.55f, 1f),
                "centerX", 1.9f,
                "centerY", 0.5f,
                "radiusX", 3.4f,
                "radiusY", 1.5f));
        UiPaint paint = UiShapeRenderer.radialGradientPaint(props, 0, 0.5f);
        assertEquals(UiPaintKind.VARIABLE_GRADIENT, paint.kind());
        assertNotNull(paint.gradient());
        UiGradient.Radial radial = assertInstanceOf(UiGradient.Radial.class, paint.gradient().domain());
        assertEquals(1.9f, radial.centerX(), 1e-6f);
        assertEquals(0.5f, radial.centerY(), 1e-6f);
        assertEquals(3.4f, radial.radiusX(), 1e-6f);
        assertEquals(1.5f, radial.radiusY(), 1e-6f);
        var stops = paint.gradient().stops();
        assertEquals(3, stops.count());
        assertEquals(0f, stops.position(0), 1e-6f);
        assertEquals(0.55f, stops.position(1), 1e-6f);
        assertEquals(1f, stops.position(2), 1e-6f);
        assertEquals(0x80FF0000, stops.color(0));
        assertEquals(0x8000FF00, stops.color(1));
        assertEquals(0x800000FF, stops.color(2));
    }

    @Test
    void radialPaintFallsBackToTwoStopOrSolidWithoutStops() {
        UiPaint two = UiShapeRenderer.radialGradientPaint(new UiProps(Map.of(
                "startColor", "#FF102030", "endColor", "#FF405060")), 0, 1f);
        assertEquals(2, two.gradient().stops().count());
        assertEquals(0xFF102030, two.gradient().stops().color(0));
        assertEquals(0xFF405060, two.gradient().stops().color(1));

        UiPaint solid = UiShapeRenderer.radialGradientPaint(UiProps.EMPTY, 0xFF123456, 1f);
        assertEquals(UiPaintKind.SOLID, solid.kind());
        assertEquals(0xFF123456, solid.solidColor());
    }
}
