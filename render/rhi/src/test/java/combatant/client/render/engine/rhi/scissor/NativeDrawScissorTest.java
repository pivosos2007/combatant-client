/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.scissor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NativeDrawScissorTest {
    @Test
    void targetIntersectionAndGlOrigin() {
        var clip = new NativeDrawScissor(-10, 20, 50, 80).intersectTarget(100, 60);
        assertEquals(new NativeDrawScissor(0, 20, 40, 40), clip);
        assertEquals(0, clip.glY(60));
        var inside = new NativeDrawScissor(1, 2, 3, 4);
        assertSame(inside, inside.intersectTarget(100, 60));
        assertEquals(54, inside.glY(60));
    }

    @Test
    void outsideAndEmptyStayEmpty() {
        assertTrue(new NativeDrawScissor(200, 3, 12, 12).intersectTarget(100, 60).empty());
        assertTrue(new NativeDrawScissor(-100, 3, 12, 12).intersectTarget(100, 60).empty());
        assertTrue(new NativeDrawScissor(1, 2, 0, 4).intersectTarget(100, 60).empty());
        assertTrue(new NativeDrawScissor(1, 2, 3, 4).intersectTarget(0, 60).empty());
    }

    @Test
    void wideArithmeticAndInvalidExtents() {
        assertTrue(new NativeDrawScissor(Integer.MAX_VALUE, Integer.MAX_VALUE,
                Integer.MAX_VALUE, Integer.MAX_VALUE).intersectTarget(100, 60).empty());
        assertEquals(new NativeDrawScissor(0, 0, 99, 60),
                new NativeDrawScissor(-Integer.MAX_VALUE + 99, -10,
                        Integer.MAX_VALUE, Integer.MAX_VALUE).intersectTarget(100, 60));
        assertThrows(IllegalArgumentException.class, () -> new NativeDrawScissor(0, 0, -1, 1));
        assertThrows(IllegalArgumentException.class,
                () -> new NativeDrawScissor(0, 0, 1, 1).intersectTarget(-1, 1));
    }
}
