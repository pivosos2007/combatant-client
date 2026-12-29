/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.instance;

import combatant.client.render.engine.scene.spatial.SceneSpatialRegistry;
import combatant.client.render.engine.scene.visibility.SceneViewType;
import combatant.client.render.engine.scene.visibility.SceneVisibilityService;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SceneInstanceViewStateCacheTest {
    @Test
    void repeatedViewStateReturnsSameImmutableSnapshotUntilStateChanges() {
        SceneSpatialRegistry spatial = new SceneSpatialRegistry();
        SceneInstanceRegistry registry = new SceneInstanceRegistry(spatial, new SceneVisibilityService(spatial));
        SceneAssetInstance<?> instance = registry.register(new Object(),
                new AABB(100, 64, 100, 102, 65, 102), new Matrix4f());

        SceneInstanceViewState initial = instance.viewState(SceneViewType.DEBUG);
        assertSame(initial, instance.viewState(SceneViewType.DEBUG));
        assertEquals(Long.MIN_VALUE, initial.frameId());
        assertFalse(initial.visible());
        assertEquals(-1, initial.lodLevel());

        instance.markVisible(SceneViewType.DEBUG, 7L, 2, 100.0f, 50.0f);
        SceneInstanceViewState marked = instance.viewState(SceneViewType.DEBUG);
        assertSame(marked, instance.viewState(SceneViewType.DEBUG));
        assertNotSame(initial, marked);
        assertEquals(7L, marked.frameId());
        assertTrue(marked.visible());
        assertEquals(2, marked.lodLevel());
        assertEquals(100.0f, marked.projectedDiameterPixels(), 0f);
        assertEquals(50.0f, marked.effectiveDiameterPixels(), 0f);
        assertFalse(initial.visible());

        instance.beginFrame(8L);
        SceneInstanceViewState nextFrame = instance.viewState(SceneViewType.DEBUG);
        assertSame(nextFrame, instance.viewState(SceneViewType.DEBUG));
        assertNotSame(marked, nextFrame);
        assertEquals(8L, nextFrame.frameId());
        assertFalse(nextFrame.visible());
        assertEquals(2, nextFrame.lodLevel());
        assertEquals(100.0f, nextFrame.projectedDiameterPixels(), 0f);
        assertEquals(50.0f, nextFrame.effectiveDiameterPixels(), 0f);
        assertTrue(marked.visible());
        instance.beginFrame(8L);
        assertSame(nextFrame, instance.viewState(SceneViewType.DEBUG));
    }
}
