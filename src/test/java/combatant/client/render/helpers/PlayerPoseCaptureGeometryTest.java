/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.helpers;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class PlayerPoseCaptureGeometryTest {
    @Test
    void worldAndCornerHelpersMatchReferenceTransformsWithoutAllocations() {
        Matrix4f frame = new Matrix4f()
                .translation(1.5f, -2.0f, 3.25f)
                .rotateY(0.4f)
                .rotateX(-0.25f)
                .scale(1.25f, 0.75f, 1.1f);
        var part = new PlayerPoseCapture.Part(PlayerPoseCapture.PartId.HEAD, frame,
                -0.25f, -0.5f, -0.125f, 0.25f, 0.5f, 0.125f);
        var origin = new Vec3(10.5, -64.25, 3.75);
        var pose = new PlayerPoseCapture.Pose(7, origin, 123L,
                new PlayerPoseCapture.Part[]{part});

        float[][] samples = {
                {0f, 0f, 0f},
                {part.centerX(), part.minY(), part.centerZ()},
                {part.maxX(), part.maxY(), part.maxZ()},
                {-0.125f, 0.375f, 0.2f}
        };
        double[] destination = new double[7];
        destination[0] = 42.0;
        for (float[] sample : samples) {
            Vector3f expected = frame.transformPosition(sample[0], sample[1], sample[2], new Vector3f());
            Vec3 world = pose.world(part, sample[0], sample[1], sample[2]);
            assertEquals(origin.x + expected.x, world.x, 0.0);
            assertEquals(origin.y + expected.y, world.y, 0.0);
            assertEquals(origin.z + expected.z, world.z, 0.0);

            pose.writeWorld(part, sample[0], sample[1], sample[2], destination, 2);
            assertEquals(world.x, destination[2], 0.0);
            assertEquals(world.y, destination[3], 0.0);
            assertEquals(world.z, destination[4], 0.0);
        }
        assertEquals(42.0, destination[0], 0.0);

        double[] corners = new double[24];
        pose.corners(part, corners);
        for (int i = 0; i < 8; i++) {
            float x = (i & 1) == 0 ? part.minX() : part.maxX();
            float y = (i & 2) == 0 ? part.minY() : part.maxY();
            float z = (i & 4) == 0 ? part.minZ() : part.maxZ();
            Vector3f expected = frame.transformPosition(x, y, z, new Vector3f());
            assertEquals(origin.x + expected.x, corners[i * 3], 0.0);
            assertEquals(origin.y + expected.y, corners[i * 3 + 1], 0.0);
            assertEquals(origin.z + expected.z, corners[i * 3 + 2], 0.0);
        }
    }
}
