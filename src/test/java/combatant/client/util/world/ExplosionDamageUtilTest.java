/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ExplosionDamageUtilTest {
    @Test
    void predictionUsesFeetForCrouchingAndSwimming() {
        for (double height : new double[]{0.6, 1.5, 1.8}) {
            AABB box = new AABB(1.7, 64.0, -3.3, 2.3, 64.0 + height, -2.7);
            assertEquals(new Vec3(2.0, 64.0, -3.0), ExplosionDamageUtil.predictedFeet(box));
        }
    }

    @Test
    void rawDamageMatchesVanillaFormula() {
        assertEquals(1.0f, ExplosionDamageUtil.rawDamage(0.0, 12.0));
        assertEquals(85.0f, ExplosionDamageUtil.rawDamage(1.0, 12.0), 0.0001f);
        assertEquals(32.5f, ExplosionDamageUtil.rawDamage(0.5, 12.0), 0.0001f);
    }

    @Test
    void rawDamageRejectsInvalidAndOverflowingInputs() {
        assertEquals(0.0f, ExplosionDamageUtil.rawDamage(Double.NaN, 12.0));
        assertEquals(0.0f, ExplosionDamageUtil.rawDamage(1.0, Double.NaN));
        assertEquals(0.0f, ExplosionDamageUtil.rawDamage(1.0, Float.MAX_VALUE));
        assertEquals(0.0f, ExplosionDamageUtil.rawDamage(1.0, 0.0));
        assertEquals(0.0f, ExplosionDamageUtil.rawDamage(-1.0, 12.0));
        assertEquals(0.0f, ExplosionDamageUtil.rawDamage(Double.MAX_VALUE, 12.0));
    }

    @Test
    void estimateSampleCountClampsAndSaturates() {
        assertEquals(2, ExplosionDamageUtil.estimateSampleCount(0.0));
        assertEquals(2, ExplosionDamageUtil.estimateSampleCount(-3.0));
        assertEquals(2, ExplosionDamageUtil.estimateSampleCount(Double.NaN));
        assertEquals(2, ExplosionDamageUtil.estimateSampleCount(Double.POSITIVE_INFINITY));
        assertEquals(3, ExplosionDamageUtil.estimateSampleCount(0.5));
        assertEquals(4, ExplosionDamageUtil.estimateSampleCount(1.0));
        assertEquals(8, ExplosionDamageUtil.estimateSampleCount(3.0));
        assertEquals(Integer.MAX_VALUE, ExplosionDamageUtil.estimateSampleCount(1.0e15));
    }

    @Test
    void estimateTotalSamplesSaturatesOnOverflow() {
        assertEquals(24L, ExplosionDamageUtil.estimateTotalSamples(2, 3, 4));
        assertEquals(0L, ExplosionDamageUtil.estimateTotalSamples(0, 3, 4));
        assertEquals(0L, ExplosionDamageUtil.estimateTotalSamples(-1, 3, 4));
        assertEquals(Long.MAX_VALUE,
                ExplosionDamageUtil.estimateTotalSamples(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE));
        assertEquals(4_611_686_014_132_420_609L,
                ExplosionDamageUtil.estimateTotalSamples(Integer.MAX_VALUE, Integer.MAX_VALUE, 1));
    }
}
