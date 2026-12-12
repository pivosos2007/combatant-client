/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static combatant.client.render.engine.renderer.ui.runtime.input.UiDragGeometry.Edge.*;
import static combatant.client.render.engine.renderer.ui.runtime.input.UiReorderMapping.Side.*;
import static org.junit.jupiter.api.Assertions.*;

class UiDragGeometryTest {
    private static final UiBounds BOX = new UiBounds(10, 20, 100, 80);
    private static final UiDragGeometry.Limits LIMITS = new UiDragGeometry.Limits(30, 140, 20, 120);
    private static UiControlledDrag.Frame frame(float x, float y) {
        return new UiControlledDrag.Frame(BOX, new UiBounds(50, 60, 200, 200), 10, 20, x, y);
    }

    @Test void cornerResizeUsesPressDeltaAndOpposingEdges() {
        assertEquals(new UiBounds(30, 35, 80, 65), UiDragGeometry.resize(BOX, TOP_LEFT, LIMITS, frame(30, 35)));
        assertEquals(new UiBounds(10, 20, 120, 95), UiDragGeometry.resize(BOX, BOTTOM_RIGHT, LIMITS, frame(30, 35)));
    }

    @Test void minMaxClampsKeepTheOppositeEdgesAnchored() {
        assertEquals(new UiBounds(80, 80, 30, 20), UiDragGeometry.resize(BOX, TOP_LEFT, LIMITS, frame(1000, 1000)));
        assertEquals(new UiBounds(-30, -20, 140, 120), UiDragGeometry.resize(BOX, TOP_LEFT, LIMITS, frame(-1000, -1000)));
        assertEquals(new UiBounds(10, 20, 140, 80), UiDragGeometry.resize(BOX, RIGHT, LIMITS, frame(1000, 1000)));
    }

    @Test void translationUsesInitialGeometryNotRelayout() {
        assertEquals(new UiBounds(30, 35, 100, 80), UiDragGeometry.translate(BOX, frame(30, 35)));
        assertEquals(BOX, UiDragGeometry.translate(BOX, frame(10, 20)));
    }

    @Test void invalidGeometryNeverProducesAnOperand() {
        assertThrows(IllegalArgumentException.class, () -> new UiDragGeometry.Limits(30, 20, 0, 10));
        assertNull(UiDragGeometry.resize(BOX, TOP_LEFT, LIMITS, frame(Float.NaN, 0)));
        assertNull(UiDragGeometry.translate(new UiBounds(0, 0, -1, 5), frame(0, 0)));
        assertNull(UiDragGeometry.translate(new UiBounds(Float.MAX_VALUE, 0, 0, 1), frame(Float.MAX_VALUE, 0)));
    }

    @Test void stableKeyReorderHandlesBothDirectionsWithoutMutatingInitial() {
        var initial = new ArrayList<>(List.of("a", "b", "c", "d"));
        assertEquals(List.of("b", "c", "a", "d"), UiReorderMapping.reorder(initial, "a", "c", AFTER).values());
        assertEquals(List.of("a", "d", "b", "c"), UiReorderMapping.reorder(initial, "d", "b", BEFORE).values());
        assertEquals(List.of("a", "b", "c", "d"), initial);
        var unchanged = UiReorderMapping.reorder(initial, "b", "b", AFTER);
        initial.clear();
        assertEquals(List.of("a", "b", "c", "d"), unchanged.values());
    }

    @Test void staleOrDuplicateKeysRejectAndMidpointRespectsDirection() {
        assertNull(UiReorderMapping.reorder(List.of("a", "b"), "a", "missing", BEFORE));
        assertNull(UiReorderMapping.reorder(List.of("a", "a", "b"), "b", "a", BEFORE));
        var axis = UiControlCoordinates.Axis.VERTICAL;
        assertEquals(BEFORE, UiReorderMapping.side(BOX, axis, false, 10, 30));
        assertEquals(AFTER, UiReorderMapping.side(BOX, axis, true, 10, 30));
        assertEquals(AFTER, UiReorderMapping.side(BOX, axis, false, 10, 60));
        assertNull(UiReorderMapping.side(UiBounds.ZERO, axis, false, 0, 0));
    }
}
