/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.uniform.MeshBuilder;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

final class UiBlurResourcesLifecycleTest {
    private static byte[] snapshot(MeshBuilder mesh) {
        ByteBuffer view = mesh.vertexBufferView();
        byte[] data = new byte[view.remaining()];
        view.get(data);
        return data;
    }

    @Test
    void compositeMeshIsReusedAcrossResizesWithoutLeakingThePreviousBuilder() {
        var first = UiBlurResources.ensureCompositeMesh(64, 32);
        assertNotNull(first);
        assertEquals(4, first.getVertexCount());
        assertEquals(6, first.getIndicesCount());
        assertSame(first, UiBlurResources.ensureCompositeMesh(64, 32));
        var before = snapshot(first);

        var resized = UiBlurResources.ensureCompositeMesh(96, 48);
        assertSame(first, resized, "resize must rebuild the cached CPU builder instead of replacing it");
        assertEquals(4, resized.getVertexCount());
        assertEquals(6, resized.getIndicesCount());
        assertFalse(Arrays.equals(before, snapshot(resized)), "resized mesh geometry must change");

        UiBlurResources.releaseCachedMeshes();
        var recreated = UiBlurResources.ensureCompositeMesh(96, 48);
        assertNotNull(recreated);
        assertNotSame(first, recreated, "released builders must not be reused");
        assertNull(UiBlurResources.ensureCompositeMesh(0, 48));
        UiBlurResources.releaseCachedMeshes();
    }

    @Test
    void frameDiscardIsIdempotentAndKeepsReusableCpuGeometry() {
        var mesh = UiBlurResources.ensureCompositeMesh(32, 24);
        assertNotNull(mesh);
        assertDoesNotThrow(() -> UiBlurResources.onFrameDiscarded());
        assertDoesNotThrow(() -> UiBlurResources.onFrameDiscarded());
        assertSame(mesh, UiBlurResources.ensureCompositeMesh(32, 24));
        UiBlurResources.releaseCachedMeshes();
    }
}
