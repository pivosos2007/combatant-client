/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.visibility;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class HiZDepthPyramidTest {
    @Test
    void reversedZReducesToFarthestOccluderAndHolesFailOpen() {
        float[] depth = new float[8 * 4];
        java.util.Arrays.fill(depth, 0.9f);
        depth[0] = 0.0f; // clear pixel pulls its level-0 and all parent tiles to far depth
        HiZDepthPyramid pyramid = HiZDepthPyramid.build(8, 4, depth, HiZDepthPyramid.Convention.REVERSED_Z);

        assertEquals(0.0f, pyramid.depth(0, 0, 0), 0.0f);
        assertEquals(0.9f, pyramid.depth(0, 1, 0), 0.0f);
        assertEquals(0.0f, pyramid.depth(1, 0, 0), 0.0f);
        assertEquals(0.0f, pyramid.depth(2, 0, 0), 0.0f);
        assertEquals(0.0f, pyramid.farDepth(0, 0, 0, 1, 1), 0.0f);
        assertEquals(0.9f, pyramid.farDepth(0, 1, 0, 3, 1), 0.0f);
    }

    @Test
    void forwardZReducesToMaximumAndClearIsOne() {
        float[] depth = new float[8 * 4];
        java.util.Arrays.fill(depth, 0.2f);
        depth[2 * 8 + 7] = 1.0f;
        HiZDepthPyramid pyramid = HiZDepthPyramid.build(8, 4, depth, HiZDepthPyramid.Convention.FORWARD_Z);

        assertEquals(0.2f, pyramid.depth(0, 0, 0), 0.0f);
        assertEquals(1.0f, pyramid.depth(0, 3, 1), 0.0f);
        assertEquals(1.0f, pyramid.depth(2, 0, 0), 0.0f);
        assertEquals(0.2f, pyramid.farDepth(0, 0, 0, 2, 1), 0.0f);
        assertEquals(1.0f, pyramid.farDepth(0, 3, 1, 3, 1), 0.0f);
    }

    @Test
    void oddTailPixelsContributeAtBaseAndEveryCoarserLevel() {
        float[] depth = new float[9 * 5];
        java.util.Arrays.fill(depth, 0.8f);
        int tail = (5 - 1) * 9 + (9 - 1);
        depth[tail] = 0.1f;
        HiZDepthPyramid pyramid = HiZDepthPyramid.build(9, 5, depth, HiZDepthPyramid.Convention.REVERSED_Z);

        assertEquals(5, pyramid.layout().baseWidth());
        assertEquals(3, pyramid.layout().baseHeight());
        assertEquals(3, pyramid.layout().levels());
        assertEquals(0.1f, pyramid.depth(0, 4, 2), 0.0f);
        assertEquals(0.1f, pyramid.depth(1, 1, 0), 0.0f);
        assertEquals(0.1f, pyramid.depth(2, 0, 0), 0.0f);
        assertEquals(0.8f, pyramid.depth(0, 1, 1), 0.0f);
    }

    @Test
    void nonFiniteAndOutOfRangeSamplesBecomeFarDepth() {
        float[] depth = {Float.NaN, Float.POSITIVE_INFINITY, -0.5f, 1.5f};
        HiZDepthPyramid reversed = HiZDepthPyramid.build(2, 2, depth, HiZDepthPyramid.Convention.REVERSED_Z);
        assertEquals(0.0f, reversed.depth(0, 0, 0), 0.0f);
        HiZDepthPyramid forward = HiZDepthPyramid.build(2, 2, depth, HiZDepthPyramid.Convention.FORWARD_Z);
        assertEquals(1.0f, forward.depth(0, 0, 0), 0.0f);
    }

    @Test
    void invalidArgumentsAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> HiZDepthPyramid.build(2, 2, new float[3], HiZDepthPyramid.Convention.REVERSED_Z));
        assertThrows(IllegalArgumentException.class,
                () -> HiZDepthPyramid.build(2, 2, new float[4], null));
        assertThrows(IllegalArgumentException.class,
                () -> HiZDepthPyramid.build(0, 2, new float[0], HiZDepthPyramid.Convention.REVERSED_Z));
        HiZDepthPyramid pyramid = HiZDepthPyramid.build(2, 2, new float[4],
                HiZDepthPyramid.Convention.REVERSED_Z);
        assertThrows(IndexOutOfBoundsException.class, () -> pyramid.depth(0, 1, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> pyramid.depth(0, 0, -1));
    }
}
