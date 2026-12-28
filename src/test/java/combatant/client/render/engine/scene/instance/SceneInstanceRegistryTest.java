/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.scene.instance;

import combatant.client.render.engine.scene.spatial.SceneSpatialRegistry;
import combatant.client.render.engine.scene.visibility.SceneVisibilityService;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SceneInstanceRegistryTest {
    /** A finite matrix and finite transformed corners can still yield a non-finite sphere. */
    @Test
    void rejectedSpherePreservesInstanceHistoryAndIndexOnRetry() {
        var spatial = new SceneSpatialRegistry(1);
        var registry = new SceneInstanceRegistry(spatial, new SceneVisibilityService(spatial));
        var instance = registry.register(new Object(), new AABB(0, 0, 0, 1e130, 1, 1), new Matrix4f());
        registry.beginFrame(1);
        registry.endFrame(1);
        registry.beginFrame(2);
        var bounds = instance.worldBounds();
        var current = instance.currentWorldTransform();
        var previous = instance.previousWorldTransform();
        var record = spatial.record(instance.spatialHandle());
        var sphere = record.sphere();
        var stats = registry.statsSnapshot();
        var spatialStats = spatial.statsSnapshot();
        var rejected = new Matrix4f().scaling(-1e30f, 1, 1);

        for (int attempt = 0; attempt < 2; attempt++) {
            assertThrows(IllegalArgumentException.class, () -> instance.teleport(rejected));
            assertEquals(current, instance.currentWorldTransform());
            assertEquals(previous, instance.previousWorldTransform());
            assertSame(bounds, instance.worldBounds());
            assertFalse(instance.mirroredTransform());
            assertFalse(instance.motionCut());
            assertSame(bounds, record.bounds());
            assertSame(sphere, record.sphere());
            assertEquals(stats, registry.statsSnapshot());
            assertEquals(spatialStats, spatial.statsSnapshot());
        }
        registry.endFrame(2);
        registry.beginFrame(3);
        assertEquals(current, instance.previousWorldTransform());
        assertFalse(instance.motionCut());
    }

    /** Missing membership is an error, not a successful transform publication. */
    @Test
    void missingSpatialRegistrationRejectsChangedTransform() {
        var spatial = new SceneSpatialRegistry();
        var registry = new SceneInstanceRegistry(spatial, new SceneVisibilityService(spatial));
        var instance = registry.register(new Object(), new AABB(1, 1, 1, 2, 2, 2), new Matrix4f());
        var bounds = instance.worldBounds();
        var matrix = instance.currentWorldTransform();
        var stats = registry.statsSnapshot();
        assertTrue(spatial.unregister(instance.spatialHandle()));
        assertThrows(IllegalStateException.class, () -> instance.setWorldTransform(new Matrix4f().translation(32, 0, 0)));
        assertSame(bounds, instance.worldBounds());
        assertEquals(matrix, instance.currentWorldTransform());
        assertEquals(stats, registry.statsSnapshot());
    }

    /** Successful relocation and unchanged-matrix teleport retain their existing semantics. */
    @Test
    void relocationPublishesBoundsAndPreservesMotionCutSemantics() {
        var spatial = new SceneSpatialRegistry(1);
        var registry = new SceneInstanceRegistry(spatial, new SceneVisibilityService(spatial));
        var instance = registry.register(new Object(), new AABB(1, 1, 1, 2, 2, 2), new Matrix4f());
        registry.beginFrame(1);
        registry.endFrame(1);
        registry.beginFrame(2);
        var transform = new Matrix4f().translation(32, 0, 0);
        assertTrue(instance.setWorldTransform(transform));
        assertEquals(transform, instance.currentWorldTransform());
        assertEquals(new Matrix4f(), instance.previousWorldTransform());
        assertSame(instance.worldBounds(), spatial.record(instance.spatialHandle()).bounds());
        assertEquals(33.0, instance.worldBounds().minX);
        assertEquals(1, registry.statsSnapshot().transformUpdates());
        assertEquals(1, registry.statsSnapshot().spatialUpdates());
        assertFalse(instance.motionCut());
        assertFalse(instance.teleport(transform));
        assertTrue(instance.motionCut());
        assertEquals(transform, instance.previousWorldTransform());
        assertEquals(1, registry.statsSnapshot().transformUpdates());
        assertTrue(instance.teleport(new Matrix4f().translation(64, 0, 0)));
        assertSame(instance.worldBounds(), spatial.record(instance.spatialHandle()).bounds());
        assertEquals(65.0, instance.worldBounds().minX);
        assertEquals(2, registry.statsSnapshot().transformUpdates());
        assertEquals(2, registry.statsSnapshot().spatialUpdates());
        assertEquals(1, registry.statsSnapshot().discontinuities());
    }

    @Test
    void transformCopyAccessorsWriteIntoCallerScratchWithoutAliasing() {
        var spatial = new SceneSpatialRegistry(1);
        var registry = new SceneInstanceRegistry(spatial, new SceneVisibilityService(spatial));
        var initial = new Matrix4f().translation(32, 4, -8);
        var instance = registry.register(new Object(), new AABB(32, 4, -8, 33, 5, -7), initial);
        Matrix4f destination = new Matrix4f().scaling(3);

        assertSame(destination, instance.copyCurrentWorldTransform(destination));
        assertEquals(initial, destination);
        destination.translation(100, 100, 100);
        assertEquals(initial, instance.currentWorldTransform(),
                "mutating caller scratch must not alter instance history");
        assertThrows(NullPointerException.class, () -> instance.copyCurrentWorldTransform(null));

        registry.beginFrame(1);
        registry.endFrame(1);
        assertTrue(instance.setWorldTransform(new Matrix4f().translation(48, 4, -8)));
        registry.beginFrame(2);
        Matrix4f current = new Matrix4f();
        assertSame(current, instance.copyCurrentWorldTransform(current));
        assertEquals(new Matrix4f().translation(48, 4, -8), current);
        Matrix4f previous = new Matrix4f();
        assertSame(previous, instance.copyPreviousWorldTransform(previous));
        assertEquals(initial, previous);
        assertThrows(NullPointerException.class, () -> instance.copyPreviousWorldTransform(null));
    }

    @Test
    void nullTransformSelectsIdentityAndRepeatedUpdatesStayStable() {
        var spatial = new SceneSpatialRegistry(1);
        var registry = new SceneInstanceRegistry(spatial, new SceneVisibilityService(spatial));
        var initial = new Matrix4f().translation(32, 0, 0);
        var instance = registry.register(new Object(), new AABB(1, 1, 1, 2, 2, 2), initial);
        assertEquals(33.0, instance.worldBounds().minX);
        assertEquals(initial, instance.currentWorldTransform());
        assertTrue(instance.mirroredTransform() == false);

        assertTrue(instance.setWorldTransform(null));
        assertEquals(new Matrix4f(), instance.currentWorldTransform());
        assertEquals(1.0, instance.worldBounds().minX);
        assertEquals(1.0, spatial.record(instance.spatialHandle()).bounds().minX);
        assertEquals(1, registry.statsSnapshot().transformUpdates());
        assertFalse(instance.setWorldTransform(null));
        assertFalse(instance.teleport(null));
        assertEquals(1, registry.statsSnapshot().transformUpdates());
        assertThrows(IllegalArgumentException.class,
                () -> instance.setWorldTransform(new Matrix4f().translation(Float.NaN, 0.0f, 0.0f)));
        assertEquals(new Matrix4f(), instance.currentWorldTransform());
        assertEquals(1.0, instance.worldBounds().minX);
    }
}
