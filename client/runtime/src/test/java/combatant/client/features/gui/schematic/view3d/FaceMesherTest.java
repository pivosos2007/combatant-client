/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.schematic.view3d;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FaceMesherTest {

    private static final int[] COLORS = {0, 0xFF808080, 0xFF40A040};

    private static VoxelVolume solid(int sx, int sy, int sz) {
        int[] cells = new int[sx * sy * sz];
        Arrays.fill(cells, 1);
        return VoxelVolume.of(sx, sy, sz, cells);
    }

    private static int countDirection(FaceList faces, int direction) {
        int n = 0;
        for (int f = 0; f < faces.count(); f++) if (faces.direction(f) == direction) n++;
        return n;
    }

    @Test
    void singleVoxelHasSixFaces() {
        FaceList faces = FaceMesher.build(solid(1, 1, 1), COLORS, ViewMode.ALL, 0, 0f, 1000);
        assertEquals(6, faces.count());
        for (int d = 0; d < 6; d++) assertEquals(1, countDirection(faces, d));
    }

    @Test
    void cubeOfOneClassKeepsOnlyItsShell() {
        // Selected layer outside the box: every voxel shares the OTHER class, so only the 24 outer faces remain.
        FaceList faces = FaceMesher.build(solid(2, 2, 2), COLORS, ViewMode.ALL, -1, 0f, 1000);
        assertEquals(24, faces.count());
    }

    @Test
    void classBoundaryExposesFacesBetweenLayers() {
        FaceList faces = FaceMesher.build(solid(2, 2, 2), COLORS, ViewMode.ALL, 0, 0f, 1000);
        assertEquals(32, faces.count());
        assertEquals(8, countDirection(faces, FaceList.UP));
        assertEquals(8, countDirection(faces, FaceList.DOWN));
    }

    @Test
    void layerOnlyDrawsTheSelectedSlab() {
        FaceList faces = FaceMesher.build(solid(2, 3, 2), COLORS, ViewMode.LAYER_ONLY, 1, 0f, 1000);
        assertEquals(16, faces.count());
        for (int f = 0; f < faces.count(); f++) {
            assertEquals(ViewMode.SELECTED, faces.faceClass(f));
            assertEquals(1f, faces.min(f, 1));
            assertEquals(2f, faces.max(f, 1));
        }
    }

    @Test
    void explodedLayersAreSeparatedByTheGap() {
        FaceList faces = FaceMesher.build(solid(1, 3, 1), COLORS, ViewMode.EXPLODED, 2, 0.5f, 1000);
        assertEquals(18, faces.count());
        float topOfTop = 0f;
        for (int f = 0; f < faces.count(); f++) topOfTop = Math.max(topOfTop, faces.max(f, 1));
        assertEquals(2f * 1.5f + 1f, topOfTop, 1.0e-6f);
    }

    @Test
    void airGapsAndCavitiesAreCulledCorrectly() {
        // 3x1x1 row with the middle cell empty: two separate voxels, 12 faces.
        FaceList faces = FaceMesher.build(VoxelVolume.of(3, 1, 1, new int[]{1, 0, 2}), COLORS, ViewMode.ALL, 0, 0f, 1000);
        assertEquals(12, faces.count());
        assertEquals(0, faces.voxel(0));
    }

    @Test
    void levelOfDetailCoarsensLayersAwayFromTheSelection() {
        FaceList full = FaceMesher.build(solid(16, 16, 16), COLORS, ViewMode.ALL, -1, 0f, 5000);
        assertEquals(1536, full.count());
        assertEquals(1, full.lodStep());
        // The full-resolution band and coarse region share an internal seam, not two extra surfaces.
        FaceList coarse = FaceMesher.build(solid(16, 16, 16), COLORS, ViewMode.ALL, -1, 0f, 1000);
        assertEquals(2, coarse.lodStep());
        assertEquals(672, coarse.count()); // 384 fine + 288 coarse exterior faces
        assertFalse(coarse.truncated());
        assertEquals(1536f, surfaceArea(coarse), 0.001f);
        assertEquals(64, countDirection(coarse, FaceList.UP));
        assertEquals(256, countDirection(coarse, FaceList.DOWN));
        for (int i = 0; i < coarse.count(); i++) {
            if (coarse.max(i, 1) <= 2f) {
                assertEquals(1f, coarse.textureSpan(i, 0));
                assertEquals(1f, coarse.textureSpan(i, 1));
            }
        }
    }

    @Test
    void greedyFacesKeepBlockTextureSpansAndRespectGpuLodTiles() {
        FaceList faces = FaceMesher.build(solid(260, 1, 40), null, COLORS, ViewMode.ALL, 0, 0f,
                10_000, index -> 0);
        assertEquals(1, faces.lodStep());
        assertFalse(faces.truncated());
        assertTrue(faces.count() < 100, "coplanar faces still benefit from greedy merging");
        assertEquals(2f * (260 * 40 + 260 + 40), surfaceArea(faces), 0.001f);
        boolean merged = false;
        for (int i = 0; i < faces.count(); i++) {
            float u = faces.textureSpan(i, 0), v = faces.textureSpan(i, 1);
            assertTrue(u > 0f && u <= 128f);
            assertTrue(v > 0f && v <= 128f);
            merged |= u > 16f || v > 16f;
            for (int axis = 0; axis < 3; axis++) {
                float min = faces.min(i, axis), max = faces.max(i, axis);
                if (max > min) {
                    assertEquals((int) Math.floor(min / 128f), (int) Math.floor((max - 1f) / 128f),
                            "a merged face must not cross a GPU LOD tile");
                }
            }
        }
        assertTrue(merged, "large coplanar faces should carry repeated block texture spans");
    }

    private static float surfaceArea(FaceList faces) {
        float area = 0f;
        for (int i = 0; i < faces.count(); i++) {
            area += faces.textureSpan(i, 0) * faces.textureSpan(i, 1);
        }
        return area;
    }

    @Test
    void hopelessBudgetTruncatesAtTheCap() {
        FaceList faces = FaceMesher.build(solid(16, 16, 16), COLORS, ViewMode.ALL, 8, 0f, 10);
        assertTrue(faces.truncated());
        assertEquals(10, faces.count());
    }
}
