/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.clip;

import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiClipReplayScopeTest {
    @Test
    void capturedIntersectionSurvivesExtractionPopAndIsTheReplayBase() {
        var stack = new UiClipStack();
        stack.push(UiShape.rect(10, 10, 80, 80));
        var captured = stack.push(UiShape.rect(20, 20, 40, 40));
        stack.clear();
        var ambient = stack.push(UiShape.rect(100, 100, 50, 50));
        stack.withCaptured(captured, () -> {
            assertSame(captured, stack.current());
            assertEquals(2, stack.depth());
            assertFalse(stack.canPop());
            assertNull(stack.pop());
            var child = stack.push(UiShape.rect(30, 30, 80, 80));
            assertEquals(new UiRect(30, 30, 30, 30), child.logicalBounds());
            assertEquals(3, child.primitives().size());
            assertSame(captured.primitives(), ((UiClipPrimitiveList) child.primitives()).previous());
            assertNotEquals(captured.id(), child.id());
            assertTrue(stack.canPop());
            assertSame(child, stack.pop());
            assertSame(captured, stack.current());
        });
        assertSame(ambient, stack.current());
        assertEquals(1, stack.depth());
        assertTrue(stack.canPop());
    }

    @Test
    void nestedUnclippedReplayAndFailureCannotLeakOrRemoveAmbientClip() {
        var stack = new UiClipStack();
        var captured = stack.push(UiShape.circle(20, 20, 10));
        stack.clear();
        var ambient = stack.push(UiShape.rect(0, 0, 100, 100));
        var failure = new IllegalStateException("callback failed");
        assertSame(failure, assertThrows(IllegalStateException.class, () ->
                stack.withCaptured(captured, () -> {
                    var outerChild = stack.push(UiShape.rect(15, 15, 10, 10));
                    stack.withCaptured(UiClipSnapshot.NONE, () -> {
                        assertSame(UiClipSnapshot.NONE, stack.current());
                        assertEquals(0, stack.depth());
                        stack.push(UiShape.rect(0, 0, 5, 5));
                    });
                    assertSame(outerChild, stack.current());
                    throw failure;
                })));
        assertSame(ambient, stack.current());
        assertEquals(1, stack.depth());
        assertSame(ambient, stack.pop());
        assertSame(UiClipSnapshot.NONE, stack.current());
        assertNotEquals(captured.id(), stack.push(UiShape.circle(20, 20, 10)).id());
    }
}
