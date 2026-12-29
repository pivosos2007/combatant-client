/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.trail;

import combatant.client.render.helpers.PlayerPoseCapture;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class EnergyTrailTest {
    private static final EnergyTrail.Options OPTIONS =
            new EnergyTrail.Options(1.0f, 1.0f, 0.35f, 0.0f, 0.0f, 1.0f);

    private static PlayerPoseCapture.Pose pose(long captureNanos, double x, double y, double z) {
        PlayerPoseCapture.Part[] parts = new PlayerPoseCapture.Part[PlayerPoseCapture.PartId.values().length];
        for (PlayerPoseCapture.PartId id : PlayerPoseCapture.PartId.values()) {
            parts[id.ordinal()] = new PlayerPoseCapture.Part(id, new Matrix4f(),
                    0f, 0f, 0f, 0f, 0f, 0f);
        }
        parts[PlayerPoseCapture.PartId.BODY.ordinal()] = new PlayerPoseCapture.Part(
                PlayerPoseCapture.PartId.BODY, new Matrix4f(),
                0f, 0f, 0f, 0.25f, 0.25f, 0.25f);
        return new PlayerPoseCapture.Pose(42, new Vec3(x, y, z), captureNanos, parts);
    }

    @Test
    void interpolatesSampleOriginsAndBoundsWithoutVectorChurn() {
        EnergyTrail trail = new EnergyTrail();
        trail.update(pose(1L, 0.0, 64.0, 0.0), 1.0, 0.55f, OPTIONS);
        assertFalse(trail.hasHistory(1.0, 1.0f));

        trail.update(pose(2L, 0.1, 64.0, 0.0), 1.2, 0.55f, OPTIONS);
        assertTrue(trail.hasHistory(1.2, 1.0f));
        AABB bounds = trail.bounds(0.5f);
        assertEquals(-0.475, bounds.minX, 1e-4);
        assertEquals(0.6, bounds.maxX, 1e-4);
        assertEquals(63.5, bounds.minY, 1e-4);
        assertEquals(67.0, bounds.maxY, 1e-4);
        assertEquals(-0.5, bounds.minZ, 1e-4);
        assertEquals(0.5, bounds.maxZ, 1e-4);

        assertFalse(trail.hasHistory(2.3, 1.0f));
        trail.update(pose(3L, 5.0, 64.0, 0.0), 2.4, 0.55f, OPTIONS);
        assertFalse(trail.hasHistory(2.4, 1.0f));
    }
}
