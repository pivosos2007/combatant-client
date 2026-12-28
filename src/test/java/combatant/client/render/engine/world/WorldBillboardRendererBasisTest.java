/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.world;

import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

final class WorldBillboardRendererBasisTest {
    @Test
    void currentBasisCachesPerSnapshotAndMatchesInversePosition() {
        try {
            CombatantWorldMatrices.reset();
            Matrix4f position = new Matrix4f().rotationY((float) Math.PI / 2f);
            CombatantWorldMatrices.capture(position, new Matrix4f(), new Matrix4f());
            var first = WorldBillboardRenderer.currentBasis();
            assertSame(first, WorldBillboardRenderer.currentBasis());

            Matrix4f inverse = new Matrix4f(position).invert();
            Vector3f right = inverse.transformDirection(new Vector3f(1f, 0f, 0f)).normalize();
            Vector3f down = inverse.transformDirection(new Vector3f(0f, -1f, 0f)).normalize();
            assertVector(right, first.right());
            assertVector(down, first.down());

            CombatantWorldMatrices.capture(position, new Matrix4f().translation(0f, 0f, 1f), new Matrix4f());
            var second = WorldBillboardRenderer.currentBasis();
            assertNotSame(first, second);
            assertSame(second, WorldBillboardRenderer.currentBasis());
            assertVector(right, second.right());
            assertVector(down, second.down());
        } finally {
            CombatantWorldMatrices.reset();
        }
    }

    @Test
    void currentBasisFallsBackToCameraRotationWithoutSnapshot() {
        Quaternionf previous = new Quaternionf(RenderState.cameraRotation);
        try {
            CombatantWorldMatrices.reset();
            RenderState.cameraRotation.identity().rotateY((float) Math.PI / 2f);
            var basis = WorldBillboardRenderer.currentBasis();
            Vector3f right = new Vector3f(1f, 0f, 0f).rotate(RenderState.cameraRotation).normalize();
            Vector3f up = new Vector3f(0f, 1f, 0f).rotate(RenderState.cameraRotation).normalize();
            assertVector(right, basis.right());
            assertEquals(-up.x, (float) basis.down().x, 1.0e-5f);
            assertEquals(-up.y, (float) basis.down().y, 1.0e-5f);
            assertEquals(-up.z, (float) basis.down().z, 1.0e-5f);
        } finally {
            RenderState.cameraRotation.set(previous);
            CombatantWorldMatrices.reset();
        }
    }

    private static void assertVector(Vector3f expected, Vec3 actual) {
        assertEquals(expected.x, (float) actual.x, 1.0e-5f);
        assertEquals(expected.y, (float) actual.y, 1.0e-5f);
        assertEquals(expected.z, (float) actual.z, 1.0e-5f);
    }
}
