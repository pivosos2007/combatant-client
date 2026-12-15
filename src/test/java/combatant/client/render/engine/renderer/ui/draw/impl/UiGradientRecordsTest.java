/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw.impl;

import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.material.UiGradient;
import combatant.client.render.engine.ui.material.UiGradientStops;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.rhi.shader.ReadOnlyTableLimits;
import org.junit.jupiter.api.Test;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import static combatant.client.render.engine.ui.material.UiGradientStops.Interpolation.*;
import static combatant.client.render.engine.ui.material.UiGradientStops.Spread.*;
import static org.junit.jupiter.api.Assertions.*;

class UiGradientRecordsTest {
    @Test void fixupRetainsOrderAndOutOfRangeHardStops() {
        float[] p = {-0.25f, Float.NaN, 0.75f, 0.5f, Float.NaN};
        int[] c = {0xff000000, 0xff0000ff, 0xff00ff00, 0xffff0000, -1};
        var stops = UiGradientStops.of(p, c, PAD, STRAIGHT_SRGB);
        p[0] = 100; c[3] = 0;
        assertEquals(-0.25f, stops.position(0));
        assertEquals(0.25f, stops.position(1));
        assertEquals(0.75f, stops.position(3));
        assertEquals(1f, stops.position(4));
        assertEquals(0xffff0000, stops.sampleArgb(0.75));
    }
    @Test void lengthAndPercentageResolveAgainstDomain() {
        var stops = UiGradientStops.resolve(new float[]{Float.NaN, .25f, Float.NaN}, new float[]{0, 20, 0},
                new int[]{0, -1, 0}, 100, PAD, STRAIGHT_SRGB);
        assertEquals(.45f, stops.position(1), 0.00001f);
        assertThrows(IllegalArgumentException.class, () -> UiGradientStops.resolve(new float[]{0}, new float[]{1},
                new int[]{0}, 0, PAD, STRAIGHT_SRGB));
    }
    @Test void premultipliedStopsAvoidTransparentColorBleed() {
        var straight = UiGradientStops.of(new float[]{0, 1}, new int[]{0x00ff0000, 0xff0000ff}, PAD, STRAIGHT_SRGB);
        var premult = UiGradientStops.of(new float[]{0, 1}, new int[]{0x00ff0000, 0xff0000ff}, PAD, PREMULTIPLIED_SRGB);
        assertEquals(0x80800080, straight.sampleArgb(.5));
        assertEquals(0x800000ff, premult.sampleArgb(.5));
        assertEquals(0xffbcbcbc, UiGradientStops.of(new float[]{0, 1}, new int[]{0xff000000, -1},
                PAD, PREMULTIPLIED_LINEAR_SRGB).sampleArgb(.5));
    }
    @Test void repeatWorksOnBothSidesAndRejectsZeroPeriod() {
        var stops = UiGradientStops.of(new float[]{.25f, .75f}, new int[]{0xff000000, -1}, REPEAT, STRAIGHT_SRGB);
        assertEquals(stops.sampleArgb(.5), stops.sampleArgb(-.5));
        assertEquals(0xff000000, stops.sampleArgb(.75));
        assertThrows(IllegalArgumentException.class, () -> UiGradientStops.of(new float[]{0, 0}, new int[]{0, -1}, REPEAT, STRAIGHT_SRGB));
    }
    @Test void resolvedDomainsShareReferenceCoordinates() {
        var box = UiRect.of(100, 200, 80, 40);
        var linear = new UiGradient.Linear(0, 20).resolve(box);
        assertEquals(.25, linear.coordinate(0, 0), 1e-6);
        assertEquals(1.25, linear.coordinate(80, 40), 1e-6);
        var radial = new UiGradient.Radial(.5f, .5f, .5f, .5f).resolve(box);
        assertEquals(0, radial.coordinate(40, 20), 1e-6);
        assertEquals(1, radial.coordinate(40, 40), 1e-6);
        var conic = new UiGradient.Conic(.5f, .5f, 0).resolve(box);
        assertEquals(.25, conic.coordinate(80, 20), 1e-6);
        assertEquals(.75, conic.coordinate(0, 20), 1e-6);
    }
    @Test void variableStopTableHasExactWordsAndNoFixedCountCap() {
        int n = 257;
        float[] positions = new float[n]; int[] colors = new int[n];
        for (int i = 0; i < n; i++) { positions[i] = i / 256f; colors[i] = 0xff000000 | i; }
        var stops = UiGradientStops.of(positions, colors, PAD, PREMULTIPLIED_SRGB);
        int bytes = UiGradientRecords.byteSize(stops);
        ByteBuffer data = ByteBuffer.allocate(bytes + 4).order(ByteOrder.LITTLE_ENDIAN);
        data.position(4); UiGradientRecords.write(stops, data);
        assertEquals(bytes + 4, data.position());
        assertEquals(1, data.getInt(4)); assertEquals(n, data.getInt(8));
        assertEquals(1, data.getInt(16));
        assertEquals(1f, data.getFloat(bytes - 4)); assertEquals(colors[n - 1], data.getInt(bytes));
        assertFalse(UiGradientRecords.fitsSampled(new ReadOnlyTableLimits(0,4,16), bytes));
        assertTrue(UiGradientRecords.fitsSampled(new ReadOnlyTableLimits(0,4,64), bytes));
    }
    @Test void sourceAlphaAdmissionChecksEveryPaintChannel() {
        assertFalse(UiPaint.solid(0x00ffffff).hasVisibleAlpha());
        assertTrue(UiPaint.solid(0x01ffffff).hasVisibleAlpha());
        assertTrue(UiPaint.linear(0x00ffffff, 0x01000000, 0, 0).hasVisibleAlpha());
        assertTrue(UiPaint.linear(0x01000000, 0, 0, 0).hasVisibleAlpha());
        assertFalse(UiPaint.linear(0x00ffffff, 0x00ff0000, 0, 0).hasVisibleAlpha());
        assertTrue(UiPaint.corners(0, 0, 0x01000000, 0).hasVisibleAlpha());
        assertFalse(UiPaint.corners(0x00ffffff, 0x00ff0000, 0, 0x0000ff00).hasVisibleAlpha());
    }

