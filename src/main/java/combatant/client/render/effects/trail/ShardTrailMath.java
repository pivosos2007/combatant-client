/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.trail;

import java.util.Random;

final class ShardTrailMath {
    static final double MIN_SPACING = 0.2;
    static final double TELEPORT_DISTANCE = 8.0;
    private static final double[][] BODY = {
            {-0.25, 1.22, -0.25, 0.25, 1.72, 0.25},
            {-0.25, 0.72, -0.125, 0.25, 1.22, 0.125},
            {-0.43, 0.72, -0.105, -0.25, 1.22, 0.105},
            {0.25, 0.72, -0.105, 0.43, 1.22, 0.105},
            {-0.24, 0, -0.105, -0.02, 0.72, 0.105},
            {0.02, 0, -0.105, 0.24, 0.72, 0.105}
    };
    private static final double AREA = totalArea();

    private ShardTrailMath() {}

    static double interval(int density) { return 0.2 / Math.max(1, Math.min(10, density)); }
    static float clamp(double t) { return (float) Math.max(0, Math.min(1, t)); }
    static float envelope(double t) { return clamp(t / 0.15) * (1 - clamp((t - 0.55) / 0.45)); }
    static double drift(double t) { return t * t * 0.5; }
    static double bow(double t) { return Math.sin(Math.PI * t); }
    static float nearFade(double distance, double extent) { return clamp(distance - extent - 0.2); }

    private static double totalArea() {
        double area = 0;
        for (double[] b : BODY) {
            double x = b[3] - b[0], y = b[4] - b[1], z = b[5] - b[2];
            area += 2 * (x*y + y*z + z*x);
        }
        return area;
    }

    // Uniform sampling by face area, not by cuboid count or volume.
    static double[] sampleSurface(Random random) {
        double target = random.nextDouble() * AREA;
        for (double[] b : BODY) {
            for (int axis = 0; axis < 3; axis++) {
                int u = (axis + 1) % 3, v = (axis + 2) % 3;
                double area = (b[u+3] - b[u]) * (b[v+3] - b[v]);
                for (int side = 0; side < 2; side++) {
                    target -= area;
                    if (target >= 0) continue;
                    double[] p = new double[3];
                    p[axis] = b[axis + side*3] + (side == 0 ? -0.03 : 0.03);
                    p[u] = b[u] + (b[u+3]-b[u]) * random.nextDouble();
                    p[v] = b[v] + (b[v+3]-b[v]) * random.nextDouble();
                    return p;
                }
            }
        }
        return new double[]{0, 1.75, 0};
    }
}
