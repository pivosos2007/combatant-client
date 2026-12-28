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

final class HiZLayoutTest {
    @Test
    void dimensionsUseHalfResolutionBaseAndFloorHalvedMipChain() {
        HiZLayout layout = new HiZLayout(16, 8);
        assertEquals(8, layout.baseWidth());
        assertEquals(4, layout.baseHeight());
        assertEquals(4, layout.levels());
        assertEquals(8, layout.width(0));
        assertEquals(4, layout.height(0));
        assertEquals(4, layout.width(1));
        assertEquals(2, layout.height(1));
        assertEquals(2, layout.width(2));
        assertEquals(1, layout.height(2));
        assertEquals(1, layout.width(3));
        assertEquals(1, layout.height(3));
    }

    @Test
    void oddSourceDimensionsPreserveTailPixelsThroughEveryFold() {
        HiZLayout layout = new HiZLayout(15, 9);
        assertEquals(8, layout.baseWidth());
        assertEquals(5, layout.baseHeight());
        assertEquals(4, layout.levels());
        assertEquals(8, layout.width(0));
        assertEquals(5, layout.height(0));
        assertEquals(4, layout.width(1));
        assertEquals(2, layout.height(1));
        assertEquals(2, layout.width(2));
        assertEquals(1, layout.height(2));
        assertEquals(1, layout.width(3));
        assertEquals(1, layout.height(3));

        for (int y = 0; y < layout.sourceHeight(); y++) {
            assertEquals(Math.min((y >>> 1), 4), layout.baseTileY(y));
            assertEquals(Math.min((y >>> 1) >>> 1, 1), layout.tileY(1, y));
            assertEquals(Math.min((y >>> 1) >>> 2, 0), layout.tileY(2, y));
            assertEquals(0, layout.tileY(3, y));
        }
        for (int x = 0; x < layout.sourceWidth(); x++) {
            assertEquals(Math.min((x >>> 1), 7), layout.baseTileX(x));
            assertEquals(Math.min((x >>> 1) >>> 1, 3), layout.tileX(1, x));
            assertEquals(Math.min((x >>> 1) >>> 2, 1), layout.tileX(2, x));
            assertEquals(0, layout.tileX(3, x));
        }
        assertEquals(7, layout.tileX(0, 14));
        assertEquals(7, layout.tileX(0, 15), "out of range coordinates clamp into the last tile");
        assertEquals(0, layout.tileX(0, -3));
        assertEquals(4, layout.tileY(0, 8));
        assertEquals(4, layout.tileY(0, 999));
        assertEquals(0, layout.tileY(0, -3));
    }

    @Test
    void extremeSourceSizesStopAtOneByOneLevel() {
        HiZLayout layout = new HiZLayout(1, 1);
        assertEquals(1, layout.baseWidth());
        assertEquals(1, layout.baseHeight());
        assertEquals(1, layout.levels());
        assertEquals(0, layout.tileX(0, 0));
        assertEquals(0, layout.tileY(0, 0));

        HiZLayout wide = new HiZLayout(1025, 3);
        assertEquals(513, wide.baseWidth());
        assertEquals(2, wide.baseHeight());
        assertEquals(10, wide.levels());
        assertEquals(1, wide.width(wide.levels() - 1));
        assertEquals(1, wide.height(wide.levels() - 1));
    }

    @Test
    void invalidDimensionsAndLevelsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new HiZLayout(0, 1));
        assertThrows(IllegalArgumentException.class, () -> new HiZLayout(1, 0));
        HiZLayout layout = new HiZLayout(4, 4);
        assertThrows(IndexOutOfBoundsException.class, () -> layout.width(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> layout.tileY(layout.levels(), 0));
    }
}
