/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.mask;

import combatant.client.render.engine.RenderState;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class WorldPostProcessMasksCullingTest {
    @Test
    void quadAndSphereHelpersUsePrimitiveFrustumBounds() {
        Frustum previous = RenderState.frustum;
        Frustum frustum = cameraLookingNegativeZ();
        try {
            RenderState.frustum = frustum;
            assertTrue(WorldPostProcessMasks.sphereVisible(0.0, 0.0, -5.0, 1.0f));
            assertFalse(WorldPostProcessMasks.sphereVisible(0.0, 0.0, 5.0, 1.0f));
            assertFalse(WorldPostProcessMasks.sphereVisible(100.0, 0.0, -5.0, 1.0f));

            assertTrue(WorldPostProcessMasks.quadVisible(
                    -1.0, -1.0, -5.0,
                    1.0, -1.0, -5.0,
                    1.0, 1.0, -5.0,
                    -1.0, 1.0, -5.0));
            assertFalse(WorldPostProcessMasks.quadVisible(
                    -1.0, -1.0, 5.0,
                    1.0, -1.0, 5.0,
                    1.0, 1.0, 5.0,
                    -1.0, 1.0, 5.0));

            RenderState.frustum = null;
            assertTrue(WorldPostProcessMasks.sphereVisible(0.0, 0.0, 5.0, 1.0f));
            assertTrue(WorldPostProcessMasks.quadVisible(
                    1.0, 1.0, 1.0, -1.0, -1.0, 1.0, 1.0, -1.0, -1.0, -1.0, 1.0, -1.0));
        } finally {
            RenderState.frustum = previous;
        }
    }

    private static Frustum cameraLookingNegativeZ() {
        Matrix4f view = new Matrix4f();
        Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70.0),
                16.0f / 9.0f, 0.05f, 256.0f);
        Frustum frustum = new Frustum(view, projection);
        frustum.prepare(0.0, 0.0, 0.0);
        return frustum;
    }
}
