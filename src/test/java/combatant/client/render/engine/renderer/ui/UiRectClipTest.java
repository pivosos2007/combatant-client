/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.clip.UiClipStack;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.rhi.shader.ShaderResourceKind;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class UiRectClipTest {
    @Test void isolatedRimAndAccentUseOnlyBatchAndRectUniforms() {
        var stack = new UiClipStack();
        var rim = stack.push(UiShape.rect(164.6, 498.6, 547.2, 23.552));
        stack.pop();
        var strip = stack.push(UiShape.rect(160.2, 494.2, 6.5743, 65));
        assertTrue(UiDrawTransport.RectPrimitive.accepts(rim));
        assertTrue(UiDrawTransport.RectPrimitive.accepts(strip));
        var layout = UiDrawTransport.RectPrimitive.PIPELINE.resources();
        assertEquals(2, layout.slots().size());
        assertEquals(2, layout.count(ShaderResourceKind.UNIFORM_BUFFER));
        assertEquals(List.of(0, 3), layout.slots().stream().map(slot -> slot.binding()).toList());
    }

    @Test void nestedAndNonRectangularClipsKeepTheTablePath() {
        var stack = new UiClipStack();
        assertFalse(UiDrawTransport.RectPrimitive.accepts(stack.current()));
        for (var shape : List.of(UiShape.roundedRect(0, 0, 30, 30, 4),
                UiShape.chamferedRect(0, 0, 30, 30, 2, 2, 2, 2),
                UiBoxShape.squircle(0, 0, 30, 30), UiShape.circle(0, 0, 10))) {
            assertFalse(UiDrawTransport.RectPrimitive.accepts(stack.push(shape)));
            stack.pop();
        }
        stack.push(UiShape.rect(0, 0, 80, 80));
        assertFalse(UiDrawTransport.RectPrimitive.accepts(stack.push(UiShape.rect(10, 10, 30, 30))));
    }

    @Test void scissorBoundsTheStripAndIntersectsTheRecordedBottomLeftScissor() {
        var viewport = new ViewportContext(1920, 1080, 1, 1920, 1080, 1, null, null);
        var strip = UiShape.rect(160.2, 494.2, 6.5743, 65).bounds();
        var scissor = UiDrawTransport.RectPrimitive.scissor(strip, viewport, null);
        assertEquals(new GlobalScissorState.Snapshot(159, 519, 9, 68), scissor);
        var parent = new GlobalScissorState.Snapshot(165, 530, 400, 40);
        assertEquals(new GlobalScissorState.Snapshot(165, 530, 3, 40),
                UiDrawTransport.RectPrimitive.scissor(strip, viewport, parent));
        var disjoint = new GlobalScissorState.Snapshot(200, 520, 20, 10);
        assertEquals(0, UiDrawTransport.RectPrimitive.scissor(strip, viewport, disjoint).width());
        var scaled = new ViewportContext(3840, 2160, 2, 1920, 1080, 1, null, null);
        assertEquals(new GlobalScissorState.Snapshot(319, 1040, 16, 133),
                UiDrawTransport.RectPrimitive.scissor(strip, scaled, null));
    }
}
