/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.module.modules.visuals;

import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.temporal.TemporalJitterSequence;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector4f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class MotionBlurReprojectionTest {
    private static final int WIDTH = 1920;
    private static final int HEIGHT = 1080;
    private static final float EPSILON = 2e-6f;
    private static final Vector2f CURRENT_JITTER = new Vector2f(0.42f, -0.31f);
    private static final Vector2f PREVIOUS_JITTER = new Vector2f(-0.25f, 0.49f);

    @AfterEach
    void clearMatrices() {
        CombatantWorldMatrices.reset();
    }

    @Test
    void stationarySurfaceDoesNotMoveWithRasterJitterOrViewTranslation() {
        for (boolean zeroToOne : new boolean[]{false, true}) {
            Matrix4f projection = reversedProjection(1.0f, zeroToOne);
            Matrix4f view = new Matrix4f().translation(0.24f, -0.16f, 0.1f).rotateY(0.03f);
            var previous = frame(1, projection, view, PREVIOUS_JITTER, Vec3.ZERO);
            var current = frame(2, projection, view, CURRENT_JITTER, Vec3.ZERO);
            Vector4f point = new Vector4f(1.2f, -0.5f, -8.0f, 1.0f);
            assertStationary(current, previous, point, zeroToOne);
            // Enabling or disabling TAA must not become camera motion either.
            var noJitter = frame(3, projection, view, new Vector2f(), Vec3.ZERO);
            assertStationary(noJitter, current, point, zeroToOne);
            assertStationary(current, noJitter, point, zeroToOne);
        }
    }

    @Test
    void movingCameraAndProjectionMatchStableSurfaceMotionWithReversedDepth() {
        for (boolean zeroToOne : new boolean[]{false, true}) {
            Matrix4f previousProjection = reversedProjection(1.1f, zeroToOne);
            Matrix4f currentProjection = reversedProjection(0.95f, zeroToOne);
            Matrix4f previousView = new Matrix4f().translation(-0.1f, 0.2f, 0.0f).rotateY(-0.03f);
            Matrix4f currentView = new Matrix4f().translation(0.3f, -0.1f, 0.05f).rotateY(0.08f);
            Vec3 previousOrigin = new Vec3(100.0, 40.0, 20.0);
            Vec3 currentOrigin = previousOrigin.add(0.4, -0.2, 0.15);
            var previous = frame(1, previousProjection, previousView, PREVIOUS_JITTER, previousOrigin);
            var current = frame(2, currentProjection, currentView, CURRENT_JITTER, currentOrigin);
            Vector4f point = new Vector4f(1.1f, 0.5f, -6.0f, 1.0f);
            Vec3 delta = currentOrigin.subtract(previousOrigin);
            Vector4f previousPoint = new Vector4f(point).add((float) delta.x, (float) delta.y, (float) delta.z, 0.0f);
            Vector2f expected = uv(new Vector4f(point).mul(currentView).mul(currentProjection))
                    .sub(uv(previousPoint.mul(previousView).mul(previousProjection)));
            Vector2f actual = reconstructedVelocity(current, previous, point, zeroToOne);
            assertTrue(expected.length() > 0.01f);
            assertEquals(expected.x, actual.x, EPSILON);
            assertEquals(expected.y, actual.y, EPSILON);
        }
    }

    private static void assertStationary(MotionBlurHistory.Frame current, MotionBlurHistory.Frame previous,
                                         Vector4f point, boolean zeroToOne) {
        Vector2f velocity = reconstructedVelocity(current, previous, point, zeroToOne);
        assertEquals(0.0f, velocity.x, EPSILON);
        assertEquals(0.0f, velocity.y, EPSILON);
    }

    private static Matrix4f reversedProjection(float fov, boolean zeroToOne) {
        return new Matrix4f().perspective(fov, (float) WIDTH / HEIGHT, 200.0f, 0.1f, zeroToOne);
    }

    private static MotionBlurHistory.Frame frame(long id, Matrix4f stable, Matrix4f view,
                                                 Vector2f jitter, Vec3 origin) {
        Matrix4f raster = TemporalJitterSequence.apply(stable, jitter, WIDTH, HEIGHT);
        CombatantWorldMatrices.capture(view, raster, stable, stable, jitter, origin);
        return new MotionBlurHistory.Frame(id, null, null, null, null, null, GpuFormat.RGBA8_UNORM,
                WIDTH, HEIGHT, CombatantWorldMatrices.snapshot());
    }

    /** CPU reference for velocity_camera.comp; projection selection uses the production frame API. */
    private static Vector2f reconstructedVelocity(MotionBlurHistory.Frame current, MotionBlurHistory.Frame previous,
                                                   Vector4f point, boolean zeroToOne) {
        Matrix4f view = current.matrices().copyPosition(new Matrix4f());
        Matrix4f raster = current.rasterProjection();
        Matrix4f capturedRaster = current.matrices().copyProjection(CombatantWorldMatrices.Projection.RENDER, new Matrix4f());
        Vector4f clip = new Vector4f(point).mul(view).mul(capturedRaster);
        Vector2f currentUv = uv(clip);
        float ndcZ = clip.z / clip.w;
        float depth = zeroToOne ? ndcZ : ndcZ * 0.5f + 0.5f;
        assertTrue(depth > 0.0f && depth < 1.0f);
        Vector4f reconstructed = new Vector4f(currentUv.x * 2.0f - 1.0f,
                currentUv.y * 2.0f - 1.0f, zeroToOne ? depth : depth * 2.0f - 1.0f, 1.0f)
                .mul(new Matrix4f(raster).invert());
        reconstructed.div(reconstructed.w).mul(new Matrix4f(view).invert());
        Vec3 delta = current.matrices().cameraPosition().subtract(previous.matrices().cameraPosition());
        reconstructed.add((float) delta.x, (float) delta.y, (float) delta.z, 0.0f);
        reconstructed.mul(previous.matrices().copyPosition(new Matrix4f()))
                .mul(current.reprojectionProjection(previous));
        return currentUv.sub(uv(reconstructed));
    }

    private static Vector2f uv(Vector4f clip) {
        return new Vector2f(clip.x / clip.w * 0.5f + 0.5f, clip.y / clip.w * 0.5f + 0.5f);
    }
}
