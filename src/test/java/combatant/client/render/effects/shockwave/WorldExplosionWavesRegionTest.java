/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.shockwave;

import combatant.client.render.engine.postprocess.WorldPostProcessRegion;
import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class WorldExplosionWavesRegionTest {
    private static Matrix4f projection() {
        return new Matrix4f().perspective((float) Math.toRadians(90.0), 800f / 600f, 0.1f, 100.0f);
    }

    private static WorldExplosionWaves.Shell shell(Vec3 center, float radius, float thickness) {
        return new WorldExplosionWaves.Shell(center, radius, thickness, 1f, 1f, 0f);
    }

    @Test
    void projectsAndUnionsShellBoundsWithoutTempBoxes() {
        Matrix4f viewProjection = projection();
        Vec3 camera = Vec3.ZERO;
        WorldExplosionWaves.Shell left = shell(new Vec3(-2.0, 0.0, -10.0), 1.0f, 0.5f);
        WorldExplosionWaves.Shell right = shell(new Vec3(2.0, 1.0, -12.0), 0.8f, 0.4f);
        NativeDrawScissor first = WorldPostProcessRegion.project(viewProjection, camera,
                left.center().x - 1.5, left.center().y - 1.5, left.center().z - 1.5,
                left.center().x + 1.5, left.center().y + 1.5, left.center().z + 1.5,
                800, 600, 2.0);
        NativeDrawScissor second = WorldPostProcessRegion.project(viewProjection, camera,
                right.center().x - 1.2, right.center().y - 1.2, right.center().z - 1.2,
                right.center().x + 1.2, right.center().y + 1.2, right.center().z + 1.2,
                800, 600, 2.0);
        assertNotNull(first);
        assertNotNull(second);

        NativeDrawScissor union = WorldExplosionWaves.regionForShells(
                viewProjection, camera, List.of(left, right), 800, 600);
        assertEquals(WorldPostProcessRegion.union(first, second), union);
        assertFalse(union.empty());
        assertFalse(WorldPostProcessRegion.coversTarget(union, 800, 600));
    }

    @Test
    void failsOpenForBehindInvalidOffscreenAndCoveringShells() {
        Matrix4f viewProjection = projection();
        Vec3 camera = Vec3.ZERO;
        assertNull(WorldExplosionWaves.regionForShells(null, camera,
                List.of(shell(new Vec3(0, 0, -10), 1f, 0.5f)), 800, 600));
        assertNull(WorldExplosionWaves.regionForShells(viewProjection, null,
                List.of(shell(new Vec3(0, 0, -10), 1f, 0.5f)), 800, 600));
        assertNull(WorldExplosionWaves.regionForShells(viewProjection, camera, null, 800, 600));
        assertNull(WorldExplosionWaves.regionForShells(viewProjection, camera, List.of(), 800, 600));
        assertNull(WorldExplosionWaves.regionForShells(viewProjection, camera,
                List.of(shell(new Vec3(0, 0, 5), 1f, 0.5f)), 800, 600));
        assertNull(WorldExplosionWaves.regionForShells(viewProjection, camera,
                List.of(shell(new Vec3(Double.NaN, 0, -10), 1f, 0.5f)), 800, 600));
        assertNull(WorldExplosionWaves.regionForShells(viewProjection, camera,
                List.of(shell(new Vec3(0, 0, -10), 100f, 100f)), 800, 600));
        assertNull(WorldExplosionWaves.regionForShells(viewProjection, camera,
                List.of(shell(new Vec3(0, 0, -10), -1f, 0.5f)), 800, 600));

        NativeDrawScissor offscreen = WorldExplosionWaves.regionForShells(viewProjection, camera,
                List.of(shell(new Vec3(1000, 0, -10), 1f, 0.5f)), 800, 600);
        assertNotNull(offscreen);
        assertTrue(offscreen.empty());
    }
}
