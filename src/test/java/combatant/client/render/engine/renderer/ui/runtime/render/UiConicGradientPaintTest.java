/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.material.UiGradient;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiPaintKind;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiConicGradientPaintTest {
    private static UiProps props(Map<String, Object> values) {
        return new UiProps(values);
    }

    @Test
    void conicPaintBuildsNativeGradientAndRotatesByHostPhase() {
        UiProps base = props(Map.of(
                "startColor", "#FF112233",
                "midColor", "#FF445566",
                "endColor", "#FF778899",
                "angle", 90f,
                "phase", 0.25f,
                "rotationSeconds", 4f));
        UiPaint paint = UiShapeRenderer.conicGradientPaint(base, 0, 1f, UiRect.of(0, 0, 100, 50), 1f);
        assertEquals(UiPaintKind.VARIABLE_GRADIENT, paint.kind());
        assertNotNull(paint.gradient());
        assertInstanceOf(UiGradient.Conic.class, paint.gradient().domain());
        UiGradient.Conic conic = (UiGradient.Conic) paint.gradient().domain();
        assertEquals(0.5f, conic.centerX(), 1e-6f);
        assertEquals(0.5f, conic.centerY(), 1e-6f);
        assertEquals(225f, conic.startAngleDeg(), 1e-4f, "phase advances one full turn per rotationSeconds");
        var stops = paint.gradient().stops();
        assertEquals(3, stops.count());
        assertEquals(0f, stops.position(0), 1e-6f);
        assertEquals(0.5f, stops.position(1), 1e-6f);
        assertEquals(1f, stops.position(2), 1e-6f);
        assertEquals(0xFF112233, stops.color(0));
        assertEquals(0xFF445566, stops.color(1));
        assertEquals(0xFF778899, stops.color(2));
    }

    @Test
    void conicPaintPulsesAlphaAndReducedMotionFreezesBoth() {
        UiProps pulse = props(Map.of(
                "startColor", "#FF112233", "endColor", "#FF445566",
                "phase", 0.25f, "pulseSeconds", 2f));
        UiPaint pulsing = UiShapeRenderer.conicGradientPaint(pulse, 0, 1f, UiRect.of(0, 0, 40, 40), 1f);
        int alpha = (pulsing.gradient().stops().color(0) >>> 24) & 0xFF;
        assertEquals(191, alpha, 2, "pulse at phase .25 lowers alpha to 0.75");

        UiProps frozen = props(Map.of(
                "startColor", "#FF112233", "midColor", "#FF445566", "endColor", "#FF778899",
                "angle", 90f, "phase", 0.25f, "rotationSeconds", 4f, "pulseSeconds", 2f,
                "reducedMotion", true));
        UiPaint still = UiShapeRenderer.conicGradientPaint(frozen, 0, 1f, UiRect.of(0, 0, 40, 40), 1f);
        UiGradient.Conic stillConic = (UiGradient.Conic) still.gradient().domain();
        assertEquals(90f, stillConic.startAngleDeg(), 1e-4f, "reduced motion keeps authored angle");
        assertEquals(0xFF112233, still.gradient().stops().color(0), "reduced motion keeps full alpha");
    }

    @Test
    void conicPaintSupportsTwoStopsWhenMidColorIsOmitted() {
        UiProps two = props(Map.of("startColor", "#FF000000", "endColor", "#FFFFFFFF",
                "midStop", 0.25f));
        UiPaint paint = UiShapeRenderer.conicGradientPaint(two, 0, 1f, UiRect.of(0, 0, 10, 10), 1f);
        assertEquals(2, paint.gradient().stops().count());
        assertEquals(0xFF000000, paint.gradient().stops().color(0));
        assertEquals(0xFFFFFFFF, paint.gradient().stops().color(1));
    }
}
