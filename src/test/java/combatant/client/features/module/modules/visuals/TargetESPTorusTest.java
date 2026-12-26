/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import net.minecraft.util.Mth;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class TargetESPTorusTest {
    @Test
    void scalarTorusMathMatchesLegacyVectorGeometry() {
        float[] angles = {0.0f, 0.37f, 1.5707964f, 3.1415927f, 5.0f};
        float majorRadius = 0.8f;
        float minorRadius = 0.06f;
        float middleY = 2.0f;
        float halfHeight = 0.9f;
        double baseX = 12.5;
        double baseZ = -4.25;
        float verticalScale = minorRadius / halfHeight;

        for (float a : angles) {
            for (float b : angles) {
                float cosA = Mth.cos(a);
                float sinA = Mth.sin(a);
                float cosB = Mth.cos(b);
                float sinB = Mth.sin(b);

                float legacyRadial = majorRadius + minorRadius * Mth.cos(b);
                Vector3f legacyPoint = new Vector3f(
                        (float) baseX + Mth.cos(a) * legacyRadial,
                        middleY + Mth.sin(b) * halfHeight,
                        (float) baseZ + Mth.sin(a) * legacyRadial
                );
                Vector3f legacyNormal = new Vector3f(
                        Mth.cos(a) * Mth.cos(b),
                        Mth.sin(b) * verticalScale,
                        Mth.sin(a) * Mth.cos(b)
                ).normalize();

                float radial = TargetESP.Torus.radial(majorRadius, minorRadius, cosB);
                assertEquals(legacyRadial, radial, 0.0f);
                assertEquals(legacyPoint.x, TargetESP.Torus.x(baseX, cosA, radial), 0.0f);
                assertEquals(legacyPoint.y, TargetESP.Torus.y(middleY, sinB, halfHeight), 0.0f);
                assertEquals(legacyPoint.z, TargetESP.Torus.z(baseZ, sinA, radial), 0.0f);

                Vector3f normal = new Vector3f();
                TargetESP.Torus.normal(normal, cosA, sinA, cosB, sinB, verticalScale);
                assertEquals(legacyNormal.x, normal.x, 0.0f);
                assertEquals(legacyNormal.y, normal.y, 0.0f);
                assertEquals(legacyNormal.z, normal.z, 0.0f);
            }
        }
    }

    @Test
    void opacityMatchesLegacyClampAndTruncation() {
        int argb = 0x80123456;
        assertEquals(0x40123456, TargetESP.Opacity.apply(argb, 0.5f));
        assertEquals(0x00123456, TargetESP.Opacity.apply(argb, 0.0f));
        assertEquals(0x80123456, TargetESP.Opacity.apply(argb, 1.0f));
        assertEquals(0x80123456, TargetESP.Opacity.apply(argb, 5.0f));
        assertEquals(0x00123456, TargetESP.Opacity.apply(argb, -1.0f));
        assertEquals(0x7F123456, TargetESP.Opacity.apply(0xFF123456, 0.5f));
        assertEquals(0x00123456, TargetESP.Opacity.apply(0x00123456, 1.0f));
    }
}
