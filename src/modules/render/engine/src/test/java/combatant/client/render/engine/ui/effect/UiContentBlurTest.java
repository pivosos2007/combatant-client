/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiContentBlurTest {
    @Test
    void radiusFieldAndStrengthAreIndependent() {
        var field = UiCoverageField.linear(0f, 0f, 100f, 0f, 0f, 0.5f, UiCoverageField.Curve.LINEAR);
        var blur = new UiContentBlur(20f, field, 0.25f);
        var resolved = blur.resolve(800, 600, 400f, 400f);
        assertEquals(20f, resolved.support().radiusX());
        assertEquals(15f, resolved.support().radiusY());
        assertEquals(0.25f, blur.strength());
        assertEquals(0.25f, field.sample(50f, 0f));
        assertFalse(blur.constant());
    }

    @Test
    void constantAndInactiveFiltersAreDistinctFromGroupOpacity() {
        assertTrue(UiContentBlur.uniform(12f, 1f).constant());
        assertTrue(UiContentBlur.uniform(12f, 1f).active());
        assertFalse(UiContentBlur.uniform(12f, 0f).active());
        assertFalse(UiContentBlur.uniform(0f, 1f).active());
        assertThrows(IllegalArgumentException.class, () -> UiContentBlur.uniform(Float.NaN, 1f));
        assertThrows(IllegalArgumentException.class, () -> UiContentBlur.uniform(12f, 1.1f));
        assertThrows(IllegalArgumentException.class, () -> UiContentBlur.uniform(1025f, 1f).resolve(10, 10, 10f, 10f));
    }

    @Test
    void composedRadiusUsesConservativeBoundsAndStrengthHasOwnField() {
        var radius = UiCoverageProgram.of(ramp(0f, 0.8f))
                .then(UiCoverageProgram.Combine.MULTIPLY, ramp(0.5f, 0.5f))
                .then(UiCoverageProgram.Combine.INTERSECTION, ramp(0f, 0.25f));
        var strength = UiCoverageProgram.of(ramp(1f, 0f));
        var blur = new UiContentBlur(40f, radius, 0.75f, strength);
        assertEquals(10f, blur.maximumRadius());
        assertEquals(20f, blur.resolve(800, 600, 400f, 400f).support().radiusX());
        assertEquals(0.125f, blur.radiusProgram().sample(50f, 0f));
        assertEquals(0.375f, blur.strength() * blur.strengthProgram().sample(50f, 0f));
        assertFalse(blur.constant());
        assertFalse(blur.strengthConstant());
        assertThrows(IllegalStateException.class, blur::constantStrength);
    }

    @Test
    void booleanFoldMayProveIdentityOrConstantWithoutGpuTables() {
        var zero = UiCoverageProgram.FULL.then(UiCoverageProgram.Combine.DIFFERENCE, ramp(1f, 1f));
        var half = zero.then(UiCoverageProgram.Combine.UNION, ramp(0.5f, 0.5f));
        var constant = new UiContentBlur(24f, half, 0.5f, half);
        assertTrue(constant.constant());
        assertTrue(constant.strengthConstant());
        assertEquals(12f, constant.maximumRadius());
        assertEquals(0.25f, constant.constantStrength());
        assertFalse(new UiContentBlur(24f, zero, 1f, half).active());
        assertFalse(new UiContentBlur(24f, half, 1f, zero).active());
    }

    @Test
    void boundsDoNotAssumeFieldCorrelationsOrEndpointOrder() {
        var radius = UiCoverageProgram.of(ramp(1f, 0f))
                .then(UiCoverageProgram.Combine.DIFFERENCE, ramp(1f, 0f));
        var blur = new UiContentBlur(80f, radius, 1f);
        assertEquals(80f, blur.maximumRadius());
        assertFalse(blur.constant());
        for (int x = 0; x <= 100; x++) {
            float sample = radius.sample(x, 0f);
            assertTrue(sample >= 0f && sample <= blur.radiusCeiling());
        }
    }

    private static UiCoverageField ramp(float from, float to) {
        return UiCoverageField.linear(0f, 0f, 100f, 0f, from, to, UiCoverageField.Curve.LINEAR);
    }

    @Test
    void adjacentLevelWeightsPreserveNominalVariance() {
        float[] radii = {0f, 0.25f, 0.5f, 1f};
        float previous = -1f;
        for (int i = 0; i <= 4096; i++) {
            float r = i / 4096f;
            float level = UiContentBlur.levelCoordinate(r);
            assertTrue(level >= previous);
            previous = level;
            int lower = Math.min(2, (int) level);
            float weight = level - lower;
            float expectedVariance = (1f - weight) * radii[lower] * radii[lower]
                    + weight * radii[lower + 1] * radii[lower + 1];
            assertEquals(r * r, expectedVariance, 2e-7f);
        }
        assertEquals(0f, UiContentBlur.levelCoordinate(0f));
        assertEquals(1f, UiContentBlur.levelCoordinate(0.25f));
        assertEquals(2f, UiContentBlur.levelCoordinate(0.5f));
        assertEquals(3f, UiContentBlur.levelCoordinate(1f));
    }
}
