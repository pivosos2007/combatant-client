/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.material.UiGradient;
import combatant.client.render.engine.ui.material.UiGradientDescriptor;
import combatant.client.render.engine.ui.material.UiGradientStops;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class UiNativeBackgroundTest {
    private static UiGradientDescriptor.Binding gradient() {
        return new UiGradientDescriptor(new UiGradient.Linear(0, 0), new float[]{0, .25f, 1},
                new float[]{0, 10, 0}, new int[]{0, 0x80ff0000, -1},
                UiGradientStops.Spread.PAD, UiGradientStops.Interpolation.PREMULTIPLIED_SRGB).bind();
    }

    @Test
    void backgroundPaintUsesOwnBoundsAndAppliesOpacityExactlyOnce() {
        var slot = gradient();
        var bounds = UiRect.of(10, 20, 100, 50);
        var paint = UiBoxRenderer.nativeBackgroundPaint(slot, 0xff000000, bounds, 1f, .5f);
        assertNotNull(paint);
        assertEquals(0x40ff0000, paint.gradient().stops().color(1));
        assertEquals(.35f, paint.gradient().stops().position(1), 1e-6f);
        assertSame(paint, UiBoxRenderer.nativeBackgroundPaint(slot, null, UiRect.of(30, 40, 100, 50), 1f, .5f));
        var resized = UiBoxRenderer.nativeBackgroundPaint(slot, null, UiRect.of(30, 40, 200, 50), 1f, .5f);
        assertNotNull(resized);
        assertEquals(.30f, resized.gradient().stops().position(1), 1e-6f);
        assertEquals(0x40ff0000, resized.gradient().stops().color(1));
    }

    @Test
    void materialTintRequiresVisiblePaintAndDetachedValuesDoNotFallBack() {
        var bounds = UiRect.of(0, 0, 100, 50);
        assertNull(UiBoxRenderer.nativeBackgroundPaint(null, null, bounds, 1f, 1f));
        assertNull(UiBoxRenderer.nativeBackgroundPaint(null, 0x00ffffff, bounds, 1f, 1f));
        assertNull(UiBoxRenderer.nativeBackgroundPaint(gradient(), -1, bounds, 1f, 0f));
        assertNull(UiBoxRenderer.nativeBackgroundPaint(Map.of("type", "linear"), -1, bounds, 1f, 1f));
        var paint = UiBoxRenderer.nativeBackgroundPaint(null, 0xffaabbcc, bounds, 1f, .5f);
        assertNotNull(paint);
        assertEquals(0x80aabbcc, paint.solidColor());
    }
}
