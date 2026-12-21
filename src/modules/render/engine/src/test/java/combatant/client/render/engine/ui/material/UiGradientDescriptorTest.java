/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import combatant.client.render.engine.ui.geometry.UiRect;
import org.junit.jupiter.api.Test;

import static combatant.client.render.engine.ui.material.UiGradientStops.Interpolation.PREMULTIPLIED_SRGB;
import static combatant.client.render.engine.ui.material.UiGradientStops.Spread.PAD;
import static combatant.client.render.engine.ui.material.UiGradientStops.Spread.REPEAT;
import static org.junit.jupiter.api.Assertions.*;

class UiGradientDescriptorTest {
    @Test
    void logicalLengthsAndOffsetFollowActualReferenceScale() {
        float[] fractions = {0, .25f, Float.NaN, 1};
        float[] lengths = {0, 20, 0, 0};
        int[] colors = {0, 0xffff0000, 0xff00ff00, -1};
        var descriptor = new UiGradientDescriptor(new UiGradient.Linear(0, 10), fractions, lengths,
                colors, PAD, PREMULTIPLIED_SRGB);
        fractions[1] = 1;
        lengths[1] = 100;
        colors[1] = 0;
        var bounds = UiRect.of(13, 27, 200, 80);
        var gradient = descriptor.resolve(bounds, 2).gradient();
        assertEquals(.45f, gradient.stops().position(1), 1e-6f);
        assertEquals(.725f, gradient.stops().position(2), 1e-6f);
        assertEquals(0xffff0000, gradient.stops().color(1));
        assertEquals(.1, gradient.domain().resolve(bounds).coordinate(0, 0), 1e-6);
        assertEquals(.65f, descriptor.resolve(bounds, 4).gradient().stops().position(1), 1e-6f);
        var wider = UiRect.of(13, 27, 400, 80);
        assertEquals(.35f, descriptor.resolve(wider, 2).gradient().stops().position(1), 1e-6f);
    }

    @Test
    void resolvesDiagonalAndRadialLengthsAgainstNativeDomain() {
        var bounds = UiRect.of(0, 0, 200, 80);
        var linear = new UiGradient.Linear(45, 0);
        var radial = new UiGradient.Radial(.5f, .5f, .25f, .75f);
        for (var domain : new UiGradient.Domain[]{linear, radial}) {
            var descriptor = new UiGradientDescriptor(domain, new float[]{0, 0, 1},
                    new float[]{0, 10, 0}, new int[]{0, -1, 0}, PAD, PREMULTIPLIED_SRGB);
            var gradient = descriptor.resolve(bounds, 2).gradient();
            assertEquals(20 / domain.resolve(bounds).stopBasisPx(), gradient.stops().position(1), 1e-6);
            assertSame(domain, gradient.domain());
        }
    }

    @Test
    void percentOnlyStopsAreSharedAndConicLengthsRejected() {
        var conic = new UiGradient.Conic(.5f, .5f, 90);
        var fractions = new float[]{0, .5f, .5f, 1};
        var colors = new int[]{0, 0xffff0000, 0xff00ff00, 0};
        var descriptor = new UiGradientDescriptor(conic, fractions, null, colors, REPEAT, PREMULTIPLIED_SRGB);
        var first = descriptor.resolve(UiRect.of(0, 0, 100, 50), 1).gradient();
        var second = descriptor.resolve(UiRect.of(0, 0, 400, 300), 2).gradient();
        assertSame(first.stops(), second.stops());
        assertEquals(0xff00ff00, first.stops().sampleArgb(.5));
        assertThrows(IllegalArgumentException.class, () -> new UiGradientDescriptor(conic, fractions,
                new float[]{0, 1, 0, 0}, colors, PAD, PREMULTIPLIED_SRGB));
    }

