/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.mask;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Reusable camera-facing billboard corner calculation for world post-process masks.
 * Produces primitive double corners so the render path avoids temporary vector objects.
 */
final class WorldMaskBillboard {
    private final Vector3f right = new Vector3f();
    private final Vector3f up = new Vector3f();
    private double p0x, p0y, p0z;
    private double p1x, p1y, p1z;
    private double p2x, p2y, p2z;
    private double p3x, p3y, p3z;

    void compute(Quaternionf cameraRotation, double cx, double cy, double cz,
                 float halfSize, float rollRadians) {
        right.set(1.0f, 0.0f, 0.0f).rotate(cameraRotation);
        up.set(0.0f, 1.0f, 0.0f).rotate(cameraRotation);
        float cos = (float) Math.cos(rollRadians);
        float sin = (float) Math.sin(rollRadians);
        float rx = (right.x() * cos + up.x() * sin) * halfSize;
        float ry = (right.y() * cos + up.y() * sin) * halfSize;
        float rz = (right.z() * cos + up.z() * sin) * halfSize;
        float ux = (up.x() * cos - right.x() * sin) * halfSize;
        float uy = (up.y() * cos - right.y() * sin) * halfSize;
        float uz = (up.z() * cos - right.z() * sin) * halfSize;

        p0x = cx + (-rx - ux);
        p0y = cy + (-ry - uy);
        p0z = cz + (-rz - uz);
        p1x = cx + (rx - ux);
        p1y = cy + (ry - uy);
        p1z = cz + (rz - uz);
        p2x = cx + (rx + ux);
        p2y = cy + (ry + uy);
        p2z = cz + (rz + uz);
        p3x = cx + (-rx + ux);
        p3y = cy + (-ry + uy);
        p3z = cz + (-rz + uz);
    }

    double p0x() { return p0x; }
    double p0y() { return p0y; }
    double p0z() { return p0z; }
    double p1x() { return p1x; }
    double p1y() { return p1y; }
    double p1z() { return p1z; }
    double p2x() { return p2x; }
    double p2y() { return p2y; }
    double p2z() { return p2z; }
    double p3x() { return p3x; }
    double p3y() { return p3y; }
    double p3z() { return p3z; }
}
