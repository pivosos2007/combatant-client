/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiBatchRasterBoundsTest {
    @Test
    void touchingOrOverlappingRasterCoverageCannotBeCrossed() {
        UiBatchRasterBounds bounds = new UiBatchRasterBounds();
        bounds.set(0, 0, 10, 10);
        assertFalse(bounds.disjoint(10, 0, 20, 10));
        assertFalse(bounds.disjoint(9, 9, 20, 20));
        assertFalse(bounds.disjoint(1, 1, 2, 2));
        assertTrue(bounds.disjoint(10.01f, 0, 20, 10));
        assertTrue(bounds.disjoint(0, -20, 10, -1));
    }

    @Test
    void appendedCoverageExpandsTheWholePhysicalBatch() {
        UiBatchRasterBounds bounds = new UiBatchRasterBounds();
        bounds.set(0, 0, 10, 10);
        assertTrue(bounds.disjoint(15, 15, 25, 25));
        bounds.include(20, 20, 30, 30);
        assertFalse(bounds.disjoint(15, 15, 25, 25));
        assertTrue(bounds.disjoint(31, 31, 40, 40));
    }

    @Test
    void unknownCoverageNeverBecomesKnownByAppendingOnePrimitive() {
        UiBatchRasterBounds bounds = new UiBatchRasterBounds();
        assertFalse(bounds.disjoint(100, 100, 200, 200));
        bounds.set(0, 0, 10, 10);
        bounds.clear();
        bounds.include(0, 0, 5, 5);
        assertFalse(bounds.disjoint(100, 100, 200, 200));
        bounds.set(0, 0, 5, 5);
        assertTrue(bounds.disjoint(100, 100, 200, 200));
        bounds.include(Float.NaN, 0, 5, 5);
        assertFalse(bounds.disjoint(100, 100, 200, 200));
    }

    @Test
    void rejectsNonFiniteAndDegenerateBounds() {
        assertFalse(UiBatchRasterBounds.valid(0, 0, 0, 10));
        assertFalse(UiBatchRasterBounds.valid(1, 0, 0, 10));
        assertFalse(UiBatchRasterBounds.valid(0, 0, 10, Float.POSITIVE_INFINITY));
        assertFalse(UiBatchRasterBounds.valid(Float.NaN, 0, 10, 10));
        assertTrue(UiBatchRasterBounds.valid(-20, -20, -10, -10));
        UiBatchRasterBounds bounds = new UiBatchRasterBounds();
        bounds.set(0, 0, 10, 10);
        assertFalse(bounds.disjoint(20, 20, Float.POSITIVE_INFINITY, 30));
    }
}
