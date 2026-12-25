/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.scene.visibility;

import combatant.client.render.engine.core.RenderFrameContext;
import combatant.client.render.engine.core.RenderPhase;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SceneViewContextProjectionTest {
    private static final Vec3 CAMERA = new Vec3(10.0, 64.0, -4.0);

    @Test
    void projectedSphereRadiusMatchesVectorReference() {
        Matrix4f view = new Matrix4f().translate((float) -CAMERA.x, (float) -CAMERA.y, (float) -CAMERA.z)
                .rotateX(0.35f).rotateY(-0.7f);
        Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70.0), 16.0f / 9.0f, 0.05f, 256.0f);
        var context = SceneViewContext.secondary(1L, SceneViewType.DEBUG, CAMERA,
                view, projection, 1920, 1080, false);

        double[][] samples = {
                {12.0, 65.0, -2.0, 1.5},
                {10.0, 64.0, -4.0, 1.0},
                {40.0, 70.0, -30.0, 3.0},
                {10.0, 64.0, 20.0, 2.0},
                {12.0, 65.0, -2.0, 0.0},
                {12.0, 65.0, -2.0, -4.0},
        };
        for (double[] sample : samples) {
            float expected = reference(context, view, projection, sample[0], sample[1], sample[2], sample[3]);
            float actual = context.projectedSphereRadiusPixels(sample[0], sample[1], sample[2], sample[3]);
            if (Float.isInfinite(expected)) {
                assertTrue(Float.isInfinite(actual) && actual > 0.0f);
            } else {
                assertEquals(expected, actual, Math.abs(expected) * 1.0e-6f + 1.0e-4f);
            }
        }
    }

    @Test
    void missingStableProjectionStaysInfinite() {
        var frame = new RenderFrameContext(2L, 0.5f, 1.0f, 1.0f, RenderPhase.NONE,
                null, null, null, null, null, null, null, null, null);
        var context = SceneViewContext.primary(frame, null);
        assertTrue(!context.stableProjectionAvailable());
        assertTrue(Float.isInfinite(context.projectedSphereDiameterPixels(12.0, 65.0, -2.0, 1.0)));
    }

    private static float reference(SceneViewContext context, Matrix4f view, Matrix4f projection,
                                   double x, double y, double z, double radius) {
        Vector4f vector = new Vector4f(
                (float) (x - CAMERA.x), (float) (y - CAMERA.y), (float) (z - CAMERA.z), 1.0f);
        view.transform(vector);
        projection.transform(vector);
        float w = Math.abs(vector.w);
        if (!(w > 1.0e-6f) || !Float.isFinite(w)) return Float.POSITIVE_INFINITY;
        float pixelsPerUnitX = Math.abs(projection.m00()) * 1920 * 0.5f / w;
        float pixelsPerUnitY = Math.abs(projection.m11()) * 1080 * 0.5f / w;
        return (float) (Math.max(0.0, radius) * Math.max(pixelsPerUnitX, pixelsPerUnitY));
    }
}
