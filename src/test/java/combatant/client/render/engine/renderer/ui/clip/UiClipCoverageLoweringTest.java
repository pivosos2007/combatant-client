/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.clip;

import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.geometry.impl.UiCompoundSdf;
import combatant.client.render.engine.ui.geometry.impl.UiEllipse;
import combatant.client.render.engine.ui.geometry.impl.UiPolyline;
import combatant.client.render.engine.ui.geometry.impl.UiPrimitive;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static combatant.client.render.engine.renderer.ui.clip.UiClipRecords.*;
import static org.junit.jupiter.api.Assertions.*;

final class UiClipCoverageLoweringTest {
    @Test
    void polygonProviderKeepsItsBoundaryInsteadOfItsBounds() {
        var primitive = UiPrimitive.builder(10, 20, 80, 40)
                .preset(UiPrimitive.Preset.HEXAGON).cut(8).build();
        var stack = new UiClipStack();
        assertTrue(stack.canPushAnalytic(primitive));
        var strict = stack.push(primitive);
        var polygon = assertInstanceOf(UiPolyline.class, strict.primitives().getFirst());
        assertSame(primitive.coordinates(), polygon.coordinates());
        assertEquals(6, polygon.coordinates().size());
        assertEquals(primitive.bounds(), strict.logicalBounds());
        stack.pop();
        var generic = stack.push(primitive, true, () -> {});
        assertEquals(strict.primitives(), generic.primitives());

        ByteBuffer data = ByteBuffer.allocate(byteSize(generic.primitives())).order(ByteOrder.LITTLE_ENDIAN);
        write(generic.primitives(), data);
        assertEquals(14f, get(data, 0, KIND));
        assertEquals(8f, get(data, 0, PARAMS0));
        assertEquals(0f, get(data, 0, PARAMS1));
    }

    @Test
    void ellipseUsesExistingSuperellipseRecordInNestedClip() {
        var stack = new UiClipStack();
        var parent = stack.push(UiShape.rect(0, 0, 100, 100));
        var ellipse = new UiEllipse(40, 50, 30, 10);
        assertTrue(stack.canPushAnalytic(ellipse));
        var nested = stack.push(ellipse, true, () -> {});
        var lowered = assertInstanceOf(UiBoxShape.class, nested.primitives().getLast());
        assertTrue(lowered.isSquircle());
        assertEquals(2f, lowered.squircleExponent());
        assertEquals(ellipse.bounds(), nested.logicalBounds());

        ByteBuffer data = ByteBuffer.allocate(byteSize(nested.primitives())).order(ByteOrder.LITTLE_ENDIAN);
        write(nested.primitives(), data);
        assertEquals(0f, get(data, 0, KIND));
        assertEquals(5f, get(data, 1, KIND));
        assertEquals(10f, get(data, 1, BOUNDS));
        assertEquals(40f, get(data, 1, BOUNDS + 1));
        assertEquals(60f, get(data, 1, BOUNDS + 2));
        assertEquals(20f, get(data, 1, BOUNDS + 3));
        assertEquals(2f, get(data, 1, PARAMS0));
        stack.pop();
        assertSame(parent, stack.current());
        stack.clear();
        assertEquals(2, nested.primitives().size());
    }

    @Test
    void unsupportedAreaCannotSilentlyBecomeBoundsEvenOnGenericPath() {
        var stack = new UiClipStack();
        var parent = stack.push(UiShape.rect(0, 0, 100, 100));
        UiShape rounded = UiPrimitive.builder(0, 0, 80, 40).rounding(3).build();
        UiShape compound = UiCompoundSdf.islandBlob(4,
                UiCompoundSdf.circle(20, 20, 10), UiCompoundSdf.circle(40, 20, 10));
        UiShape closedSpline = UiShape.spline(new double[]{0, 0, 80, 0, 40, 80}, 3, true);
        for (UiShape shape : new UiShape[]{rounded, compound, closedSpline}) {
            assertFalse(stack.canPushAnalytic(shape));
            assertNull(stack.push(shape, true, () -> fail("Rejected area flushed recording")));
            assertSame(parent, stack.current());
            assertEquals(1, stack.depth());
        }
        var open = UiShape.spline(new double[]{0, 0, 80, 0, 40, 80}, 3, false);
        assertNull(stack.push(open));
        assertNotNull(stack.push(open, true, () -> {}));
        assertEquals(2, stack.depth());
    }
}
