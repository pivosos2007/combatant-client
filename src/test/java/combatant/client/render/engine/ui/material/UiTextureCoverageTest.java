/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import combatant.client.render.engine.renderer.ui.clip.UiClipStack;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef.Sampling;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import org.junit.jupiter.api.Test;

import static combatant.client.render.engine.ui.material.UiTexturePlacement.Fit.*;
import static org.junit.jupiter.api.Assertions.*;

class UiTextureCoverageTest {
    private static final UiRect REFERENCE = UiRect.of(10, 20, 100, 100);

    @Test void containKeepsItsReferenceEvenWhenCoverageIsSmaller() {
        var placement = new UiTexturePlacement(CONTAIN, UiTexturePlacement.Uv.FULL, .5f, .5f, Sampling.DEFAULT);
        var mapped = placement.resolve(REFERENCE, 400, 200);
        var coverage = UiShape.circle(60, 70, 20);
        var stack = new UiClipStack();
        var snapshot = stack.push(coverage);
        assertNotNull(snapshot);
        assertEquals(coverage.bounds(), snapshot.logicalBounds());
        assertSame(coverage, snapshot.primitives().getFirst());
        assertEquals(UiRect.of(10, 45, 100, 50), mapped.bounds());
        assertEquals(UiTexturePlacement.Uv.FULL, mapped.uv());
        assertEquals(mapped, placement.resolve(REFERENCE, 400, 200));
        stack.pop();
        assertFalse(stack.current().active());
    }

    @Test void coverCropDoesNotDependOnParentOrChildClipBounds() {
        var placement = new UiTexturePlacement(COVER, UiTexturePlacement.Uv.FULL, .5f, .5f, Sampling.DEFAULT);
        var stack = new UiClipStack();
        var parent = stack.push(UiShape.rect(10, 20, 50, 100));
        assertNotNull(parent);
        var child = stack.push(UiShape.roundedRect(20, 40, 60, 60, 12));
        assertNotNull(child);
        assertEquals(UiRect.of(20, 40, 40, 60), child.logicalBounds());
        assertEquals(2, child.primitives().size());
        var mapped = placement.resolve(REFERENCE, 400, 200);
        assertEquals(REFERENCE, mapped.bounds());
        assertEquals(new UiTexturePlacement.Uv(.25, 0, .75, 1), mapped.uv());
        stack.pop();
        assertSame(parent, stack.current());
    }

    @Test void unsupportedOpenGeometryDoesNotReplaceParentWithBounds() {
        var stack = new UiClipStack();
        var parent = stack.push(UiShape.rect(0, 0, 100, 100));
        var open = UiShape.polyline(new double[]{10, 10, 30, 20, 20, 40}, 3, false);
        assertNull(stack.push(open));
        assertSame(parent, stack.current());
        assertEquals(1, stack.depth());
    }

    @Test void capturedCoverageScopeRestoresParentOnDrawFailure() {
        var stack = new UiClipStack();
        var parent = stack.push(UiShape.rect(0, 0, 100, 100));
        var failure = new IllegalStateException("texture draw failed");
        assertSame(failure, assertThrows(IllegalStateException.class, () ->
                stack.withCaptured(parent, () -> {
                    var child = stack.push(UiShape.circle(50, 50, 20));
                    assertNotNull(child);
                    assertEquals(2, child.primitives().size());
                    throw failure;
                })));
        assertSame(parent, stack.current());
        assertEquals(1, stack.depth());
        assertSame(parent, stack.pop());
        assertFalse(stack.current().active());
    }
}
