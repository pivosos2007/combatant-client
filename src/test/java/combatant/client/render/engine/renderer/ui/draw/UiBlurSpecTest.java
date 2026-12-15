/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiBlurSpecTest {
    private static UiBackdropRequest.BlurParameters kernel(float radius, int scale) {
        return UiBlurKernel.resolve(radius, 320, 180, 320 * scale, 180 * scale);
    }

    @Test void zeroRadiusDisablesAtEveryDensity() {
        assertEquals(1f, UiBlurSpec.ofRadius(0).opacity());
        for (int scale : new int[]{1, 2, 4}) assertFalse(kernel(0, scale).enabled());
    }

    @Test void smallRadiusTracksViewportDensity() {
        for (int scale : new int[]{1, 2, 4}) {
            var resolved = kernel(1f, scale);
            assertEquals(UiBlurQuality.FINE, resolved.quality());
            assertEquals((float) scale, resolved.offsetPx());
        }
    }

    @Test void equivalentPhysicalRadiusResolvesToSameKernel() {
        assertEquals(kernel(12, 1), kernel(6, 2));
        assertEquals(kernel(12, 1), kernel(3, 4));
        assertEquals(kernel(4, 1), UiBlurKernel.resolve(2, 320, 180, 1280, 180));
    }

    @Test void broadBlurAutomaticallySelectsAdmissiblePyramid() {
        var low = kernel(12, 1);
        var broad = kernel(32, 1);
        assertEquals(UiBlurQuality.LOW, low.quality());
        assertEquals(UiBlurQuality.MEDIUM, broad.quality());
        assertEquals(12.0, (low.offsetPx() + .5) * Math.sqrt(1 + 4 + 36), 1e-5);
        assertEquals(32.0, (broad.offsetPx() + .5) * Math.sqrt(1 + 4 + 16 + 144 + 36), 1e-5);
        assertEquals(kernel(Float.MAX_VALUE, 4), kernel(Float.MAX_VALUE, 1));
        assertEquals(UiBlurQuality.ULTRA, kernel(Float.MAX_VALUE, 1).quality());
        assertEquals(3.25f, kernel(Float.MAX_VALUE, 1).offsetPx());
    }

    @Test void nominalRadiusRemainsMonotonicAcrossAutomaticProfileTransitions() {
        double previous = 0;
        for (int step = 1; step <= 10000; step++) {
            float requested = step / 40f;
            var resolved = kernel(requested, 1);
            double actual;
            if (resolved.quality() == UiBlurQuality.FINE) {
                actual = resolved.offsetPx();
            } else {
                int levels = resolved.quality().iterations;
                double variance = 0;
                for (int level = 0; level < levels; level++) variance += Math.pow(2, 2 * level);
                for (int level = 0; level < levels - 1; level++) variance += 2.25 * Math.pow(2, 2 * (level + 2));
                actual = Math.sqrt(variance) * (resolved.offsetPx() + .5);
                assertTrue(resolved.offsetPx() >= 0f && resolved.offsetPx() <= 3.25f);
            }
            // This measures the nominal tap-center model, not the GPU point-spread function.
            assertTrue(actual >= previous - 1e-5);
            assertEquals(Math.min(requested, 3.75 * Math.sqrt(3401)), actual, 1e-4);
            previous = actual;
        }
    }

    @Test void toneAndCoverageAreIndependentOfLogicalRadius() {
        var spec = UiBlurSpec.ofRadius(12);
        var changed = spec.withBrightness(.5f).withOpacity(.2f);
        assertEquals(spec.radiusPx(), changed.radiusPx());
        assertEquals(kernel(spec.radiusPx(), 2), kernel(changed.radiusPx(), 2));
    }

    @Test void invalidInputsFailWithoutDependingOnDeviceState() {
        assertThrows(IllegalArgumentException.class, () -> UiBlurSpec.ofRadius(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> UiBlurSpec.ofRadius(-1));
        assertThrows(IllegalArgumentException.class, () -> UiBlurSpec.ofRadius(8).withOpacity(1.1f));
        assertThrows(IllegalArgumentException.class, () -> UiBlurSpec.ofRadius(8).withBrightness(-1));
        assertThrows(IllegalArgumentException.class, () -> UiBlurKernel.resolve(2, 0, 180, 320, 180));
    }
}
