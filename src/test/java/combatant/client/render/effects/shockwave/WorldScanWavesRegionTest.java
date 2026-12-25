/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.shockwave;

import combatant.client.render.engine.postprocess.WorldPostProcessRegion;
import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class WorldScanWavesRegionTest {
    private static Matrix4f projection() {
        return new Matrix4f().perspective((float) Math.toRadians(90.0), 800f / 600f, 0.1f, 100.0f);
    }

    private static WorldScanWaves.Wave wave(Vec3 center, float radius, float distortion, float spikes,
                                            float desaturate) {
        return new WorldScanWaves.Wave(center, radius, 0.35f, 0.5f, 1f, 0xFFFFFFFF, 0xFF112233,
                distortion, spikes, desaturate, true);
    }

    private static AABB sphereBounds(Vec3 center, double radius) {
        double extent = radius + 0.35;
        return new AABB(center.x - extent, center.y - extent, center.z - extent,
                center.x + extent, center.y + extent, center.z + extent);
    }

    @Test
    void projectsLocalWorldWaveSphereConservatively() {
        Matrix4f viewProjection = projection();
        Vec3 camera = Vec3.ZERO;
        Vec3 center = new Vec3(0.0, 0.0, -10.0);
        WorldScanWaves.Wave first = wave(center, 1.0f, 0f, 0f, 0f);

        NativeDrawScissor expected = WorldPostProcessRegion.project(
                viewProjection, camera, sphereBounds(center, 1.0), 800, 600, 2.0);
        NativeDrawScissor actual = WorldScanWaves.regionForWaves(
                viewProjection, camera, List.of(first), 800, 600, 2.0);
        assertNotNull(expected);
        assertEquals(expected, actual);
        assertFalse(actual.empty());
        assertFalse(WorldPostProcessRegion.coversTarget(actual, 800, 600));

        // Negative screen-space terms take the shader's inactive branch and keep the local region.
        NativeDrawScissor negative = WorldScanWaves.regionForWaves(viewProjection, camera,
                List.of(wave(center, 1.0f, -1f, -1f, -1f)), 800, 600, 2.0);
        assertEquals(expected, negative);
    }

    @Test
    void unionsMultipleLocalWavesAndFallsBackForScreenSpaceEffects() {
        Matrix4f viewProjection = projection();
        Vec3 camera = Vec3.ZERO;
        Vec3 leftCenter = new Vec3(-2.0, 0.0, -10.0);
        Vec3 rightCenter = new Vec3(2.0, 1.0, -12.0);
        WorldScanWaves.Wave left = wave(leftCenter, 0.8f, 0f, 0f, 0f);
        WorldScanWaves.Wave right = wave(rightCenter, 1.2f, 0f, 0f, 0f);

        NativeDrawScissor first = WorldPostProcessRegion.project(
                viewProjection, camera, sphereBounds(leftCenter, 0.8), 800, 600, 2.0);
        NativeDrawScissor second = WorldPostProcessRegion.project(
                viewProjection, camera, sphereBounds(rightCenter, 1.2), 800, 600, 2.0);
        assertNotNull(WorldPostProcessRegion.union(first, second));
        assertEquals(WorldPostProcessRegion.union(first, second),
                WorldScanWaves.regionForWaves(viewProjection, camera, List.of(left, right), 800, 600, 2.0));

        Vec3 center = new Vec3(0.0, 0.0, -10.0);
        assertNull(WorldScanWaves.regionForWaves(viewProjection, camera,
                List.of(wave(center, 1.0f, 0.2f, 0f, 0f)), 800, 600, 2.0));
        assertNull(WorldScanWaves.regionForWaves(viewProjection, camera,
                List.of(wave(center, 1.0f, 0f, 0.2f, 0f)), 800, 600, 2.0));
        assertNull(WorldScanWaves.regionForWaves(viewProjection, camera,
                List.of(wave(center, 1.0f, 0f, 0f, 0.2f)), 800, 600, 2.0));
        assertNull(WorldScanWaves.regionForWaves(viewProjection, camera,
                List.of(wave(center, 1.0f, Float.NaN, 0f, 0f)), 800, 600, 2.0));
        assertNull(WorldScanWaves.regionForWaves(viewProjection, camera,
                List.of(wave(center, 1.0f, 0f, Float.NaN, 0f)), 800, 600, 2.0));
        assertNull(WorldScanWaves.regionForWaves(viewProjection, camera,
                List.of(wave(center, 1.0f, 0f, 0f, Float.NaN)), 800, 600, 2.0));
    }

    @Test
    void rejectsUncertainOffscreenBehindAndCoveringBounds() {
        Matrix4f viewProjection = projection();
        Vec3 camera = Vec3.ZERO;
        Vec3 visible = new Vec3(0.0, 0.0, -10.0);

        assertNull(WorldScanWaves.regionForWaves(null, camera, List.of(wave(visible, 1f, 0f, 0f, 0f)),
                800, 600, 2.0));
        assertNull(WorldScanWaves.regionForWaves(viewProjection, null, List.of(wave(visible, 1f, 0f, 0f, 0f)),
                800, 600, 2.0));
        assertNull(WorldScanWaves.regionForWaves(viewProjection, camera, null, 800, 600, 2.0));
        assertNull(WorldScanWaves.regionForWaves(viewProjection, camera, List.of(), 800, 600, 2.0));
        assertNull(WorldScanWaves.regionForWaves(viewProjection, camera, List.of(wave(visible, 1f, 0f, 0f, 0f)),
                0, 600, 2.0));
        assertNull(WorldScanWaves.regionForWaves(viewProjection, camera, List.of(wave(visible, 1f, 0f, 0f, 0f)),
                800, 0, 2.0));
        assertNull(WorldScanWaves.regionForWaves(viewProjection, camera, List.of(wave(visible, 1f, 0f, 0f, 0f)),
                800, 600, -1.0));
        assertNull(WorldScanWaves.regionForWaves(viewProjection, camera, List.of(wave(visible, 1f, 0f, 0f, 0f)),
                800, 600, Double.NaN));

        assertNull(WorldScanWaves.regionForWaves(viewProjection, camera,
                List.of(wave(visible, -1f, 0f, 0f, 0f)), 800, 600, 2.0));
        assertNull(WorldScanWaves.regionForWaves(viewProjection, camera,
                List.of(wave(new Vec3(Double.NaN, 0.0, -10.0), 1f, 0f, 0f, 0f)), 800, 600, 2.0));
        assertNull(WorldScanWaves.regionForWaves(viewProjection, camera,
                List.of(wave(new Vec3(1000.0, 0.0, -10.0), 1f, 0f, 0f, 0f)), 800, 600, 2.0));
        assertNull(WorldScanWaves.regionForWaves(viewProjection, camera,
                List.of(wave(new Vec3(0.0, 0.0, 10.0), 1f, 0f, 0f, 0f)), 800, 600, 2.0));
        assertNull(WorldScanWaves.regionForWaves(viewProjection, camera,
                List.of(wave(new Vec3(0.0, 0.0, -10.0), 1f, 0f, 0f, 0f),
                        wave(new Vec3(0.0, 0.0, 10.0), 1f, 0f, 0f, 0f)), 800, 600, 2.0));
        assertNull(WorldScanWaves.regionForWaves(viewProjection, camera,
                List.of(wave(new Vec3(0.0, 0.0, -50.0), 30f, 0f, 0f, 0f)), 800, 600, 2.0));
        assertNull(WorldScanWaves.regionForWaves(viewProjection, camera,
                List.of(wave(new Vec3(0.0, 0.0, -60.0), 100f, 0f, 0f, 0f)), 800, 600, 2.0));
    }
}
