/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.helpers;

import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class RenderWarpClipTest {
    private static final RenderWarp DRAG = RenderWarp.corners(0, 0, 100, 100,
            12.5f, -4, 12.5f, -4, 12.5f, -4, 12.5f, -4);

    @Test
    void scissorTranslatesBeforeScaleClampingAndYAxisConversion() {
        try (var ignored = RenderWarpStack.push(DRAG)) {
            assertEquals(new ScissorFunction.ScissorRect(5, 60, 16, 8),
                    ScissorFunction.projectedFramebufferRect(-10, 20, 8, 4, 2, 100, 100));
            assertTrue(ScissorFunction.projectedFramebufferRect(10, 20, -1, 4, 2, 100, 100).isEmpty());
        }
        assertTrue(ScissorFunction.projectedFramebufferRect(-10, 20, 8, 4, 2, 100, 100).isEmpty());
    }

    @Test
    void translationPreservesAnalyticCornersAndMovesDetachedClips() {
        var shape = UiShape.roundedRect(2, 16, 40, 20, 2, 3, 4, 5);
        try (var ignored = RenderWarpStack.push(DRAG)) {
            var projected = assertInstanceOf(UiBoxShape.class, ClipFunction.projectedShape(shape, false));
            assertEquals(UiRect.of(14.5, 12, 40, 20), projected.bounds());
            assertEquals(shape.topLeft(), projected.topLeft());
            assertEquals(shape.bottomRight(), projected.bottomRight());
            assertTrue(ClipFunction.pushDetachedRect(2, 16, 40, 20));
            try {
                assertEquals(projected.bounds(), ClipFunction.currentSnapshot().logicalBounds());
            } finally {
                ClipFunction.popDetached();
            }
        }
        assertSame(shape, ClipFunction.projectedShape(shape, false));
    }

    @Test
    void nonTranslationRequiresExplicitBoundsFallback() {
        var warp = RenderWarp.corners(0, 0, 100, 100, 0, 0, 10, 0, 10, 0, 0, 0);
        var shape = UiShape.roundedRect(0, 0, 100, 100, 12);
        try (var ignored = RenderWarpStack.push(warp)) {
            assertNull(ClipFunction.projectedShape(shape, false));
            var projected = assertInstanceOf(UiBoxShape.class, ClipFunction.projectedShape(shape, true));
            assertEquals(UiRect.of(0, 0, 110, 100), projected.bounds());
            assertEquals(0f, projected.topLeft().radiusX());
        }
    }
}