    @Test
    void cacheIsLocalAndFailedResolutionDoesNotReplaceEntry() {
        var domain = new UiGradient.Linear(0, 0);
        var descriptor = new UiGradientDescriptor(domain, new float[]{.5f, 0}, new float[]{0, 50},
                new int[]{0, -1}, REPEAT, PREMULTIPLIED_SRGB);
        var cache = new UiGradientDescriptor.Resolver();
        var bounds = UiRect.of(0, 0, 50, 20);
        var first = cache.resolve(descriptor, bounds, 1);
        assertSame(first, cache.resolve(descriptor, UiRect.of(500, -30, 50, 20), 1));
        assertThrows(IllegalArgumentException.class, () -> cache.resolve(descriptor, UiRect.of(0, 0, 100, 20), 1));
        assertSame(first, cache.resolve(descriptor, bounds, 1));
        var scaled = cache.resolve(descriptor, bounds, 2);
        assertNotSame(first, scaled);
        assertEquals(2f, scaled.gradient().stops().position(1));
        assertNotSame(scaled, new UiGradientDescriptor.Resolver().resolve(descriptor, bounds, 2));
        cache.clear();
        assertNotSame(scaled, cache.resolve(descriptor, bounds, 2));
    }

    @Test
    void nativeBindingsCacheGeometryAndOpacityIndependently() {
        var descriptor = new UiGradientDescriptor(new UiGradient.Linear(0, 0),
                new float[]{0, .25f, 1}, new float[]{0, 10, 0},
                new int[]{0, 0x80ff0000, -1}, PAD, PREMULTIPLIED_SRGB);
        var fill = descriptor.bind();
        var stroke = descriptor.bind();
        var bounds = UiRect.of(0, 0, 100, 50);
        var first = fill.resolve(bounds, 1, .5f);
        assertEquals(.35f, first.gradient().stops().position(1), 1e-6f);
        assertEquals(0x40ff0000, first.gradient().stops().color(1));
        assertEquals(0x80ffffff, first.gradient().stops().color(2));
        assertSame(first, fill.resolve(UiRect.of(30, 40, 100, 50), 1, .5f));
        var opaque = stroke.resolve(bounds, 1, 1f);
        assertEquals(0x80ff0000, opaque.gradient().stops().color(1));
        assertSame(first, fill.resolve(bounds, 1, .5f));
        var resized = fill.resolve(UiRect.of(0, 0, 200, 50), 1, .5f);
        assertEquals(.30f, resized.gradient().stops().position(1), 1e-6f);
        assertNotSame(first, resized);
        assertSame(opaque, stroke.resolve(bounds, 1, 1f));
        assertFalse(fill.resolve(bounds, 1, 0f).hasVisibleAlpha());
        assertEquals(0x80ff0000, fill.resolve(bounds, 1, 1f).gradient().stops().color(1));
    }

    @Test
    void failedNativeBindingResolutionDoesNotReturnStalePaint() {
        var binding = new UiGradientDescriptor(new UiGradient.Linear(0, 0),
                new float[]{.5f, 0}, new float[]{0, 50},
                new int[]{0, -1}, REPEAT, PREMULTIPLIED_SRGB).bind();
        var bounds = UiRect.of(0, 0, 50, 20);
        var valid = binding.resolve(bounds, 1, .5f);
        assertThrows(IllegalArgumentException.class,
                () -> binding.resolve(UiRect.of(0, 0, 100, 20), 1, .5f));
        assertSame(valid, binding.resolve(bounds, 1, .5f));
    }

    @Test
    void invalidAuthoringAndReferenceInputsAreRejected() {
        var linear = new UiGradient.Linear(0, 0);
        assertThrows(IllegalArgumentException.class, () -> new UiGradientDescriptor(linear,
                new float[]{Float.NaN, 1}, new float[]{1, 0}, new int[]{0, -1}, PAD, PREMULTIPLIED_SRGB));
        assertThrows(IllegalArgumentException.class, () -> new UiGradientDescriptor(linear,
                new float[]{Float.POSITIVE_INFINITY}, null, new int[]{-1}, PAD, PREMULTIPLIED_SRGB));
        assertThrows(IllegalArgumentException.class, () -> new UiGradientDescriptor(linear,
                new float[]{0}, new float[]{Float.NaN}, new int[]{-1}, PAD, PREMULTIPLIED_SRGB));
        var descriptor = new UiGradientDescriptor(linear, new float[]{0}, null,
                new int[]{-1}, PAD, PREMULTIPLIED_SRGB);
        var bounds = UiRect.of(0, 0, 10, 10);
        assertTrue(descriptor.resolve(bounds, 1).isSolid());
        assertThrows(IllegalArgumentException.class, () -> descriptor.resolve(bounds, 0));
        assertThrows(IllegalArgumentException.class, () -> descriptor.resolve(bounds, Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> descriptor.resolve(UiRect.of(0, 0, 0, 10), 1));
    }
}
