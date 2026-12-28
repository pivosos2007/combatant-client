/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess;

import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class WorldPostProcessRegionTest {
    @Test
    void projectedBoxMatchesJomlCornerReferenceAndPaddingClipsToTarget() {
        Matrix4f viewProjection = new Matrix4f().perspective((float) Math.toRadians(90.0), 1.0f, 0.1f, 100.0f);
        Vec3 camera = new Vec3(10.0, 20.0, 30.0);
        AABB bounds = new AABB(9.0, 19.0, 19.0, 11.0, 21.0, 21.0);
        NativeDrawScissor expected = reference(viewProjection, camera, bounds, 800, 600, 0.0);
        assertEquals(expected, WorldPostProcessRegion.project(viewProjection, camera, bounds, 800, 600, 0.0));

        NativeDrawScissor padded = WorldPostProcessRegion.project(viewProjection, camera, bounds, 800, 600, 5.0);
        assertEquals(new NativeDrawScissor(
                Math.max(0, expected.x() - 5),
                Math.max(0, expected.y() - 5),
                Math.min(800, expected.x() + expected.width() + 5) - Math.max(0, expected.x() - 5),
                Math.min(600, expected.y() + expected.height() + 5) - Math.max(0, expected.y() - 5)
        ), padded);
        assertTrue(WorldPostProcessRegion.coversTarget(new NativeDrawScissor(0, 0, 800, 600), 800, 600));
        assertFalse(WorldPostProcessRegion.coversTarget(expected, 800, 600));
    }

    @Test
    void primitiveBoundsProjectionMatchesBoxOverloadAndKeepsFailOpenRules() {
        Matrix4f viewProjection = new Matrix4f().perspective((float) Math.toRadians(90.0), 1.0f, 0.1f, 100.0f);
        Vec3 camera = new Vec3(10.0, 20.0, 30.0);
        AABB bounds = new AABB(9.0, 19.0, 19.0, 11.0, 21.0, 21.0);
        for (double padding : new double[]{0.0, 2.0, 5.0}) {
            assertEquals(WorldPostProcessRegion.project(viewProjection, camera, bounds, 800, 600, padding),
                    WorldPostProcessRegion.project(viewProjection, camera,
                            bounds.minX, bounds.minY, bounds.minZ,
                            bounds.maxX, bounds.maxY, bounds.maxZ,
                            800, 600, padding));
        }
        assertNull(WorldPostProcessRegion.project(viewProjection, camera,
                Double.NaN, 19.0, 19.0, 11.0, 21.0, 21.0, 800, 600, 0.0));
        assertNull(WorldPostProcessRegion.project(viewProjection, Vec3.ZERO,
                -1.0, -1.0, 2.0, 1.0, 1.0, 3.0, 800, 600, 0.0));
        assertNull(WorldPostProcessRegion.project(viewProjection, Vec3.ZERO,
                -1.0, -1.0, -1.0, 1.0, 1.0, 1.0, 800, 600, 0.0));
        assertTrue(WorldPostProcessRegion.project(viewProjection, Vec3.ZERO,
                100.0, 0.0, -20.0, 101.0, 1.0, -19.0, 800, 600, 1.0).empty());
        assertNull(WorldPostProcessRegion.project(null, camera,
                -1.0, -1.0, -2.0, 1.0, 1.0, -1.0, 100, 100, 0.0));
        assertNull(WorldPostProcessRegion.project(viewProjection, null,
                -1.0, -1.0, -2.0, 1.0, 1.0, -1.0, 100, 100, 0.0));
        assertNull(WorldPostProcessRegion.project(viewProjection, camera,
                -1.0, -1.0, -2.0, 1.0, 1.0, -1.0, 0, 100, 0.0));
        assertNull(WorldPostProcessRegion.project(viewProjection, camera,
                -1.0, -1.0, -2.0, 1.0, 1.0, -1.0, 100, 100, -1.0));
    }

    @Test
    void scaleToRoundsOutwardPadsAndRejectsInvalidMapping() {
        NativeDrawScissor region = new NativeDrawScissor(10, 20, 30, 40);
        assertEquals(new NativeDrawScissor(2, 5, 8, 10),
                WorldPostProcessRegion.scaleTo(region, 800, 600, 200, 150, 0));
        assertEquals(new NativeDrawScissor(0, 3, 12, 14),
                WorldPostProcessRegion.scaleTo(region, 800, 600, 200, 150, 2));
        assertTrue(WorldPostProcessRegion.scaleTo(new NativeDrawScissor(0, 0, 0, 0),
                800, 600, 200, 150, 0).empty());
        NativeDrawScissor edge = WorldPostProcessRegion.scaleTo(new NativeDrawScissor(790, 590, 10, 10),
                800, 600, 200, 150, 2);
        assertFalse(edge.empty());
        assertEquals(new NativeDrawScissor(195, 145, 5, 5), edge);
        assertNull(WorldPostProcessRegion.scaleTo(null, 800, 600, 200, 150, 0));
        assertNull(WorldPostProcessRegion.scaleTo(region, 0, 600, 200, 150, 0));
        assertNull(WorldPostProcessRegion.scaleTo(region, 800, 600, 200, 150, -1));
    }

    @Test
    void scaleToPolicyMatchesExplicitReducedExtents() {
        NativeDrawScissor region = new NativeDrawScissor(10, 20, 30, 40);
        EffectResolutionPolicy policy = new EffectResolutionPolicy(
                EffectResolutionPolicy.Scale.QUARTER, EffectResolutionPolicy.Reconstruction.LINEAR);
        assertEquals(201, policy.reducedExtent(801));
        assertEquals(151, policy.reducedExtent(601));
        assertEquals(WorldPostProcessRegion.scaleTo(region, 801, 601, 201, 151, 2),
                WorldPostProcessRegion.scaleTo(region, 801, 601, policy, 2));
        assertNull(WorldPostProcessRegion.scaleTo(region, 801, 601, null, 2));
        assertNull(WorldPostProcessRegion.scaleTo(region, 0, 601, policy, 2));
        assertNull(WorldPostProcessRegion.scaleTo(region, 801, 601, policy, -1));
    }

    @Test
    void offscreenBoxIsEmptyAndBehindCameraFallsBackToFullscreen() {
        Matrix4f viewProjection = new Matrix4f().perspective((float) Math.toRadians(90.0), 1.0f, 0.1f, 100.0f);
        Vec3 camera = Vec3.ZERO;
        AABB offscreen = new AABB(100.0, 0.0, -20.0, 101.0, 1.0, -19.0);
        assertTrue(WorldPostProcessRegion.project(viewProjection, camera, offscreen, 800, 600, 1.0).empty());

        AABB behind = new AABB(-1.0, -1.0, 2.0, 1.0, 1.0, 3.0);
        assertNull(WorldPostProcessRegion.project(viewProjection, camera, behind, 800, 600, 1.0));
        AABB crossingCamera = new AABB(-1.0, -1.0, -1.0, 1.0, 1.0, 1.0);
        assertNull(WorldPostProcessRegion.project(viewProjection, camera, crossingCamera, 800, 600, 1.0));
    }

    @Test
    void invalidInputsAndUnionSemanticsFailOpen() {
        Matrix4f identity = new Matrix4f();
        Vec3 camera = Vec3.ZERO;
        AABB bounds = new AABB(-1.0, -1.0, -2.0, 1.0, 1.0, -1.0);
        assertNull(WorldPostProcessRegion.project(null, camera, bounds, 100, 100, 0.0));
        assertNull(WorldPostProcessRegion.project(identity, null, bounds, 100, 100, 0.0));
        assertNull(WorldPostProcessRegion.project(identity, camera, null, 100, 100, 0.0));
        assertNull(WorldPostProcessRegion.project(identity, camera, bounds, 0, 100, 0.0));
        assertNull(WorldPostProcessRegion.project(identity, camera, bounds, 100, 100, -1.0));
        assertNull(WorldPostProcessRegion.project(identity, camera, bounds, 100, 100, Double.NaN));
        assertNull(WorldPostProcessRegion.project(identity, camera,
                new AABB(Double.NaN, 0.0, 0.0, 1.0, 1.0, 1.0), 100, 100, 0.0));

        NativeDrawScissor first = new NativeDrawScissor(2, 3, 4, 5);
        NativeDrawScissor second = new NativeDrawScissor(10, 1, 3, 9);
        assertEquals(new NativeDrawScissor(2, 1, 11, 9), WorldPostProcessRegion.union(first, second));
        assertTrue(WorldPostProcessRegion.union(first, new NativeDrawScissor(0, 0, 0, 0)) == first);
        assertNull(WorldPostProcessRegion.union(first, null));
        assertNull(WorldPostProcessRegion.union(null, first));

        assertEquals(PostProcessRenderResult.NONE,
                PostProcessRenderResult.region(new NativeDrawScissor(0, 0, 0, 0)));
        assertEquals(PostProcessRenderResult.NONE, PostProcessRenderResult.region(null));
        PostProcessRenderResult local = PostProcessRenderResult.region(first);
        assertTrue(local.applied());
        assertEquals(first, local.region());
        assertTrue(PostProcessRenderResult.FULL.applied());
        assertNull(PostProcessRenderResult.FULL.region());
        assertFalse(PostProcessRenderResult.NONE.applied());
    }

    private static NativeDrawScissor reference(Matrix4f viewProjection, Vec3 camera, AABB bounds,
                                               int width, int height, double padding) {
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        Vector4f vector = new Vector4f();
        for (int corner = 0; corner < 8; corner++) {
            vector.set((float) (((corner & 1) == 0 ? bounds.minX : bounds.maxX) - camera.x),
                    (float) (((corner & 2) == 0 ? bounds.minY : bounds.maxY) - camera.y),
                    (float) (((corner & 4) == 0 ? bounds.minZ : bounds.maxZ) - camera.z),
                    1.0f);
            viewProjection.transform(vector);
            double pixelX = ((double) vector.x / vector.w * 0.5 + 0.5) * width;
            double pixelY = (0.5 - (double) vector.y / vector.w * 0.5) * height;
            minX = Math.min(minX, pixelX);
            minY = Math.min(minY, pixelY);
            maxX = Math.max(maxX, pixelX);
            maxY = Math.max(maxY, pixelY);
        }
        int left = (int) Math.max(0.0, Math.min(width, Math.floor(minX - padding)));
        int top = (int) Math.max(0.0, Math.min(height, Math.floor(minY - padding)));
        int right = (int) Math.max(0.0, Math.min(width, Math.ceil(maxX + padding)));
        int bottom = (int) Math.max(0.0, Math.min(height, Math.ceil(maxY + padding)));
        return right > left && bottom > top
                ? new NativeDrawScissor(left, top, right - left, bottom - top)
                : new NativeDrawScissor(0, 0, 0, 0);
    }
}
