/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.particle;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class AmbientParticleMotionTest {
    @Test
    void spriteAccelerationMatchesVec3Reference() {
        double[] out = new double[3];
        double[][] cases = {
                {0.0, 1.0, 17.5, 0.0, 1.0, 0.0},
                {0.6, -0.8, 12.0, 4.5, 0.7, -2.5},
                {0.0, 0.0, 17.5, -17.5, 2.0, 10.0},
                {1.0, 0.0, 0.0, 0.0, 0.1, 0.0}
        };
        for (double[] values : cases) {
            double lookX = values[0];
            double lookZ = values[1];
            double longitudinal = values[2];
            double lateral = values[3];
            double motion = values[4];
            double gravity = values[5];
            AmbientParticleField.spriteAcceleration(lookX, lookZ, longitudinal, lateral,
                    motion, gravity, out);

            Vec3 forward = new Vec3(lookX, 0.0, lookZ).normalize();
            Vec3 side = new Vec3(-forward.z, 0.0, forward.x);
            Vec3 expected = forward.scale(longitudinal * 0.0007 * motion)
                    .add(side.scale(lateral * 0.0007 * motion))
                    .add(0.0, gravity * 0.000625 * motion - 0.0006, 0.0);
            assertEquals(expected.x, out[0], 1e-15);
            assertEquals(expected.y, out[1], 1e-15);
            assertEquals(expected.z, out[2], 1e-15);
        }
    }

    @Test
    void dashFlowTransitionsMatchVec3Reference() {
        double headingBlend = 1.0 - Math.exp(-9 * 0.05);
        double[] flow = {0.0, 0.0, 1.0};
        double[] scratch = new double[3];
        Vec3 expectedFlow = new Vec3(0.0, 0.0, 1.0);
        double[][] states = {
                {0.0, 0.0, 0.0, 0.0, 0.0, 0.0},
                {0.2, 0.0, 0.1, 5.0, 0.0, 1.0},
                {0.0, 0.0, 0.0, 0.0, 1.0, 0.0},
                {0.0, 0.0, 0.0, 0.0, 0.0, 0.0},
                {1.0e-8, 0.0, 0.0, 0.4, 0.0, 0.0},
                {0.05, 0.1, 0.02, 2.3, 0.0, 0.0}
        };
        for (double[] state : states) {
            double deltaX = state[0];
            double deltaY = state[1];
            double deltaZ = state[2];
            double measuredSpeed = state[3];
            double lookX = state[4];
            double lookZ = state[5];
            AmbientParticleField.updateDashFlow(flow,
                    deltaX, deltaY, deltaZ, measuredSpeed, lookX, lookZ, headingBlend, scratch);
            expectedFlow = referenceFlow(expectedFlow,
                    deltaX, deltaY, deltaZ, measuredSpeed, lookX, lookZ, headingBlend);
            assertEquals(expectedFlow.x, flow[0], 1e-12);
            assertEquals(expectedFlow.y, flow[1], 1e-12);
            assertEquals(expectedFlow.z, flow[2], 1e-12);
        }
    }

    private static Vec3 referenceFlow(Vec3 flow, double deltaX, double deltaY, double deltaZ,
                                      double measuredSpeed, double lookX, double lookZ,
                                      double headingBlend) {
        Vec3 horizontal = new Vec3(lookX, 0.0, lookZ).normalize();
        if (horizontal.lengthSqr() < 1e-8) horizontal = flow;
        Vec3 heading = measuredSpeed > 0.35
                ? new Vec3(deltaX, deltaY * 0.35, deltaZ).normalize()
                : horizontal;
        Vec3 blended = flow.scale(1.0 - headingBlend).add(heading.scale(headingBlend));
        return blended.lengthSqr() < 1e-8 ? heading : blended.normalize();
    }
}
