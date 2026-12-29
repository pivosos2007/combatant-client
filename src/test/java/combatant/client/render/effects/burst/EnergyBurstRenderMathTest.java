/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.effects.burst;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class EnergyBurstRenderMathTest {
    @Test
    void scalarSpriteCornersMatchVectorConstructionOrder() {
        double[][] directions = {
                {1.0, 0.0, 0.0, 0.0, 1.0, 0.0},
                {0.8, 0.3, -0.5, -0.2, 0.9, 0.4},
                {0.0, 0.0, 1.0, 0.0, -1.0, 0.0}
        };
        float[] angles = {0f, 0.75f, -2.1f, (float) Math.PI};
        double[] out = new double[12];
        Vec3 center = new Vec3(3.25, -4.5, 8.75);
        for (double[] d : directions) {
            double rx = d[0], ry = d[1], rz = d[2];
            double ux = d[3], uy = d[4], uz = d[5];
            Vec3 right = new Vec3(rx, ry, rz);
            Vec3 up = new Vec3(ux, uy, uz);
            for (float angle : angles) {
                for (float[] size : new float[][]{{1f, 1f}, {3.4f, 0.65f}}) {
                    double c = Math.cos(angle), s = Math.sin(angle);
                    Vec3 x = right.scale(c).add(up.scale(s)).scale(size[0] * 0.5);
                    Vec3 y = up.scale(c).subtract(right.scale(s)).scale(size[1] * 0.5);
                    Vec3[] expected = {
                            center.subtract(x).subtract(y),
                            center.add(x).subtract(y),
                            center.add(x).add(y),
                            center.subtract(x).add(y)
                    };
                    EnergyBurst.spriteCorners(center.x, center.y, center.z,
                            rx, ry, rz, ux, uy, uz, size[0], size[1], angle, out);
                    for (int corner = 0; corner < 4; corner++) {
                        assertEquals(expected[corner].x, out[corner * 3], 1e-12);
                        assertEquals(expected[corner].y, out[corner * 3 + 1], 1e-12);
                        assertEquals(expected[corner].z, out[corner * 3 + 2], 1e-12);
                    }
                }
            }
        }
    }

    @Test
    void scalarSparkScreenDirectionMatchesDotAndProjectionMath() {
        double[] out = new double[5];
        double[] right = {0.8, 0.3, -0.5};
        double[] up = {-0.2, 0.9, 0.4};
        double[][] samples = {
                {0.0, 0.0, 0.0},
                {1.0, 0.0, 0.0},
                {0.3, -0.7, 0.55},
                {-0.9, 0.2, 0.15}
        };
        Vec3 rightVec = new Vec3(right[0], right[1], right[2]);
        Vec3 upVec = new Vec3(up[0], up[1], up[2]);
        for (double[] sample : samples) {
            Vec3 direction = new Vec3(sample[0], sample[1], sample[2]);
            Vec3 projected = rightVec.scale(direction.dot(rightVec)).add(upVec.scale(direction.dot(upVec)));
            double length = EnergyBurst.sparkScreenDirection(sample[0], sample[1], sample[2],
                    right[0], right[1], right[2], up[0], up[1], up[2], out);
            assertEquals(projected.x, out[0], 1e-12);
            assertEquals(projected.y, out[1], 1e-12);
            assertEquals(projected.z, out[2], 1e-12);
            assertEquals(direction.dot(rightVec), out[3], 1e-12);
            assertEquals(direction.dot(upVec), out[4], 1e-12);
            assertEquals(projected.length(), length, 1e-12);
        }
    }
}
