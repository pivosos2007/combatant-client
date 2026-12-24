/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

final class WingsGeometry {
    // Each row fans outward from the shoulder. Short coverts sit behind the long blades.
    private static final double[][] TIPS = {
            {0.40, -0.62}, {0.69, -0.54}, {1.00, -0.36}, {1.26, -0.10},
            {1.42, 0.21}, {1.48, 0.54}, {1.32, 0.85},
            {0.29, -0.32}, {0.60, -0.19}, {0.84, 0.05}, {0.93, 0.35}, {0.80, 0.64}
    };
    static final int BLADES = TIPS.length;

    record Point(double x, double y, double z) {}

    record Pose(double sinYaw, double cosYaw, double spread, double sweep, double lift, double scale) {
        static Pose at(double yaw, double ticks, double gait, double strength, double scale) {
            double beat = strength * (0.11 * Math.sin(ticks * 0.12) + gait * 0.09 * Math.sin(ticks * 0.32));
            double fold = 0.43 + beat;
            return new Pose(Math.sin(yaw), Math.cos(yaw), scale * Math.cos(fold),
                    scale * Math.sin(fold), scale * beat * 0.65, scale);
        }

        // Body yaw zero looks along +Z. Positive depth points behind the shoulders.
        Point point(int side, double x, double y, double depth) {
            double lateral = side * (0.09 + x * spread);
            double back = 0.16 + x * sweep + depth * scale;
            return new Point(lateral * cosYaw + back * sinYaw, y * scale + x * lift,
                    lateral * sinYaw - back * cosYaw);
        }
    }

    interface BladeSink {
        void draw(Point base, Point left, Point tip, Point right, Point ridge);
    }

    static void emit(Pose pose, BladeSink sink) {
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < BLADES; i++) {
                double x = TIPS[i][0], y = TIPS[i][1];
                double depth = i < 7 ? i * 0.009 : 0.11 + (i - 7) * 0.009;
                double width = (i < 7 ? 0.16 : 0.13) / Math.hypot(x, y);
                double cx = x * 0.55, cy = y * 0.55;
                sink.draw(pose.point(side, 0, 0, 0),
                        pose.point(side, cx - y * width, cy + x * width, depth),
                        pose.point(side, x, y, depth),
                        pose.point(side, cx + y * width, cy - x * width, depth),
                        pose.point(side, cx, cy, depth + 0.065));
            }
        }
    }
}

