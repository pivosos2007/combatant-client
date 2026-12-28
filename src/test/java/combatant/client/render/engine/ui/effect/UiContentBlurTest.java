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

    @Test
    void intervalBoundsMatchReferenceFoldAcrossCombineOperations() {
        var radius = UiCoverageProgram.of(ramp(0.2f, 0.8f))
                .then(UiCoverageProgram.Combine.INTERSECTION, ramp(0.9f, 0.3f))
                .then(UiCoverageProgram.Combine.UNION, ramp(0.4f, 0.6f))
                .then(UiCoverageProgram.Combine.MULTIPLY, ramp(0.5f, 0.25f))
                .then(UiCoverageProgram.Combine.DIFFERENCE, ramp(0.7f, 0.1f));
        var constantStrength = UiCoverageProgram.of(ramp(0.3f, 0.3f));
        assertBlurFold(new UiContentBlur(40f, radius, 0.75f, constantStrength), radius, constantStrength);

        var constantRadius = UiCoverageProgram.FULL
                .then(UiCoverageProgram.Combine.DIFFERENCE, ramp(0f, 0f));
        var varyingStrength = UiCoverageProgram.of(ramp(0.1f, 0.7f))
                .then(UiCoverageProgram.Combine.MULTIPLY, ramp(0.8f, 0.4f));
        assertBlurFold(new UiContentBlur(24f, constantRadius, 0.5f, varyingStrength),
                constantRadius, varyingStrength);
        assertFalse(new UiContentBlur(24f, constantRadius, 0.5f, varyingStrength).strengthConstant());
        assertThrows(IllegalStateException.class,
                () -> new UiContentBlur(24f, constantRadius, 0.5f, varyingStrength).constantStrength());
        assertTrue(new UiContentBlur(0f, constantRadius, 1f, varyingStrength).constant());
        assertFalse(new UiContentBlur(0f, constantRadius, 1f, varyingStrength).active());

        assertBlurFold(new UiContentBlur(32f, radius, 0f, varyingStrength), radius, varyingStrength);
        assertTrue(new UiContentBlur(32f, radius, 0f, varyingStrength).strengthConstant());
        assertEquals(0f, new UiContentBlur(32f, radius, 0f, varyingStrength).constantStrength());
        assertFalse(new UiContentBlur(32f, radius, 0f, varyingStrength).active());
    }

    private static void assertBlurFold(UiContentBlur blur,
                                       UiCoverageProgram radiusProgram,
                                       UiCoverageProgram strengthProgram) {
        float[] radius = referenceFold(radiusProgram);
        float[] strength = referenceFold(strengthProgram);
        assertEquals(radius[1], blur.radiusCeiling());
        assertEquals(blur.radiusPx() * radius[1], blur.maximumRadius());
        assertEquals(radius[0] == radius[1], blur.constant());
        assertEquals(blur.strength() == 0f || strength[0] == strength[1], blur.strengthConstant());
        assertEquals(blur.radiusPx() * radius[1] > 0f && blur.strength() * strength[1] > 0f, blur.active());
        if (blur.strengthConstant()) {
            assertEquals(blur.strength() == 0f ? 0f : blur.strength() * strength[1], blur.constantStrength());
        }
    }

    private static float[] referenceFold(UiCoverageProgram program) {
        float low = 0f;
        float high = 0f;
        for (var term : program.terms()) {
            var field = term.field();
            float termLow = Math.min(field.from(), field.to());
            float termHigh = Math.max(field.from(), field.to());
            switch (term.combine()) {
                case REPLACE -> {
                    low = termLow;
                    high = termHigh;
                }
                case INTERSECTION -> {
                    low = Math.min(low, termLow);
                    high = Math.min(high, termHigh);
                }
                case UNION -> {
                    low = Math.max(low, termLow);
                    high = Math.max(high, termHigh);
                }
                case MULTIPLY -> {
                    low *= termLow;
                    high *= termHigh;
                }
                case DIFFERENCE -> {
                    low = Math.min(low, 1f - termHigh);
                    high = Math.min(high, 1f - termLow);
                }
            }
        }
        return new float[]{low, high};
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
