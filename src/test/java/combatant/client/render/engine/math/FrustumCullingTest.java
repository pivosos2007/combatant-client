/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.math;

import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.renderer.Renderer3D;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class FrustumCullingTest {
    @Test
    void primitiveIntersectionMatchesVanillaFrustumAabbTests() throws Exception {
        Frustum frustum = cameraFrustum();
        FrustumIntersection intersection = intersection(frustum);
        double camX = frustum.getCamX();
        double camY = frustum.getCamY();
        double camZ = frustum.getCamZ();
        int visible = 0;
        int hidden = 0;

        for (int x = -24; x <= 24; x += 6) {
            for (int y = -12; y <= 12; y += 6) {
                for (int z = -48; z <= 12; z += 6) {
                    double minX = 4.0 + x - 1.5;
                    double minY = 7.0 + y - 1.5;
                    double minZ = -3.0 + z - 1.5;
                    double maxX = 4.0 + x + 1.5;
                    double maxY = 7.0 + y + 1.5;
                    double maxZ = -3.0 + z + 1.5;
                    boolean expected = frustum.isVisible(new AABB(minX, minY, minZ, maxX, maxY, maxZ));
                    assertEquals(expected, FrustumCulling.isVisible(intersection, camX, camY, camZ,
                                    minX, minY, minZ, maxX, maxY, maxZ),
                            "primitive direct test must match vanilla Frustum.isVisible");
                    assertEquals(expected, FrustumCulling.isVisible(frustum,
                                    minX, minY, minZ, maxX, maxY, maxZ),
                            "public primitive test must match vanilla Frustum.isVisible");
                    if (expected) visible++;
                    else hidden++;
                }
            }
        }
        assertTrue(visible > 0, "grid must contain visible boxes");
        assertTrue(hidden > 0, "grid must contain culled boxes");

        double[][] edgeCases = {
                {4.0, 7.0, -3.0, 4.0, 7.0, -3.0},
                {-1000.0, -1000.0, -1000.0, 1000.0, 1000.0, 1000.0},
                {4.0, 7.0, -3.04, 4.0, 7.0, -2.96},
                {4.0, 7.0, -100.0, 4.0, 7.0, -90.0},
                {4.0, 7.0, -3.0, 4.0, 7.0, -3.0}
        };
        for (double[] box : edgeCases) {
            boolean expected = frustum.isVisible(new AABB(box[0], box[1], box[2], box[3], box[4], box[5]));
            assertEquals(expected, FrustumCulling.isVisible(intersection, camX, camY, camZ,
                            box[0], box[1], box[2], box[3], box[4], box[5]),
                    "edge case must match vanilla for " + java.util.Arrays.toString(box));
            assertEquals(expected, FrustumCulling.isVisible(frustum,
                            box[0], box[1], box[2], box[3], box[4], box[5]),
                    "public edge case must match vanilla for " + java.util.Arrays.toString(box));
        }
        assertTrue(FrustumCulling.isVisible(null, 0.0, 0.0, 0.0, 1.0, 1.0, 1.0));
    }

    @Test
    void rendererPrimitiveCullingMatchesAabbOverloadAndNullFrustum() {
        Frustum previous = RenderState.frustum;
        try {
            RenderState.frustum = null;
            assertTrue(Renderer3D.Culling.isInFrustum(0.0, 0.0, 0.0, 1.0, 1.0, 1.0));
            assertTrue(Renderer3D.Culling.isInFrustum((AABB) null));

            RenderState.frustum = cameraFrustum();
            boolean visible = false;
            boolean hidden = false;
            for (int z = -48; z <= 12; z += 5) {
                double minX = 3.0;
                double minY = 6.0;
                double minZ = -3.0 + z;
                double maxX = 5.0;
                double maxY = 8.0;
                double maxZ = minZ + 1.5;
                boolean primitive = Renderer3D.Culling.isInFrustum(minX, minY, minZ, maxX, maxY, maxZ);
                boolean boxed = Renderer3D.Culling.isInFrustum(new AABB(minX, minY, minZ, maxX, maxY, maxZ));
                assertEquals(boxed, primitive, "primitive and AABB culling must agree");
                if (primitive) visible = true;
                else hidden = true;
            }
            assertTrue(visible, "offset grid must contain visible boxes");
            assertTrue(hidden, "offset grid must contain culled boxes");
            assertFalse(Renderer3D.Culling.isInFrustum(4.0, 7.0, 40.0, 5.0, 8.0, 41.0));
        } finally {
            RenderState.frustum = previous;
        }
    }

    private static Frustum cameraFrustum() {
        Matrix4f view = new Matrix4f().rotateX(0.35f).rotateY(-0.6f);
        Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70.0),
                16.0f / 9.0f, 0.05f, 64.0f);
        Frustum frustum = new Frustum(view, projection);
        frustum.prepare(4.0, 7.0, -3.0);
        return frustum;
    }

    private static FrustumIntersection intersection(Frustum frustum) throws Exception {
        Field field = Frustum.class.getDeclaredField("intersection");
        field.setAccessible(true);
        return (FrustumIntersection) field.get(frustum);
    }
}
