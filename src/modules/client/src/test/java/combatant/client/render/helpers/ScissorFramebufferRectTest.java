/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.helpers;

import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.helpers.ScissorFunction.ScissorRect;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class ScissorFramebufferRectTest {
    @Test
    void fractionalNeighboursShareExactlyOneQuantizedEdge() {
        var first = ScissorFunction.framebufferRect(1.25f, 1.25f, 2.25f, 2.25f, 1f, 100, 100);
        var right = ScissorFunction.framebufferRect(3.5f, 1.25f, 2.25f, 2.25f, 1f, 100, 100);
        var below = ScissorFunction.framebufferRect(1.25f, 3.5f, 2.25f, 2.25f, 1f, 100, 100);
        assertEquals(new ScissorRect(1, 97, 3, 2), first);
        assertEquals(first.x() + first.w(), right.x());
        assertEquals(first.y(), below.y() + below.h());
    }

    @Test
    void scaleAndTopLeftConversionHappenBeforeClamping() {
        assertEquals(new ScissorRect(0, 14, 8, 6),
                ScissorFunction.framebufferRect(-2, -1, 6, 4, 2, 20, 20));
        assertEquals(new ScissorRect(4, 6, 8, 12),
                ScissorFunction.framebufferRect(2, 1, 4, 6, 2, 20, 20));
        assertTrue(ScissorFunction.framebufferRect(100, 0, 10, 10, 1, 20, 20).isEmpty());
    }

    @Test
    void largeFiniteInputsCannotWrapAndInvalidInputsAreEmpty() {
        assertEquals(new ScissorRect(0, 0, 800, 600),
                ScissorFunction.framebufferRect(-1e20f, -1e20f, 2e20f, 2e20f, 1, 800, 600));
        assertTrue(ScissorFunction.framebufferRect(Float.MAX_VALUE, 0, Float.MAX_VALUE, 10,
                Float.MAX_VALUE, 800, 600).isEmpty());
        assertTrue(ScissorFunction.framebufferRect(Float.NaN, 0, 10, 10, 1, 800, 600).isEmpty());
        assertTrue(ScissorFunction.framebufferRect(0, 0, 10, 10, Float.POSITIVE_INFINITY, 800, 600).isEmpty());
        assertTrue(ScissorFunction.framebufferRect(0, 0, -1, 10, 1, 800, 600).isEmpty());
        assertTrue(ScissorFunction.framebufferRect(0, 0, 10, 10, 0, 800, 600).isEmpty());
    }

    @Test
    void inheritedEndpointArithmeticDoesNotOverflow() {
        GlobalScissorState.withRestoredState(() -> {
            GlobalScissorState.resetForNewFrame();
            GlobalScissorState.push(Integer.MAX_VALUE - 20, Integer.MAX_VALUE - 20, 100, 100);
            var child = new ScissorRect(Integer.MAX_VALUE - 10, Integer.MAX_VALUE - 10, 10, 10);
            assertEquals(child, ScissorFunction.intersectParent(child));
        });
    }
}
