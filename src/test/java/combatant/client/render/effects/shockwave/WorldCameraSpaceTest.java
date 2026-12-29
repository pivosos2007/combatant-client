/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.effects.shockwave;

import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class WorldCameraSpaceTest {
    @Test
    void relativeVectorAndDistanceMatchSubtractionAcrossSamples() {
        Vec3[][] samples = {
                {new Vec3(0.0, 0.0, 0.0), new Vec3(0.0, 0.0, 0.0)},
                {new Vec3(125.5, 64.25, -33.75), new Vec3(120.0, 70.0, -30.0)},
                {new Vec3(-2.0, -64.0, 8.0), new Vec3(-7.5, -60.25, 2.0)},
                {new Vec3(0.25, 0.5, -0.75), new Vec3(-0.25, -0.5, 0.75)}
        };
        for (Vec3[] sample : samples) {
            Vec3 point = sample[0], camera = sample[1];
            Vec3 relative = point.subtract(camera);
            Vector4f out = new Vector4f();
            double distance = WorldCameraSpace.setRelative(out, point, camera);
            assertEquals((float) relative.x, out.x, 0f);
            assertEquals((float) relative.y, out.y, 0f);
            assertEquals((float) relative.z, out.z, 0f);
            assertEquals(1.0f, out.w, 0f);
            assertEquals(relative.length(), distance, 1e-12);
        }
    }

    @Test
    void relativeSubtractionHappensBeforeFloatNarrowingForLargeWorldCoordinates() {
        Vec3 camera = new Vec3(30_000_000.25, 64.5, -30_000_000.75);
        Vec3 point = new Vec3(camera.x + 0.25, camera.y + 1.5, camera.z - 0.75);
        Vec3 relative = point.subtract(camera);
        Vector4f out = new Vector4f();

        double distance = WorldCameraSpace.setRelative(out, point, camera);

        assertEquals(0.25f, out.x, 0f);
        assertEquals(1.5f, out.y, 0f);
        assertEquals(-0.75f, out.z, 0f);
        assertEquals(1.0f, out.w, 0f);
        assertEquals(relative.length(), distance, 1e-12);
    }
}
