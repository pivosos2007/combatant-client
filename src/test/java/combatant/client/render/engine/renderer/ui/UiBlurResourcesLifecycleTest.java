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

    @Test
    void retainedCacheInvalidationBumpsGeneration() {
        long before = UiBlurResources.retainedGeneration();
        UiBlurResources.invalidateRetainedCaches();
        assertEquals(before + 1L, UiBlurResources.retainedGeneration());
    }

    @Test
    void blurPyramidRegionMeshesAreReusedBoundedAndInvalidatedByRevision() {
        UiBlurResources.releaseCachedMeshes();
        var region = new UiBlurRegion(10, 12, 30, 20);
        var first = UiBlurResources.ensureBlurRegionMesh(100, 80, region);
        assertNotNull(first);
        assertSame(first, UiBlurResources.ensureBlurRegionMesh(100, 80, new UiBlurRegion(10, 12, 30, 20)));
        var second = UiBlurResources.ensureBlurRegionMesh(50, 40, region);
        assertNotNull(second);
        assertNotSame(first, second);
        assertSame(first, UiBlurResources.ensureBlurRegionMesh(100, 80, region));
        assertEquals(2, UiBlurResources.blurRegionMeshCacheSize());

        for (int i = 0; i < UiBlurResources.BLUR_REGION_MESH_CACHE_LIMIT; i++) {
            assertNotNull(UiBlurResources.ensureBlurRegionMesh(
                    120 + i, 80, new UiBlurRegion(i + 1, 2, i + 3, 4)));
        }
        assertEquals(UiBlurResources.BLUR_REGION_MESH_CACHE_LIMIT, UiBlurResources.blurRegionMeshCacheSize());
        assertNotSame(first, UiBlurResources.ensureBlurRegionMesh(100, 80, region),
                "least-recently-used region must be evicted after the bounded cache fills");

        UiBlurResources.invalidateSurfaceBlur();
        assertEquals(0, UiBlurResources.blurRegionMeshCacheSize());
        var rebuilt = UiBlurResources.ensureBlurRegionMesh(100, 80, region);
        assertNotNull(rebuilt);
        assertNotSame(first, rebuilt);

        UiBlurResources.releaseCachedMeshes();
        assertEquals(0, UiBlurResources.blurRegionMeshCacheSize());
        assertNull(UiBlurResources.ensureBlurRegionMesh(0, 80, region));
    }

    @Test
    void blurRegionMeshCacheMatchesClampedScaledRegion() {
        UiBlurResources.releaseCachedMeshes();
        UiBlurRegion oversized = new UiBlurRegion(90, 70, 50, 50);
        UiBlurRegion scaled = oversized.scaleTo(100, 80, 100, 80);
        var first = UiBlurResources.ensureBlurRegionMesh(100, 80, oversized);
        assertNotNull(first);
        assertSame(first, UiBlurResources.ensureBlurRegionMesh(100, 80, scaled));
        assertEquals(1, UiBlurResources.blurRegionMeshCacheSize());
        var smallTarget = UiBlurResources.ensureBlurRegionMesh(50, 40, oversized);
        assertNotNull(smallTarget);
        assertNotSame(first, smallTarget);
        assertEquals(2, UiBlurResources.blurRegionMeshCacheSize());
        UiBlurResources.releaseCachedMeshes();
    }
}