    @Test void variablePaintAdmissionSurvivesHardStopsAndAlphaScaling() {
        var domain = new UiGradient.Linear(0, 0);
        for (var spread : UiGradientStops.Spread.values()) {
            for (var interpolation : UiGradientStops.Interpolation.values()) {
                var stops = UiGradientStops.of(new float[]{0, .5f, .5f, 1},
                        new int[]{0, 0, 0x01000000, 0}, spread, interpolation);
                var paint = UiPaint.gradient(new UiGradient(domain, stops));
                assertTrue(paint.hasVisibleAlpha());
                assertSame(paint, paint.withAlphaScale(1f));
                assertFalse(paint.withAlphaScale(.1f).hasVisibleAlpha());
                assertFalse(paint.withAlphaScale(0f).hasVisibleAlpha());
                assertTrue(paint.hasVisibleAlpha());
                assertThrows(IllegalArgumentException.class, paint::solidColor);
            }
        }
        var transparent = UiGradientStops.of(new float[]{0, .5f, 1},
                new int[]{0x00ffffff, 0x00ff0000, 0}, PAD, PREMULTIPLIED_SRGB);
        assertFalse(UiPaint.gradient(new UiGradient(domain, transparent)).hasVisibleAlpha());
        var single = UiGradientStops.of(new float[]{0}, new int[]{0x01000000}, PAD, STRAIGHT_SRGB);
        assertTrue(UiPaint.gradient(new UiGradient(domain, single)).hasVisibleAlpha());
    }

    @Test void paintDoesNotExposeMisleadingInlineEndpoints() {
        var stops = UiGradientStops.of(new float[]{0,.5f,1}, new int[]{-1,0xffff0000,-1}, PAD, PREMULTIPLIED_SRGB);
        var paint = UiPaint.gradient(new UiGradient(new UiGradient.Linear(0,0), stops));
        assertFalse(paint.isSolid());
        assertThrows(IllegalArgumentException.class, paint::solidColor);
        assertThrows(IllegalArgumentException.class, paint::topLeft);
        assertEquals(0x80ff0000, paint.withAlphaScale(.5f).gradient().stops().color(1));
        assertEquals(0xffff0000, stops.color(1));
    }
}
