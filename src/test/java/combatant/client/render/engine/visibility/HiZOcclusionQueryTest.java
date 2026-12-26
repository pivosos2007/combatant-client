/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.visibility;

import combatant.client.render.engine.scene.visibility.SceneViewContext;
import combatant.client.render.engine.scene.visibility.SceneViewType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class HiZOcclusionQueryTest {
    private static final int WIDTH = 64;
    private static final int HEIGHT = 64;
    private static final Vec3 CAMERA = Vec3.ZERO;

    @Test
    void fullyCoveredBoxBehindOccluderIsOccluded() {
        HiZDepthPyramid pyramid = pyramid(0.8f, HiZDepthPyramid.Convention.REVERSED_Z);
        SceneViewContext view = view(HiZDepthPyramid.Convention.REVERSED_Z, false);
        // Reversed-Z receiver at z=50..51 has depth ~0.5, behind occluders at 0.8.
        assertTrue(HiZOcclusionQuery.isOccluded(pyramid, view,
                new AABB(-1.0, -1.0, 50.0, 1.0, 1.0, 51.0), 0.0f));
    }

    @Test
    void holeOrPartialCoverageInProjectedRectFailsOpen() {
        HiZDepthPyramid solid = pyramid(0.8f, HiZDepthPyramid.Convention.REVERSED_Z);
        float[] depth = new float[WIDTH * HEIGHT];
        Arrays.fill(depth, 0.8f);
        // Clear the right half of the box footprint so part of it has no occluder.
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 40; x < WIDTH; x++) depth[y * WIDTH + x] = 0.0f;
        }
        HiZDepthPyramid partial = HiZDepthPyramid.build(WIDTH, HEIGHT, depth,
                HiZDepthPyramid.Convention.REVERSED_Z);
        SceneViewContext view = view(HiZDepthPyramid.Convention.REVERSED_Z, false);

        assertTrue(HiZOcclusionQuery.isOccluded(solid, view,
                new AABB(-1.0, -1.0, 50.0, 1.0, 1.0, 51.0), 0.0f));
        assertFalse(HiZOcclusionQuery.isOccluded(partial, view,
                new AABB(0.0, -1.0, 50.0, 5.5, 1.0, 51.0), 0.0f));
    }

    @Test
    void boxInFrontOfOccluderIsNotOccluded() {
        HiZDepthPyramid pyramid = pyramid(0.8f, HiZDepthPyramid.Convention.REVERSED_Z);
        SceneViewContext view = view(HiZDepthPyramid.Convention.REVERSED_Z, false);
        // Receiver at z=10..11 has depth ~0.9, nearer than the 0.8 scene tile.
        assertFalse(HiZOcclusionQuery.isOccluded(pyramid, view,
                new AABB(-1.0, -1.0, 10.0, 1.0, 1.0, 11.0), 0.0f));
    }

    @Test
    void nearPlaneCrossingAndOffscreenBoxesFailOpen() {
        HiZDepthPyramid pyramid = pyramid(0.8f, HiZDepthPyramid.Convention.REVERSED_Z);
        SceneViewContext view = view(HiZDepthPyramid.Convention.REVERSED_Z, false);

        assertFalse(HiZOcclusionQuery.isOccluded(pyramid, view,
                new AABB(-1.0, -1.0, 0.5, 1.0, 1.0, 50.0), 0.0f));
        assertFalse(HiZOcclusionQuery.isOccluded(pyramid, view,
                new AABB(20.0, -1.0, 50.0, 22.0, 1.0, 51.0), 0.0f));
    }

    @Test
    void forwardZConventionUsesFarthestDepthComparison() {
        float[] depth = new float[WIDTH * HEIGHT];
        Arrays.fill(depth, 0.2f);
        HiZDepthPyramid pyramid = HiZDepthPyramid.build(WIDTH, HEIGHT, depth,
                HiZDepthPyramid.Convention.FORWARD_Z);
        SceneViewContext view = view(HiZDepthPyramid.Convention.FORWARD_Z, false);
        // Forward-Z z=50..51 maps to depth ~0.5, behind occluders at 0.2.
        assertTrue(HiZOcclusionQuery.isOccluded(pyramid, view,
                new AABB(-1.0, -1.0, 50.0, 1.0, 1.0, 51.0), 0.0f));
        assertFalse(HiZOcclusionQuery.isOccluded(pyramid, view,
                new AABB(-1.0, -1.0, 10.0, 1.0, 1.0, 11.0), 0.0f));
    }

    @Test
    void zeroToOneClipDepthIsMappedCorrectly() {
        float[] depth = new float[WIDTH * HEIGHT];
        Arrays.fill(depth, 0.8f);
        HiZDepthPyramid pyramid = HiZDepthPyramid.build(WIDTH, HEIGHT, depth,
                HiZDepthPyramid.Convention.REVERSED_Z);
        SceneViewContext view = view(HiZDepthPyramid.Convention.REVERSED_Z, true);
        assertTrue(HiZOcclusionQuery.isOccluded(pyramid, view,
                new AABB(-1.0, -1.0, 50.0, 1.0, 1.0, 51.0), 0.0f));
    }

    @Test
    void paddingExpandsCoverageConservatively() {
        float[] depth = new float[WIDTH * HEIGHT];
        Arrays.fill(depth, 0.8f);
        // Clear pixels just outside the sampled tile footprint of the exact projected box.
        for (int y = 25; y <= 38; y++) {
            for (int x = 40; x <= 43; x++) depth[y * WIDTH + x] = 0.0f;
        }
        HiZDepthPyramid pyramid = HiZDepthPyramid.build(WIDTH, HEIGHT, depth,
                HiZDepthPyramid.Convention.REVERSED_Z);
        SceneViewContext view = view(HiZDepthPyramid.Convention.REVERSED_Z, false);
        AABB box = new AABB(-1.0, -1.0, 50.0, 1.0, 1.0, 51.0);
        assertTrue(HiZOcclusionQuery.isOccluded(pyramid, view, box, 0.0f));
        assertFalse(HiZOcclusionQuery.isOccluded(pyramid, view, box, 8.0f));
    }

    @Test
    void invalidInputsAndMismatchedViewportFailOpen() {
        HiZDepthPyramid pyramid = pyramid(0.8f, HiZDepthPyramid.Convention.REVERSED_Z);
        SceneViewContext view = view(HiZDepthPyramid.Convention.REVERSED_Z, false);
        AABB box = new AABB(-1.0, -1.0, 50.0, 1.0, 1.0, 51.0);

        assertFalse(HiZOcclusionQuery.isOccluded(null, view, box, 0.0f));
        assertFalse(HiZOcclusionQuery.isOccluded(pyramid, null, box, 0.0f));
        assertFalse(HiZOcclusionQuery.isOccluded(pyramid, view, null, 0.0f));
        assertFalse(HiZOcclusionQuery.isOccluded(pyramid, view,
                new AABB(Double.NaN, 0, 0, 1, 1, 1), 0.0f));
        assertFalse(HiZOcclusionQuery.isOccluded(pyramid, view, box, -1.0f));
        assertFalse(HiZOcclusionQuery.isOccluded(pyramid, view, box, Float.NaN));
        SceneViewContext mismatched = SceneViewContext.secondary(1L, SceneViewType.DEBUG, CAMERA,
                new Matrix4f(), projection(HiZDepthPyramid.Convention.REVERSED_Z, true),
                32, 32, true);
        assertFalse(HiZOcclusionQuery.isOccluded(pyramid, mismatched, box, 0.0f));
    }

    private static HiZDepthPyramid pyramid(float value, HiZDepthPyramid.Convention convention) {
        float[] depth = new float[WIDTH * HEIGHT];
        Arrays.fill(depth, value);
        return HiZDepthPyramid.build(WIDTH, HEIGHT, depth, convention);
    }

    private static SceneViewContext view(HiZDepthPyramid.Convention convention, boolean zeroToOne) {
        return SceneViewContext.secondary(1L, SceneViewType.DEBUG, CAMERA,
                new Matrix4f(), projection(convention, zeroToOne), WIDTH, HEIGHT, zeroToOne);
    }

    /**
     * Orthographic camera along +z spanning world [-10,10] in x/y with near=1, far=100.
     * screen x=0.2*x and y=0.2*y map into NDC [-1,1]; depth is linear in z.
     */
    private static Matrix4f projection(HiZDepthPyramid.Convention convention, boolean zeroToOne) {
        float near = 1.0f;
        float far = 100.0f;
        Matrix4f projection = new Matrix4f();
        projection.m00(0.2f).m11(0.2f);
        if (zeroToOne) {
            if (convention == HiZDepthPyramid.Convention.REVERSED_Z) {
                projection.m22(-1.0f / (far - near)).m32(far / (far - near));
            } else {
                projection.m22(1.0f / (far - near)).m32(-near / (far - near));
            }
        } else {
            // Map depth to [-1,1] NDC; the same linear window-depth values result after *0.5+0.5.
            if (convention == HiZDepthPyramid.Convention.REVERSED_Z) {
                projection.m22(-2.0f / (far - near)).m32((far + near) / (far - near));
            } else {
                projection.m22(2.0f / (far - near)).m32(-(far + near) / (far - near));
            }
        }
        return projection;
    }
}
