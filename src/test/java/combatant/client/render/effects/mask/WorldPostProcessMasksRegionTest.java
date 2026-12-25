/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.mask;

import combatant.client.render.engine.postprocess.WorldPostProcessRegion;
import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class WorldPostProcessMasksRegionTest {
    private static Matrix4f projection() {
        return new Matrix4f().perspective((float) Math.toRadians(90.0), 800f / 600f, 0.1f, 100.0f);
    }

    @Test
    void unionsProjectedMasksAndKeepsPadding() {
        Matrix4f viewProjection = projection();
        Vec3 camera = Vec3.ZERO;
        AABB left = new AABB(-2.0, -2.0, -10.0, -1.0, -1.0, -9.0);
        AABB right = new AABB(1.0, 1.0, -10.0, 2.0, 2.0, -9.0);

        NativeDrawScissor first = WorldPostProcessRegion.project(viewProjection, camera, left, 800, 600, 2.0);
        NativeDrawScissor second = WorldPostProcessRegion.project(viewProjection, camera, right, 800, 600, 2.0);
        assertNotNull(first);
        assertNotNull(second);
        NativeDrawScissor expected = WorldPostProcessRegion.union(first, second);
        assertNotNull(expected);

        NativeDrawScissor actual = WorldPostProcessMasks.regionForBounds(
                viewProjection, camera, List.of(left, right), 800, 600, 2.0);
        assertEquals(expected, actual);
        assertFalse(actual.empty());
        assertFalse(WorldPostProcessRegion.coversTarget(actual, 800, 600));
    }

    @Test
    void fallsBackToFullscreenForMissingUncertainOrCoveringBounds() {
        Matrix4f viewProjection = projection();
        Vec3 camera = Vec3.ZERO;
        AABB offscreen = new AABB(100.0, 0.0, -20.0, 101.0, 1.0, -19.0);
        AABB behind = new AABB(-1.0, -1.0, 2.0, 1.0, 1.0, 3.0);
        AABB nonFinite = new AABB(Double.NaN, 0.0, -2.0, 1.0, 1.0, -1.0);
        AABB covering = new AABB(-50.0, -50.0, -10.0, 50.0, 50.0, -9.0);
        AABB small = new AABB(-1.0, -1.0, -10.0, 1.0, 1.0, -9.0);

        assertNull(WorldPostProcessMasks.regionForBounds(viewProjection, camera, List.of(offscreen), 800, 600, 2.0));
        assertNull(WorldPostProcessMasks.regionForBounds(viewProjection, camera, List.of(behind), 800, 600, 2.0));
        assertNull(WorldPostProcessMasks.regionForBounds(viewProjection, camera, List.of(nonFinite), 800, 600, 2.0));
        assertNull(WorldPostProcessMasks.regionForBounds(viewProjection, camera, List.of(covering), 800, 600, 2.0));
        assertNull(WorldPostProcessMasks.regionForBounds(viewProjection, camera, List.of(small, behind), 800, 600, 2.0));

        assertNull(WorldPostProcessMasks.regionForBounds(null, camera, List.of(small), 800, 600, 2.0));
        assertNull(WorldPostProcessMasks.regionForBounds(viewProjection, null, List.of(small), 800, 600, 2.0));
        assertNull(WorldPostProcessMasks.regionForBounds(viewProjection, camera, null, 800, 600, 2.0));
        assertNull(WorldPostProcessMasks.regionForBounds(viewProjection, camera, List.of(), 800, 600, 2.0));
        assertNull(WorldPostProcessMasks.regionForBounds(viewProjection, camera, List.of(small), 0, 600, 2.0));
        assertNull(WorldPostProcessMasks.regionForBounds(viewProjection, camera, List.of(small), 800, 600, Double.NaN));
    }
}
