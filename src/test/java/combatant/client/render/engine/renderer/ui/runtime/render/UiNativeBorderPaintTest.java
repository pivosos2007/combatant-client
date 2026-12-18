/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.primitive.UiPaintComponent;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.ui.geometry.UiStrokeAlignment;
import combatant.client.render.engine.ui.geometry.impl.UiAnalyticOutline;
import combatant.client.render.engine.ui.material.UiGradient;
import combatant.client.render.engine.ui.material.UiGradientDescriptor;
import combatant.client.render.engine.ui.material.UiGradientStops;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class UiNativeBorderPaintTest {
    private static UiGradientDescriptor.Binding gradient() {
        return new UiGradientDescriptor(new UiGradient.Linear(0, 0), new float[]{0, .25f, 1},
                new float[]{0, 10, 0}, new int[]{0, 0x80ff0000, -1},
                UiGradientStops.Spread.PAD, UiGradientStops.Interpolation.PREMULTIPLIED_SRGB).bind();
    }

    @Test void gradientBorderUsesOuterReferenceAndInsideCoverage() {
        var slot = gradient();
        var bounds = new UiBounds(10, 20, 200, 80);
        var draw = assertInstanceOf(UiPaintComponent.PaintOperation.class,
                UiBoxRenderer.nativeBorderOperation(slot, bounds, 12, 8, 2, .5f));
        var outline = assertInstanceOf(UiAnalyticOutline.class, draw.geometry());
        assertEquals(UiStrokeAlignment.INSIDE, outline.alignment());
        assertEquals(8f, outline.thickness());
        assertEquals(outline.source().bounds(), outline.bounds());
        assertEquals(200f, outline.bounds().width());
        assertEquals(0x40ff0000, draw.paint().gradient().stops().color(1));
        assertEquals(.35f, draw.paint().gradient().stops().position(1), 1e-6f);
        var moved = assertInstanceOf(UiPaintComponent.PaintOperation.class,
                UiBoxRenderer.nativeBorderOperation(slot, new UiBounds(30, 40, 200, 80), 12, 4, 2, .5f));
        assertSame(draw.paint(), moved.paint());
        var resized = assertInstanceOf(UiPaintComponent.PaintOperation.class,
                UiBoxRenderer.nativeBorderOperation(slot, new UiBounds(30, 40, 400, 80), 12, 4, 2, .5f));
        assertEquals(.30f, resized.paint().gradient().stops().position(1), 1e-6f);
    }

    @Test void squareBorderKeepsInsideAlignmentEvenForThickStroke() {
        var draw = assertInstanceOf(UiPaintComponent.PaintOperation.class,
                UiBoxRenderer.nativeBorderOperation(gradient(), new UiBounds(0, 0, 100, 20), 0, 50, 1, 1));
        var outline = assertInstanceOf(UiAnalyticOutline.class, draw.geometry());
        assertEquals(UiStrokeAlignment.INSIDE, outline.alignment());
        assertEquals(50f, outline.thickness());
        assertEquals(outline.source().bounds(), outline.bounds());
    }

    @Test void invalidOrInvisibleNativeBorderNeverProducesFallbackDraw() {
        var slot = gradient();
        var bounds = new UiBounds(0, 0, 100, 50);
        assertNull(UiBoxRenderer.nativeBorderOperation(Map.of("type", "linear"), bounds, 4, 2, 1, 1));
        assertNull(UiBoxRenderer.nativeBorderOperation(slot, bounds, 4, 0, 1, 1));
        assertNull(UiBoxRenderer.nativeBorderOperation(slot, bounds, 4, Float.NaN, 1, 1));
        assertNull(UiBoxRenderer.nativeBorderOperation(slot, bounds, 4, 2, 0, 1));
        assertNull(UiBoxRenderer.nativeBorderOperation(slot, bounds, 4, 2, 1, 0));
        assertNull(UiBoxRenderer.nativeBorderOperation(slot, new UiBounds(Float.MAX_VALUE, 0, 10, 10), 4, 2, 1, 1));
    }
}
