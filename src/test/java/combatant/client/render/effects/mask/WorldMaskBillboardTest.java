/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.mask;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class WorldMaskBillboardTest {
    @Test
    void primitiveCornersMatchVectorReferenceForCameraRotationAndRoll() {
        Quaternionf cameraRotation = new Quaternionf().rotationYXZ(0.65f, -0.4f, 0.25f);
        WorldMaskBillboard scratch = new WorldMaskBillboard();
        double cx = 12.5, cy = 64.25, cz = -7.75;
        float halfSize = 1.85f;
        float roll = 0.73f;

        scratch.compute(cameraRotation, cx, cy, cz, halfSize, roll);

        Quaternionf camera = new Quaternionf(cameraRotation);
        Vector3f right = new Vector3f(1.0f, 0.0f, 0.0f).rotate(camera);
        Vector3f up = new Vector3f(0.0f, 1.0f, 0.0f).rotate(camera);
        float c = (float) Math.cos(roll);
        float s = (float) Math.sin(roll);
        Vector3f r = new Vector3f(right).mul(c).add(new Vector3f(up).mul(s)).mul(halfSize);
        Vector3f u = new Vector3f(up).mul(c).sub(new Vector3f(right).mul(s)).mul(halfSize);
        Vec3 center = new Vec3(cx, cy, cz);
        Vec3 p0 = center.add(-r.x() - u.x(), -r.y() - u.y(), -r.z() - u.z());
        Vec3 p1 = center.add(r.x() - u.x(), r.y() - u.y(), r.z() - u.z());
        Vec3 p2 = center.add(r.x() + u.x(), r.y() + u.y(), r.z() + u.z());
        Vec3 p3 = center.add(-r.x() + u.x(), -r.y() + u.y(), -r.z() + u.z());

        assertCorner(p0, scratch.p0x(), scratch.p0y(), scratch.p0z());
        assertCorner(p1, scratch.p1x(), scratch.p1y(), scratch.p1z());
        assertCorner(p2, scratch.p2x(), scratch.p2y(), scratch.p2z());
        assertCorner(p3, scratch.p3x(), scratch.p3y(), scratch.p3z());
    }

    @Test
    void scratchReusesInstanceAcrossQueries() {
        Quaternionf rotation = new Quaternionf().rotationY(0.4f);
        WorldMaskBillboard scratch = new WorldMaskBillboard();
        scratch.compute(rotation, 0.0, 0.0, 0.0, 1.0f, 0.0f);
        double p0x = scratch.p0x();
        double p0y = scratch.p0y();
        double p0z = scratch.p0z();
        assertEquals(-p0x, scratch.p1x(), 1.0e-6f);

        scratch.compute(new Quaternionf(), 5.0, -2.0, 8.0, 2.0f, 0.0f);
        assertCorner(new Vec3(3.0, -4.0, 8.0), scratch.p0x(), scratch.p0y(), scratch.p0z());
        assertCorner(new Vec3(7.0, -4.0, 8.0), scratch.p1x(), scratch.p1y(), scratch.p1z());
        assertCorner(new Vec3(7.0, 0.0, 8.0), scratch.p2x(), scratch.p2y(), scratch.p2z());
        assertCorner(new Vec3(3.0, 0.0, 8.0), scratch.p3x(), scratch.p3y(), scratch.p3z());
    }

    private static void assertCorner(Vec3 expected, double x, double y, double z) {
        assertEquals(expected.x, x, 1.0e-5);
        assertEquals(expected.y, y, 1.0e-5);
        assertEquals(expected.z, z, 1.0e-5);
    }
}
