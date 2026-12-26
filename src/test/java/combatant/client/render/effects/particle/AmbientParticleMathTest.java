/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.particle;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class AmbientParticleMathTest {
    @Test
    void spriteGradientPreservesCornerWeightsAcrossAngles() {
        for (int angle = -180; angle <= 180; angle++) {
            double gx = Math.cos(Math.toRadians(angle));
            double gy = Math.sin(Math.toRadians(angle));
            double denom = Math.abs(gx) + Math.abs(gy);
            var weights = AmbientParticleMath.spriteGradient(angle);
            assertEquals((float) (0.5 + 0.5 * (-gx - gy) / denom), weights.bottomLeft());
            assertEquals((float) (0.5 + 0.5 * (gx - gy) / denom), weights.bottomRight());
            assertEquals((float) (0.5 + 0.5 * (gx + gy) / denom), weights.topRight());
            assertEquals((float) (0.5 + 0.5 * (-gx + gy) / denom), weights.topLeft());
        }
    }

    @Test
    void spriteBasisAgreesWithIndividualCameraRotations() {
        Quaternionf camera = new Quaternionf().rotationXYZ(0.71f, -1.12f, 0.27f);
        Vector3f cameraRight = new Vector3f(1, 0, 0).rotate(camera);
        Vector3f cameraUp = new Vector3f(0, 1, 0).rotate(camera);
        Vector3f right = new Vector3f();
        Vector3f up = new Vector3f();
        float halfSize = 0.9f;
        for (int i = 0; i <= 360; i++) {
            float c = (float) Math.cos(Math.toRadians(i));
            float s = (float) Math.sin(Math.toRadians(i));
            AmbientParticleMath.spriteBasis(cameraRight, cameraUp, c, s, halfSize, right, up);
            assertTrue(right.equals(new Vector3f(c, s, 0).rotate(camera).mul(halfSize), 1e-6f));
            assertTrue(up.equals(new Vector3f(-s, c, 0).rotate(camera).mul(halfSize), 1e-6f));
        }
    }

    @Test
    void spriteFadeIsSymmetricAndBounded() {
        assertEquals(0f, AmbientParticleMath.spriteAlpha(-1), 0f);
        assertEquals(1f, AmbientParticleMath.spriteAlpha(1), 0f);
        assertEquals(0f, AmbientParticleMath.spriteAlpha(2), 0f);
        for (int i = 0; i <= 1000; i++) {
            double t = i / 1000.0;
            assertEquals(AmbientParticleMath.spriteAlpha(t), AmbientParticleMath.spriteAlpha(2 - t), 1e-6f);
        }
    }

    @Test
    void dashFadeAndProfileRemainFiniteAtBoundaries() {
        for (double life : new double[]{0.35, 0.8, 1.5, 3}) {
            assertEquals(0f, AmbientParticleMath.dashAlpha(0, life), 0f);
            assertEquals(0f, AmbientParticleMath.dashAlpha(life, life), 0f);
            for (int i = 0; i <= 1000; i++) {
                float alpha = AmbientParticleMath.dashAlpha(i * life / 1000, life);
                assertTrue(Float.isFinite(alpha) && alpha >= 0 && alpha <= 1);
            }
        }
        for (float belly : new float[]{0.16f, 0.26f, 0.36f}) {
            for (int i = 0; i <= 1000; i++) {
                float width = AmbientParticleMath.dashWidth(i / 1000f, belly);
                assertTrue(Float.isFinite(width) && width >= 0 && width <= 1);
            }
            assertEquals(0f, AmbientParticleMath.dashWidth(0, belly), 0f);
            assertEquals(0.16f, AmbientParticleMath.dashWidth(1, belly), 1e-6f);
        }
        assertEquals(1f, AmbientParticleMath.headGlow(0), 0f);
        assertEquals(0f, AmbientParticleMath.headGlow(0.55f), 0f);
    }
}
