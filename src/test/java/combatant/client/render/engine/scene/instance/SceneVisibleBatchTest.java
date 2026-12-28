/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.scene.instance;

import combatant.client.render.engine.scene.SceneDrawClass;
import combatant.client.render.engine.scene.spatial.SceneSpatialRegistry;
import combatant.client.render.engine.scene.visibility.SceneViewContext;
import combatant.client.render.engine.scene.visibility.SceneViewType;
import combatant.client.render.engine.scene.visibility.SceneVisibilityMode;
import combatant.client.render.engine.scene.visibility.SceneVisibilityService;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SceneVisibleBatchTest {
    private static final Vec3 CAMERA = new Vec3(100.0, 64.0, 100.0);

    @Test
    void compactVisiblePopulatesReusableBatchAndMatchesDirectTraversal() {
        SceneSpatialRegistry spatial = new SceneSpatialRegistry();
        SceneInstanceRegistry registry = new SceneInstanceRegistry(spatial, new SceneVisibilityService(spatial));
        SceneAssetInstance<?> near = registry.register(new Object(), new AABB(100, 64, 100, 102, 65, 102), new Matrix4f());
        registry.register(new Object(), new AABB(330, 64, 100, 332, 65, 102), new Matrix4f());
        SceneVisibleBatch batch = new SceneVisibleBatch(1, 8);
        SceneViewContext view = view(1L);

        assertTrue(registry.compactVisible(view, SceneVisibilityMode.SECTION_AND_FRUSTUM, batch));
        assertEquals(1, batch.size());
        assertSame(near, batch.get(0));
        assertFalse(batch.overflowed());
        assertEquals(1L, batch.frameId());
        assertEquals(SceneViewType.DEBUG, batch.viewType());
        assertEquals(SceneVisibilityMode.SECTION_AND_FRUSTUM, batch.mode());
        assertEquals(spatial.worldEpoch(), batch.worldEpoch());
        assertEquals(1, registry.statsSnapshot().visibleVisits());
        assertEquals(1, registry.statsSnapshot().lodChanges());

        int capacity = batch.capacity();
        assertTrue(capacity >= 1);
        registry.beginFrame(2L);
        assertTrue(registry.compactVisible(view(2L), SceneVisibilityMode.FRUSTUM_ONLY, batch));
        assertEquals(1, batch.size());
        assertSame(near, batch.get(0));
        assertEquals(2L, batch.frameId());
        assertEquals(SceneVisibilityMode.FRUSTUM_ONLY, batch.mode());
        assertTrue(batch.capacity() >= capacity);
        assertEquals(1, registry.statsSnapshot().visibleVisits(), "counters reset on a new frame");
    }

    @Test
    void overflowFailsBeforeTraversalAndKeepsDirectFallbackAvailable() {
        SceneSpatialRegistry spatial = new SceneSpatialRegistry();
        SceneInstanceRegistry registry = new SceneInstanceRegistry(spatial, new SceneVisibilityService(spatial));
        SceneAssetInstance<?> first = registry.register(new Object(), new AABB(100, 64, 100, 102, 65, 102), new Matrix4f());
        SceneAssetInstance<?> second = registry.register(new Object(), new AABB(100, 64, 100, 101, 66, 101), new Matrix4f());
        SceneVisibleBatch tiny = new SceneVisibleBatch(1, 1);
        SceneViewContext view = view(5L);

        assertFalse(registry.compactVisible(view, SceneVisibilityMode.SECTION_AND_FRUSTUM, tiny));
        assertTrue(tiny.overflowed());
        assertEquals(0, tiny.size());
        assertEquals(0, registry.statsSnapshot().visibleVisits());
        assertFalse(first.viewState(SceneViewType.DEBUG).visible());
        assertFalse(second.viewState(SceneViewType.DEBUG).visible());

        Set<SceneAssetInstance<?>> visited = new HashSet<>();
        assertTrue(registry.visitVisible(view, SceneVisibilityMode.SECTION_AND_FRUSTUM, (instance, state) -> {
            visited.add(instance);
            return true;
        }));
        assertEquals(Set.of(first, second), visited);
        assertEquals(2, registry.statsSnapshot().visibleVisits());
    }

    @Test
    void batchClearsStaleReferencesAndRejectsInvalidUse() {
        SceneSpatialRegistry spatial = new SceneSpatialRegistry();
        SceneInstanceRegistry registry = new SceneInstanceRegistry(spatial, new SceneVisibilityService(spatial));
        SceneAssetInstance<?> instance = registry.register(new Object(), new AABB(100, 64, 100, 102, 65, 102), new Matrix4f());
        SceneVisibleBatch batch = new SceneVisibleBatch(2, 4);

        assertTrue(registry.compactVisible(view(1L), null, batch));
        assertSame(instance, batch.get(0));
        assertSame(instance, batch.get(0));
        assertThrows(IndexOutOfBoundsException.class, () -> batch.get(1));
        assertThrows(IndexOutOfBoundsException.class, () -> batch.get(-1));

        batch.clear();
        assertEquals(0, batch.size());
        assertTrue(batch.isEmpty());
        assertFalse(batch.overflowed());
        assertEquals(Long.MIN_VALUE, batch.frameId());
        assertNull(batch.viewType());
        assertNull(batch.mode());
        assertTrue(batch.capacity() <= batch.maxCapacity());

        // null view and null batch are no-op failures; null mode selects the default mode.
        assertFalse(registry.compactVisible(null, SceneVisibilityMode.NONE, batch));
        assertFalse(registry.compactVisible(view(2L), SceneVisibilityMode.NONE, null));
        assertTrue(registry.compactVisible(view(3L), null, batch));
        assertEquals(SceneVisibilityMode.SECTION_AND_FRUSTUM, batch.mode());
    }

    @Test
    void horizonUpdateInvalidatesBatchMetadataOnNextCompaction() {
        SceneSpatialRegistry spatial = new SceneSpatialRegistry();
        SceneInstanceRegistry registry = new SceneInstanceRegistry(spatial, new SceneVisibilityService(spatial));
        registry.register(new Object(), new AABB(100, 64, 100, 102, 65, 102), new Matrix4f());
        SceneVisibleBatch batch = new SceneVisibleBatch(2, 4);

        assertTrue(registry.compactVisible(view(1L), SceneVisibilityMode.NONE, batch));
        long firstEpoch = batch.worldEpoch();
        spatial.clear();
        registry.clear();
        registry.register(new Object(), new AABB(100, 64, 100, 102, 65, 102), new Matrix4f());
        assertTrue(registry.compactVisible(view(2L), SceneVisibilityMode.NONE, batch));
        assertTrue(batch.worldEpoch() > firstEpoch);
        assertEquals(2L, batch.frameId());
    }

    private static SceneViewContext view(long frameId) {
        Matrix4f identity = new Matrix4f();
        return SceneViewContext.secondary(frameId, SceneViewType.DEBUG, CAMERA,
                identity, identity, 1920, 1080, false);
    }
}
